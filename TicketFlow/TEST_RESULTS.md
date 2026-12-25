# Verification results

The project was compiled and tested on Linux x86_64 with Java 21 and Maven 3.9.9. The local environment provided a Java runtime without a complete JDK release-symbol file, so the verification command used Java 21 source/target compiler parameters. For a normal JDK 21 installation, use the commands from README.

## Maven build — PASS

All reactor modules packaged successfully:
- common
- user-service
- booking-service
- payment-service
- notification-service

## JUnit/PostgreSQL integration — PASS

Seven tests passed with zero failures, zero errors and zero skips. They used PostgreSQL 14.15 (embedded test distribution).

| Test | Result |
|---|---|
| 32 concurrent requests for one seat | Exactly one pending booking and one outbox event; remaining requests rejected |
| Idempotent booking retry & mismatched input | Same original booking returned; mismatched input rejected |
| Successful payment event & duplicate delivery | Seat booked, booking confirmed, single transition |
| Declined payment | Seat returned to available |
| Expiration / late payment after seat reassignment | Old booking expired and refunded; new owner's seat preserved |
| Late success before expiry sweep | Reservation expired and refund requested |
| Ownership isolation | Access to another user's booking rejected |

## Cross-service smoke test — PASS

Ran the four real packaged Spring Boot processes with local PostgreSQL 14.15, Kafka 3.9.0, and Redis 8.0.2. All four readiness endpoints reported UP. The smoke test exercised live REST, gRPC and Kafka:

```
PASS: approved payment, idempotent replay, booking ownership, audit
PASS: declined payment releases seat
PASS: one winner from 16 concurrent attempts
PASS: Kafka notification delivery
ALL SMOKE CHECKS PASSED
```

The cross-service smoke test also passed separately with Redis disabled, exercising the authoritative PostgreSQL reservation path.

## Configuration and frontend

- All Compose and Kubernetes YAML files and the Grafana JSON dashboard parsed successfully.
- React/Vite production build completed successfully with Node.js 24.24.0 and React 19.2.0.
- All four frontend API unit tests passed (reservation headers/body, API error mapping, logout response, unique request keys).
- Chromium browser smoke test passed with three local API stand-ins routed through the built Vite preview. It exercised event search/category filters, account creation, seat selection, simulated connection failure followed by same-key retry, approved/declined bookings, audit trail, notifications, sign-out and a 390px-wide mobile layout.
- The backend Java source was unchanged in this frontend revision. The previous real-service integration results above still apply to that backend; the React browser test did not reconnect to a real Spring Boot stack.
- Docker Engine and a Kubernetes cluster were not available in the verification environment, so the container builds, Kubernetes deployment, ELK pipeline, Grafana dashboard visual rendering and a fresh end-to-end deployment of the React app with real Spring Boot services were **not executed** here.
- The included k6 scripts were not run at 10,000 VUs; there is no 10K capacity claim.
- Simulated payment and in-app notification delivery were verified. No real monetary transaction or external email/SMS delivery is implemented.

This is a tested backend reference implementation and reproducible local-development project, not a production deployment certification.
