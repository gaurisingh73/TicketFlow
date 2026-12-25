package com.ticketflow.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
@EnableScheduling
public class EventInfrastructure {
    @Bean EventStore eventStore(JdbcTemplate jdbc, ObjectMapper mapper) { return new EventStore(jdbc, mapper); }
    @Bean NewTopic sagaTopic() {
        return TopicBuilder.name(EventStore.TOPIC).partitions(12).replicas(1).build();
    }
    @Bean DefaultErrorHandler sagaErrorHandler() {
        // No silent loss: retry failed business processing until it succeeds or an operator intervenes.
        var handler = new DefaultErrorHandler(new FixedBackOff(2000L, FixedBackOff.UNLIMITED_ATTEMPTS));
        handler.addRetryableExceptions(IllegalArgumentException.class);
        return handler;
    }
    @Bean OutboxPublisher outboxPublisher(JdbcTemplate jdbc, KafkaTemplate<String,String> kafka,
                                          PlatformTransactionManager manager) {
        return new OutboxPublisher(jdbc, kafka, manager);
    }
}
