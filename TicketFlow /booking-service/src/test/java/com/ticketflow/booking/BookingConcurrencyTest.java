package com.ticketflow.booking;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.ticketflow.common.EventStore;
import com.ticketflow.common.SagaEvent;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.*;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

@SpringJUnitConfig(BookingConcurrencyTest.Config.class)
@org.springframework.test.context.TestExecutionListeners(listeners=org.springframework.test.context.support.DependencyInjectionTestExecutionListener.class, mergeMode=org.springframework.test.context.TestExecutionListeners.MergeMode.REPLACE_DEFAULTS)
class BookingConcurrencyTest {
    @Configuration
    @EnableTransactionManagement
    static class Config {
        record TestDatabase(DataSource dataSource, EmbeddedPostgres embedded) implements AutoCloseable {
            @Override public void close() throws IOException { if (embedded != null) embedded.close(); }
        }
        @Bean(destroyMethod="close") TestDatabase testDatabase() throws IOException {
            String external = System.getenv("TICKETFLOW_TEST_DB_URL");
            if (external != null && !external.isBlank()) {
                // Use only a dedicated disposable database, never the application database.
                if (!external.endsWith("/ticketflow_test"))
                    throw new IllegalArgumentException("Test DB URL must end in /ticketflow_test");
                var ds = new org.springframework.jdbc.datasource.DriverManagerDataSource(external,
                        System.getenv().getOrDefault("DB_USER", "ticketflow"),
                        System.getenv().getOrDefault("DB_PASSWORD", "ticketflow"));
                return new TestDatabase(ds, null);
            }
            var pg = EmbeddedPostgres.builder().setServerConfig("unix_socket_directories", "").start();
            return new TestDatabase(pg.getPostgresDatabase(), pg);
        }
        @Bean DataSource dataSource(TestDatabase database) {
            DataSource ds=database.dataSource();
            Flyway.configure().dataSource(ds).locations("classpath:db/migration").load().migrate();
            return ds;
        }
        @Bean JdbcTemplate jdbc(DataSource ds) {return new JdbcTemplate(ds);}
        @Bean DataSourceTransactionManager transactionManager(DataSource ds) {return new DataSourceTransactionManager(ds);}
        @Bean BookingRepository repo(JdbcTemplate jdbc) {return new BookingRepository(jdbc);}
        @Bean MeterRegistry meterRegistry(){return new SimpleMeterRegistry();}
        @Bean EventStore events(JdbcTemplate jdbc){return new EventStore(jdbc,new ObjectMapper().registerModule(new JavaTimeModule()));}
        @Bean BookingTransactions tx(BookingRepository repo,JdbcTemplate jdbc,EventStore events,MeterRegistry metrics){return new BookingTransactions(repo,jdbc,events,metrics,300);}
    }
    @Autowired BookingTransactions tx;
    @Autowired BookingRepository repo;
    @Autowired JdbcTemplate jdbc;
    @BeforeEach void clean(){
        jdbc.update("DELETE FROM audit_trail");jdbc.update("DELETE FROM inbox");jdbc.update("DELETE FROM outbox");
        jdbc.update("UPDATE seats SET status='AVAILABLE',booking_id=NULL");jdbc.update("DELETE FROM bookings");
    }
    @Test void thirtyTwoConcurrentRequestsCanReserveOnlyOneSeat() throws Exception {
        int count=32;
        try(var pool=Executors.newFixedThreadPool(count)) {
            var go=new CountDownLatch(1);
            var futures=new java.util.ArrayList<Future<Boolean>>();
            for(int i=0;i<count;i++) futures.add(pool.submit(()->{
                go.await();
                try {tx.reserve(UUID.randomUUID(),1,UUID.randomUUID().toString(),"APPROVE");return true;}
                catch(ResponseStatusException e){assertEquals(409,e.getStatusCode().value());return false;}
            }));
            go.countDown();
            int successes=0;
            for(var future:futures) if(future.get(20,TimeUnit.SECONDS))successes++;
            assertEquals(1,successes);
            assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM bookings WHERE seat_id=1 AND status='PENDING'",Integer.class));
            assertEquals("LOCKED",jdbc.queryForObject("SELECT status FROM seats WHERE id=1",String.class));
            assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM outbox",Integer.class));
        }
    }
    @Test void repeatedRequestReturnsOriginalBookingAndRejectsMismatchedPayload(){
        UUID user=UUID.randomUUID();
        var a=tx.reserve(user,1,"retry","APPROVE");
        assertEquals(a.id(),tx.reserve(user,1,"retry","APPROVE").id());
        assertEquals(409,assertThrows(ResponseStatusException.class,()->tx.reserve(user,2,"retry","APPROVE")).getStatusCode().value());
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM outbox",Integer.class));
    }
    @Test void successConfirmsExactlyOnce(){
        var b=tx.reserve(UUID.randomUUID(),1,"one","APPROVE");
        var event=event(b,SagaEvent.Kind.PAYMENT_SUCCEEDED);
        tx.acceptPayment(event);tx.acceptPayment(event);
        assertEquals("CONFIRMED",repo.owned(b.userId(),b.id()).status());
        assertEquals("BOOKED",jdbc.queryForObject("SELECT status FROM seats WHERE id=1",String.class));
        assertEquals(2,jdbc.queryForObject("SELECT count(*) FROM outbox",Integer.class));
        assertEquals(2,repo.audit(b.userId(),b.id()).size());
    }
    @Test void declinedPaymentReleasesSeat(){
        var b=tx.reserve(UUID.randomUUID(),1,"one","DECLINE");
        tx.acceptPayment(event(b,SagaEvent.Kind.PAYMENT_DECLINED));
        assertEquals("FAILED",repo.owned(b.userId(),b.id()).status());
        assertEquals("AVAILABLE",jdbc.queryForObject("SELECT status FROM seats WHERE id=1",String.class));
        assertNotNull(tx.reserve(UUID.randomUUID(),1,"two","APPROVE").id());
    }
    @Test void latePaymentTriggersRefundWithoutReleasingNewOwnersSeat(){
        var b=tx.reserve(UUID.randomUUID(),1,"one","APPROVE");
        jdbc.update("UPDATE bookings SET deadline=now()-interval '1 second' WHERE id=?",b.id());
        tx.expireDue();
        var newBooking=tx.reserve(UUID.randomUUID(),1,"two","APPROVE");
        tx.acceptPayment(event(b,SagaEvent.Kind.PAYMENT_SUCCEEDED));
        assertEquals("EXPIRED",repo.owned(b.userId(),b.id()).status());
        assertEquals("REQUESTED",repo.owned(b.userId(),b.id()).refundStatus());
        assertEquals(newBooking.id(),jdbc.queryForObject("SELECT booking_id FROM seats WHERE id=1",UUID.class));
        tx.acceptPayment(event(b,SagaEvent.Kind.PAYMENT_REFUNDED));
        assertEquals("REFUNDED",repo.owned(b.userId(),b.id()).refundStatus());
    }
    @Test void expiredPaymentBeforeSweepStillCompensates(){
        var b=tx.reserve(UUID.randomUUID(),1,"one","APPROVE");
        jdbc.update("UPDATE bookings SET deadline=now()-interval '1 second' WHERE id=?",b.id());
        tx.acceptPayment(event(b,SagaEvent.Kind.PAYMENT_SUCCEEDED));
        assertEquals("EXPIRED",repo.owned(b.userId(),b.id()).status());
        assertEquals("REQUESTED",repo.owned(b.userId(),b.id()).refundStatus());
        assertEquals("AVAILABLE",jdbc.queryForObject("SELECT status FROM seats WHERE id=1",String.class));
    }
    @Test void unauthenticatedUserCannotReadOtherUsersBooking(){
        var b=tx.reserve(UUID.randomUUID(),1,"one","APPROVE");
        assertEquals(404,assertThrows(ResponseStatusException.class,()->repo.owned(UUID.randomUUID(),b.id())).getStatusCode().value());
    }
    static SagaEvent event(BookingRepository.Booking b,SagaEvent.Kind kind){
        return SagaEvent.create(kind,b.id(),b.userId(),b.seatId(),b.amountCents(),b.paymentMode(),b.deadline());
    }
}
