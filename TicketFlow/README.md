# TicketFlow — Distributed Event Ticketing Platform

An interview-ready, locally runnable reference implementation of an event ticketing platform. It uses four independently deployable Spring Boot microservices with Java 21, Maven, PostgreSQL, Redis, Kafka, REST, and gRPC.

**Demo scope:** payments and refunds are simulated, notifications are in-app, and example events are fictional. No real payment details are collected. The infrastructure is intended for local development, not public internet exposure. The project is designed for concurrency; **10,000 concurrent users is a performance target, not a measured result.**

## 1. Run the project on your Mac or PC

### Recommended: Docker Compose

Install Docker Desktop (or Docker Engine with Compose v2). Allocate about 6–8 GB RAM for the core services, or more for the optional ELK stack. On Apple Silicon, Docker will select compatible image variants where available; if an image has no native variant, use amd64 emulation or run that component separately.

From the extracted project directory:

```bash
cd TicketFlow
docker compose up --build -d
docker compose ps
```

The first build downloads the Maven dependencies and container images; it can take several minutes. The containers initialize four PostgreSQL databases and Flyway applies each service's migrations. The Booking Service seeds three events with 96 seats each.

Open **http://localhost:8080**. Create an account, choose an event, select a seat, and press **Reserve & pay**. Select the declined-payment option to see the Saga release a seat.

| URL | Purpose |
|---|---|
| http://localhost:8080 | TicketFlow web app and REST gateway |
| http://localhost:8081/actuator/health | User Service health |
| http://localhost:8082/actuator/health | Booking Service health |
| http://localhost:8083/actuator/health | Payment Service health |
| http://localhost:8084/actuator/health | Notification Service health |
| http://localhost:9090 | Prometheus |
| http://localhost:3000 | Grafana, default demo login `admin / ticketflow-demo` |
| http://localhost:5601 | Kibana (optional logging profile) |

If an existing local process is using a port (e.g. PostgreSQL on 5432), stop that process or change the relevant host-side port mapping. Never change the internal container ports without updating service configuration too.

```bash
docker compose logs -f booking-service payment-service notification-service
python3 scripts/smoke.py
```

Stop the stack without deleting stored data:

```bash
docker compose down
```

Completely reset the disposable demo database and Kafka messages (destructive):

```bash
docker compose down -v
docker compose up --build -d
```

### Optional: enable Elasticsearch, Logstash and Kibana

```bash
docker compose --profile logs up -d
```

Each Spring Boot service emits structured JSON to stdout and the shared log volume. Logstash reads those files and sends the records to Elasticsearch. In Kibana, create a data view matching `ticketflow-*` (after logs have arrived). These are intentionally local, unauthenticated demo services; do not expose them publicly. Elasticsearch may require additional host virtual memory settings depending on the Docker environment.

### Run with Maven / IntelliJ IDEA instead

Install a **Java 21 JDK**, Maven 3.9+, and Docker. Open the top-level `pom.xml` in IntelliJ as a Maven project.

```bash
docker compose up -d postgres redis kafka
mvn clean package
```

Start each main class in IntelliJ, or execute these commands in four separate terminals:

```bash
java -jar user-service/target/user-service-1.0.0.jar
java -jar booking-service/target/booking-service-1.0.0.jar
java -jar payment-service/target/payment-service-1.0.0.jar
java -jar notification-service/target/notification-service-1.0.0.jar
```

The default service settings point to PostgreSQL at localhost:5432, Redis at localhost:6379, Kafka at localhost:29092, and the User gRPC server at localhost:9091. Direct REST APIs are then on ports 8081–8084.

### React frontend development (VS Code or IntelliJ)

The frontend is now a **React + Vite** app with reusable JSX components, React hooks, session management, and an API client. No HTML string injection is used. Install Node.js 22 LTS (or another version supported by Vite; see `frontend/package.json`).

With the four Spring Boot services running, open a new terminal:

```bash
cd frontend
npm ci
npm run dev
```

Visit **http://localhost:5173**. Vite proxies the `/api/users`, `/api/notifications` and other `/api` requests to Spring Boot on ports 8081, 8084 and 8082, respectively. You can customize those destinations using `frontend/.env.example`. Payment is coordinated behind the scenes through Kafka; the browser does not call Payment Service directly.

To build and test the React app:

```bash
npm test
npm run build
npm run preview
```

For a browser-level regression test of the built frontend, optionally install Python Playwright and Chromium, then run:

```bash
python3 -m pip install playwright
python3 -m playwright install chromium
python3 tests/browser_smoke.py
```

