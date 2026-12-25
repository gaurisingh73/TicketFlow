package com.ticketflow.payment;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import com.ticketflow.common.EventInfrastructure;
import org.springframework.context.annotation.Import;

@SpringBootApplication
@Import(EventInfrastructure.class)
public class PaymentApplication {
    public static void main(String[] args) { SpringApplication.run(PaymentApplication.class, args); }
}
