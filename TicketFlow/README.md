
# TicketFlow – Distributed Event Ticketing Platform

TicketFlow is a distributed, microservices-based event ticketing platform designed to handle concurrent booking requests, prevent double booking, and ensure reliable payment processing across distributed services.

## Features

- User registration and authentication.
- Event discovery and real-time seat availability.
- Distributed seat locking using Redis.
- Concurrent booking request handling.
- Secure payment processing.
- Distributed transactions using the Saga pattern.
- Asynchronous event-driven communication using Apache Kafka.
- Booking confirmation and notification services.
- Booking history and management.

## Tech Stack

| Technology | Purpose |
|---|---|
| React.js | Frontend |
| Spring Boot | Backend microservices |
| Spring Security | Authentication and authorization |
| PostgreSQL | Persistent data storage |
| Redis | Distributed seat locking and caching |
| Apache Kafka | Event-driven communication |
| REST APIs | Client-server communication |
| gRPC | Inter-service communication |
| Maven | Dependency management |

## System Architecture

```mermaid
flowchart TD
    A[React Frontend] --> B[User Service]
    A --> C[Booking Service]
    C --> D[Redis Seat Locking]
    C --> E[Payment Service]
    B --> F[(PostgreSQL)]
    C --> F
    E --> F
    C --> G[Apache Kafka]
    E --> G
    G --> C
    G --> H[Notification Service]
```

## Microservices

### User Service

- Manages user registration and authentication.
- Handles user profiles and account information.
- Provides authentication and authorization.

### Booking Service

- Manages events and seat availability.
- Handles ticket reservation and cancellation.
- Prevents double booking using distributed locks.
- Coordinates booking and payment workflows.

### Payment Service

- Processes payments for ticket reservations.
- Publishes payment success and failure events.
- Supports compensating operations for failed bookings.

### Notification Service

- Consumes booking and payment events from Kafka.
- Handles booking confirmation notifications.
- Operates asynchronously to reduce response latency.

## System Design Concepts

### 1. Microservices Architecture

The application is divided into independently manageable services, each responsible for a specific business domain.

This improves modularity, maintainability, fault isolation, and independent scalability.

### 2. Distributed Seat Locking

Redis is used to prevent multiple users from booking the same seat concurrently.

The locking mechanism uses atomic Redis operations:

```bash
SET seat:eventId:seatId userId NX EX 300
```

- `NX`: Acquires the lock only if it does not exist.
- `EX`: Automatically expires the lock after a specified duration.
- Atomic lock acquisition prevents concurrent reservations.
- Lock expiration prevents seats from remaining reserved indefinitely.

Database constraints provide an additional layer of protection against duplicate confirmed bookings.

### 3. Saga Design Pattern

TicketFlow uses the Saga pattern to maintain consistency across booking and payment services without relying on a single distributed ACID transaction.

Successful transaction:

```text
Reserve Seat
     |
Process Payment
     |
Confirm Booking
     |
Send Notification
```

Failed transaction:

```text
Reserve Seat
     |
Payment Failed
     |
Cancel Reservation
     |
Release Seat Lock
```

Compensating transactions help restore a consistent business state when an operation fails.

### 4. Event-Driven Architecture

Apache Kafka enables asynchronous communication between microservices.

Example domain events:

- BookingCreated
- PaymentCompleted
- PaymentFailed
- BookingConfirmed
- BookingCancelled

This reduces tight coupling between services and allows background processing without blocking the primary booking workflow.

### 5. Concurrency Control

TicketFlow addresses concurrent booking requests through:

- Atomic Redis operations.
- Distributed seat locking.
- Database transactions.
- Database uniqueness constraints.
- Controlled booking state transitions.

### 6. Database Design

PostgreSQL is used for persistent storage because ticket booking and payment operations require strong consistency, transactional integrity, and reliable relational constraints.

Core entities include:

- Users
- Events
- Seats
- Bookings
- Payments

Redis provides temporary reservation state and fast lock acquisition, while PostgreSQL acts as the authoritative source of confirmed booking information.

## Booking Workflow

1. User selects an event and an available seat.
2. Booking Service attempts to acquire a Redis lock.
3. A temporary booking is created.
4. Payment Service processes the payment.
5. Payment result is published through Kafka.
6. Booking Service confirms or cancels the booking.
7. Notification Service processes the confirmation event.
8. The temporary seat lock is released when appropriate.

## Getting Started

### Prerequisites

- Java JDK
- Maven
- Node.js and npm
- PostgreSQL
- Redis
- Apache Kafka

### Installation

1. Clone the repository.

2. Configure PostgreSQL, Redis, and Kafka.

3. Update the Spring Boot application configuration
   for each microservice.

4. Start the backend services:

```bash
mvn spring-boot:run
```

5. Install frontend dependencies:

```bash
npm install
```

6. Start the React application using the configured
   development script.

## Engineering Challenges

- Preventing double booking under concurrent requests.
- Maintaining consistency across distributed services.
- Handling payment failures and booking cancellations.
- Managing temporary seat reservations.
- Reducing synchronous dependencies between services.
- Ensuring reliable asynchronous event processing.

## Future Enhancements

- API Gateway and centralized routing.
- Transactional Outbox pattern.
- Idempotent event consumers.
- Circuit breakers and retry mechanisms.
- Dead Letter Queues.
- Distributed tracing and monitoring.
- Automated load and integration testing.
- Horizontal scaling and load balancing.

## Author

**Ronit Sharma**
