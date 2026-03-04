# AVA Production Application

Enterprise production service for order management, payment processing, and user management.

## Stack

- **Java 11** · Spring Boot 2.6.3 · Spring Security · Spring Data JPA
- **PostgreSQL** · H2 (embedded, dev)
- **Log4j 2.14.0** · Maven 3.8

## Modules

| Module | Description |
|---|---|
| `OrderService` | Order lifecycle, pricing, fulfilment |
| `PaymentService` | Payment processing, fraud detection, reconciliation |
| `UserController` | REST endpoints for user management |
| `AuthService` | Authentication, token management, session handling |
| `BatchProcessor` | Scheduled jobs — reconciliation, reporting, queue processing |

## Running Locally

```bash
mvn clean spring-boot:run
```

App starts on `http://localhost:8080`

H2 console: `http://localhost:8080/h2-console`
Actuator: `http://localhost:8080/actuator`

## Configuration

See `src/main/resources/application.properties`.

## CI/CD

GitHub Actions pipeline defined in `.github/workflows/ci.yml`.
Deploys automatically to staging on `develop` push, production on `main` push.

## Known Issues

- [ ] SonarQube quality gate not yet enforced in pipeline
- [ ] OWASP dependency check not integrated
- [ ] Log volume spikes under load — under investigation (see `logs/application.log`)
- [ ] Connection pool exhaustion during peak traffic — JIRA AVA-1823
- [ ] Batch job retry loop — JIRA AVA-1891