The browser test starts local API stand-ins to verify the React interactions and Vite proxy, without starting PostgreSQL or creating real bookings. The Java integration suite separately tests the actual services.

The compiled app is written to `frontend/dist/`. The existing multi-service Compose workflow still works: the frontend's multistage Dockerfile builds the React bundle with Node.js and serves it with Nginx. The Docker URL is unchanged (**http://localhost:8080**). If you previously ran the vanilla frontend in Docker Compose, rebuild just the frontend using `docker compose up -d --build frontend` from the project root.

React code to study:

| File | Purpose |
|---|---|
| `frontend/src/App.jsx` | Page navigation, shared session and booking state |
| `frontend/src/pages/Discover.jsx` | Event list, search and category filtering |
| `frontend/src/components/SeatPicker.jsx` | Seat availability, checkout and idempotent retries |
| `frontend/src/components/AuthDialog.jsx` | User sign-in and registration |
| `frontend/src/pages/Bookings.jsx` | Live booking status and audit trail |
| `frontend/src/pages/Notifications.jsx` | Booking notifications |
| `frontend/src/api.js` | Fetch client, Bearer tokens and API error handling |
| `frontend/src/hooks/useResource.js` | Reusable request loading, errors and polling |

For smoke testing direct Java processes:

```bash
USERS_URL=http://localhost:8081 BOOKING_URL=http://localhost:8082 \
NOTIFICATIONS_URL=http://localhost:8084 python3 scripts/smoke.py
```

## 2. Architecture

```mermaid
flowchart LR
    Client[Browser] --> G[Nginx API gateway]
    G -->|REST| U[User Service :8081]
    G -->|REST| B[Booking Service :8082]
    G -->|REST| N[Notification Service :8084]
    B -->|gRPC validate session| U
    N -->|gRPC validate session| U
    B --> R[(Redis seat mutex)]
    U --> UD[(User DB)]
    B --> BD[(Booking DB)]
    P[Payment Service :8083] --> PD[(Payment DB)]
    N --> ND[(Notification DB)]
    B <-->|Kafka events| K[(Kafka)]
    P <-->|Kafka events| K
    K --> N
    U & B & P & N --> M[Prometheus / Grafana]
```

Each service owns its own PostgreSQL database and local transactions. They share one physical server for local development only. There are no cross-service SQL joins or shared distributed XA transactions.

| Module | Responsibility | Data owned |
|---|---|---|
| `common` | Shared event contract, outbox publisher, gRPC protobuf definitions | None |
| `user-service` | Registration, login, logout, opaque bearer sessions, gRPC validation | users, sessions |
| `booking-service` | Events, seating, reservations, Saga state, audit | events, seats, bookings, audit, inbox, outbox |
| `payment-service` | Deterministic payment/refund simulator | payments, inbox, outbox |
| `notification-service` | Stores per-user booking/refund updates | notifications, inbox, outbox |
| `frontend` | React + Vite responsive web app and same-origin Nginx reverse proxy | None |

## 3. Where to start reading the Java code

All service code follows the controller → service → database pattern. Start with:

1. **UserController → UserService → IdentityServer**: registration stores BCrypt-hashed passwords; login issues a random opaque session token whose SHA-256 hash is stored in the database. A gRPC endpoint validates tokens. Booking and Notification services call that endpoint with a two-second deadline.
2. **BookingController → BookingService → RedisSeatLock → BookingTransactions**: REST booking request, Redis mutex, database transaction and outbox event.
3. **BookingWorkflow → BookingTransactions.acceptPayment()**: listens to Kafka payment results and updates reservation state.
4. **PaymentListener → PaymentService**: consumes reservation and refund events, simulates the payment, persists it and emits a result.
5. **NotificationListener → NotificationService**: receives terminal Saga events and stores an in-app notification.
6. **EventStore → OutboxPublisher**: shared event persistence, delivery and duplicate prevention.

The project uses constructor-based dependency injection for explicit, immutable dependencies.

## 4. Booking flow and Saga pattern

```mermaid
sequenceDiagram
    actor User
    participant B as Booking Service
    participant R as Redis
    participant DB as Booking DB
    participant K as Kafka
    participant P as Payment Service
    participant N as Notification Service
    User->>B: POST /api/bookings (Bearer token, idempotency key)
    B->>R: SET mutex token NX PX 15000
    B->>DB: Lock seat row + create PENDING booking + outbox
    DB-->>B: Commit
    B->>R: Lua compare-token and release
    B-->>User: 202 Accepted (PENDING)
    B->>K: BOOKING_REQUESTED
    K->>P: Consume reservation
    P->>K: PAYMENT_SUCCEEDED or PAYMENT_DECLINED
    K->>B: Consume result
    alt Payment succeeded before deadline
        B->>DB: CONFIRMED booking + BOOKED seat
        B->>K: BOOKING_CONFIRMED
    else Payment failed
        B->>DB: FAILED booking + AVAILABLE seat
        B->>K: BOOKING_FAILED
    end
    K->>N: Store notification
    User->>B: GET /api/bookings/{id}
```

