package com.ticketflow.notification;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import com.ticketflow.common.EventInfrastructure;
import org.springframework.context.annotation.Import;
import com.ticketflow.common.IdentityClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
@Import(EventInfrastructure.class)
public class NotificationApplication {
    public static void main(String[] args) { SpringApplication.run(NotificationApplication.class, args); }

    @Bean(destroyMethod = "close")
    IdentityClient identityClient(@Value("${USER_GRPC_HOST:localhost}") String host,
                                  @Value("${USER_GRPC_PORT:9091}") int port) {
        return new IdentityClient(host, port);
    }
}