This is a **choreography Saga**: each service consumes events and commits its own database transaction. Compensation is a business operation rather than an ACID rollback across all services.

A reservation is valid for five minutes by default (`RESERVATION_SECONDS`). A scheduled sweep expires pending bookings and releases their seats. If payment succeeds late, the original booking becomes/stays EXPIRED, and a refund request is emitted. A seat already reassigned to another booking is not released.

### What prevents double booking?

- Redis atomically tries to acquire a short-lived **mutex** using a random owner token and `SET NX` with a 15-second TTL. Lua compares ownership before releasing it. The mutex reduces contention, but is **not** the five-minute durable reservation.
- PostgreSQL locks the seat row using `SELECT ... FOR UPDATE OF s`. Only the transaction observing AVAILABLE can create a pending booking and transition the seat to LOCKED.
- A conditional update ensures the previous status was AVAILABLE. A partial unique index on `bookings(seat_id)` where status is PENDING or CONFIRMED enforces at most one active booking per seat even if an application mistake occurs.
- Seat confirmation and compensation check the booking ID owning the seat. Late callbacks cannot mutate a different booking's seat.
- If Redis is unavailable, the application falls back to the database guard. This favors correctness over relying on a cache.

**Kafka is not the lock itself.** Its responsibility is to asynchronously propagate Saga transitions. This is a more accurate technical explanation than saying Kafka directly prevents double booking.

### Reliable event delivery

The business change and corresponding outbox row are written in the same local PostgreSQL transaction. A scheduled publisher selects unpublished rows with `FOR UPDATE SKIP LOCKED`, publishes keyed by booking ID to the 12-partition Kafka topic `ticketflow.events.v1`, waits for broker acknowledgement, then marks the rows published. If publishing fails, the DB transaction rolls back and the publisher retries.

Delivery is **at least once**, not exactly once. A crash between sending and marking published can produce duplicates. Every relevant consumer atomically records the event ID in its inbox table while changing its business state. Payment also uses booking ID as a unique business key. Each consumer group independently sees the events; unrelated event types are ignored. No distributed 2-phase commit is used.

### Data and status

- Events: title, category, venue, date, price in integer currency minor units (INR paise; code uses the field name `priceCents`).
- Seats: AVAILABLE → LOCKED → BOOKED, or LOCKED → AVAILABLE.
- Bookings: PENDING → CONFIRMED / FAILED / EXPIRED; refund status NONE → REQUESTED → REFUNDED.
- Payments: SUCCEEDED / DECLINED, with SUCCEEDED → REFUNDED.
- Audit trail: immutable append-only application entries for each booking transition (not a cryptographic or tamper-proof audit log).

## 5. REST API examples

Use nginx gateway `http://localhost:8080`, or direct service ports when running jars.

| Method | Endpoint | Auth |
|---|---|---|
| POST | /api/users | No |
| POST | /api/users/login | No |
| POST | /api/users/logout | Bearer |
| GET | /api/events | No |
| GET | /api/events/{id}/seats | No |
| POST | /api/bookings | Bearer + Idempotency-Key |
| GET | /api/bookings | Bearer |
| GET | /api/bookings/{id} | Bearer (owner only) |
| GET | /api/bookings/{id}/audit | Bearer (owner only) |
| GET | /api/notifications | Bearer |

Registration:

```bash
curl -X POST http://localhost:8080/api/users \
  -H 'Content-Type: application/json' \
  -d '{"name":"Demo User","email":"demo@example.com","password":"DemoPass123!"}'
```

Copy the `token` from its response. Then list events and seats:

```bash
curl http://localhost:8080/api/events
curl http://localhost:8080/api/events/1/seats
```

Reserve an **available** seat. The backend calculates the price itself. Supply a new unique key for each new logical attempt; retain it when retrying the same attempt.

```bash
TOKEN='paste-token-here'
curl -X POST http://localhost:8080/api/bookings \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -H "Idempotency-Key: $(uuidgen)" \
  -d '{"seatId":1,"paymentMode":"APPROVE"}'
curl -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/bookings
curl -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/notifications
```

Use DECLINE to exercise failure compensation. A seat unavailable during reservation returns HTTP 409. A successful request returns 202 and may initially be PENDING.

## 6. Tests

```bash
mvn test
python3 scripts/smoke.py
```

The JUnit integration suite uses a real embedded PostgreSQL instance, not H2 or mocked SQL. It tests concurrent contenders, idempotency and mismatched replay, success, failed-payment rollback, expiration and late payment refund, and access isolation. Run as an ordinary non-root user.

If embedded PostgreSQL has no binary for your platform (e.g. some Apple Silicon setups), use the Compose PostgreSQL container and create a **separate disposable database**, never the development or production database:

```bash
docker compose up -d postgres
docker compose exec postgres psql -U ticketflow -d postgres -c 'CREATE DATABASE ticketflow_test;'
TICKETFLOW_TEST_DB_URL=jdbc:postgresql://localhost:5432/ticketflow_test mvn test
```

The smoke script uses live HTTP, gRPC identity validation and Kafka processing, creates disposable accounts, and books two seats. Use it only in the demo stack.

### Load testing (k6)

Install k6, ensure the full stack is running, and start small:

```bash
VUS=50 k6 run load-tests/seat-contention.js
VUS=100 DURATION=30s k6 run load-tests/browse.js
```

The first tests competing reservation requests against one available seat, requiring exactly one HTTP 202 and expected 409 responses for competitors. The browse workload tests HTTP latency and errors across event and seat reads. Increase concurrency gradually and monitor throughput, p95/p99 latency, errors, Kafka lag, DB connection pool usage and CPU/memory. A 10K-VU test requires sufficient generator and server capacity; do not claim 10K users until actual tests on the intended deployment establish that result.

## 7. Kubernetes deployment (local cluster)

The YAML files use a namespace, single-instance development PostgreSQL/Kafka with PVCs, Redis, separate Deployments and Services for the four microservices, startup/readiness/liveness probes and resource requests/limits. These are demo manifests, not a multi-AZ production design.

Example with an existing **kind** cluster (Docker running):

```bash
docker compose build user-service booking-service payment-service notification-service frontend
kind load docker-image ticketflow/user-service:1.0.0 ticketflow/booking-service:1.0.0 \
  ticketflow/payment-service:1.0.0 ticketflow/notification-service:1.0.0 ticketflow/frontend:1.0.0
kubectl apply -f k8s/core.yaml
kubectl -n ticketflow get pods -w
kubectl -n ticketflow port-forward svc/frontend 8080:80
```

Open the frontend at http://localhost:8080. For Minikube, use `minikube image load` instead. If running Compose concurrently, stop it before forwarding the same host port.

Scale Booking Service manually or enable HPA after installing Metrics Server:

```bash
kubectl -n ticketflow scale deployment booking-service --replicas=2
kubectl apply -f k8s/hpa.yaml
kubectl -n ticketflow get hpa
```

Prometheus discovers eligible service pods even when scaled. Add monitoring:

```bash
kubectl apply -f k8s/monitoring.yaml
kubectl -n ticketflow port-forward svc/grafana 3000:3000
```

Optional ELK on a local development K8s cluster with sufficient resources:

```bash
kubectl apply -f k8s/logging.yaml
kubectl -n ticketflow port-forward svc/kibana 5601:5601
```

This optional Filebeat DaemonSet mounts node logs read-only and filters TicketFlow application container logs; Logstash sends them to Elasticsearch. Cluster policy must allow this hostPath-based logging pattern. Configure authentication, TLS, retention, access control and persistent storage before deploying observability in a real environment. To remove the disposable namespace and its resources (including PVCs), use `kubectl delete namespace ticketflow`.

## 8. Production work not included

- Actual payment provider, payment-provider idempotency and reconciliation, signed webhooks, PCI-related handling, real refunds.
- Gateway authentication policy, TLS/mTLS, secret manager, service authorization, rate limiting, abuse controls, strong account recovery and session revocation policy.
- Highly available multi-broker Kafka, replicated PostgreSQL/Redis, backups, capacity planning, database migrations with deployment coordination.
- Business-specific dead letter/re-drive tooling; Kafka retries deliberately favor preserving failed events, so persistent malformed events require operator attention.
- Outbox/inbox retention, alerting, distributed tracing, email/SMS delivery, admin event creation and real event inventory.
- Verified 10K concurrency or production uptime. Grafana metrics are operational indicators, not a performance certification.

The application is a strong learning and interview foundation, with separate services and concrete correctness mechanisms. It should not be exposed to the public internet as-is.
