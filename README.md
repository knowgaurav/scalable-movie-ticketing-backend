# Scalable Movie Ticketing Backend

A production-oriented, concurrency-safe RESTful Movie Ticket Booking Backend built with **Java 25 LTS**, **Spring Boot 4.2**, **PostgreSQL 17**, **Redis 7**, and **Apache Kafka**.

Designed to prevent double bookings under heavy concurrency while scaling read-heavy catalog traffic, protecting checkout flows with distributed TTL seat holds, and decoupling post-booking notifications via event-driven messaging.

## Key Engineering Highlights

- **Multi-Layered Double-Booking Prevention:**
  1. **Distributed Checkout Holds (Redis Lua):** Atomic all-or-nothing multi-seat `SET ... PX` holds prevent seat contention during checkout without leaking partial holds, paired with owner-verified Lua release.
  2. **Pessimistic Row Locking (PostgreSQL):** `@Transactional` bookings acquire a `PESSIMISTIC_WRITE` lock (`SELECT ... FOR NO KEY UPDATE`) on the target `movie_shows` row, serializing concurrent bookings per show while letting different shows scale in parallel.
  3. **Database Unique Constraint:** `UNIQUE (show_id, seat_id)` on `booking_seats` acts as a final integrity guarantee, verified by a **10-thread concurrency integration test** against real PostgreSQL 17.
- **High-Throughput Catalog Reads:** Redis cache-aside caching (`@Cacheable` / `@CachePut` / `@CacheEvict`) with Jackson 3 JSON serialization, `SCAN`-based eviction, and transaction-aware cache commits.
- **Event-Driven Notifications (Apache Kafka):** Immutable versioned `BookingConfirmedEvent` envelopes published strictly after DB commit (`@TransactionalEventListener(AFTER_COMMIT)`), consumed idempotently via a durable PostgreSQL `processed_events` marker (`ON CONFLICT DO NOTHING`), with bounded exponential backoff and Dead-Letter Topic (`booking.confirmed.dlt`) routing.
- **Security, Rate Limiting & Observability:** Stateless JWT (`HS256`) with Spring Security 7 lambda DSL, BCrypt (strength 12), atomic Redis Lua rate limiting (`429` + `X-RateLimit-*` + `Retry-After`), RFC 9457 `ProblemDetail` errors, `X-Request-Id` MDC correlation, Java 25 Virtual Threads, Prometheus metrics, and native Logstash JSON logging (`prod` profile).

---

## System Architecture

```mermaid
flowchart LR
    Client["Client (Web / Mobile / Swagger)"] --> Corr["X-Request-Id MDC Filter"]
    Corr --> Sec["Spring Security 7 + JWT Filter"]
    Sec --> RL["Atomic Redis Rate Limiter"]
    RL --> Ctrl["REST Controllers"]
    Ctrl --> Svc["Service Layer (@Transactional)"]
    Svc --> PG[("PostgreSQL 17\nFlyway + Pessimistic Lock\n+ UNIQUE(show_id, seat_id)")]
    Svc --> Redis[("Redis 7\nCatalog Cache +\nAtomic Lua Seat Holds")]
    Svc -->|"AFTER_COMMIT"| Kafka[["Apache Kafka (KRaft)\nbooking.confirmed"]]
    Kafka --> Consumer["Idempotent Consumer\n(processed_events + .dlt)"]
    Svc --> Prom["Actuator Probes &\nPrometheus Metrics"]
```

---

## Tech Stack

| Layer | Technology |
|---|---|
| Language & Runtime | Java 25 LTS (Virtual Threads enabled) |
| Framework | Spring Boot 4.2.1, Spring WebMVC, Jakarta Validation |
| Persistence | Spring Data JPA, Hibernate 7, PostgreSQL 17, Flyway |
| Security | Spring Security 7, Stateless JWT (JJWT `0.12.6`), BCrypt (strength 12) |
| Caching & Locking | Spring Data Redis 4, Redis 7 (Catalog cache, Lua TTL holds, Lua rate limiter) |
| Messaging | Spring Kafka, Apache Kafka (KRaft), Dead-Letter Topic |
| Observability | Spring Boot Actuator (liveness/readiness), Micrometer Prometheus, MDC, Logstash JSON (`prod`) |
| API Docs | OpenAPI 3 / Swagger UI (`springdoc-openapi` `3.3.1`) |
| Testing | JUnit 5, Mockito, `RestTestClient`, Testcontainers 2 (PostgreSQL 17, Redis 7, Kafka) |
| CI & Containers | GitHub Actions, Layered Multi-Stage Dockerfile (`jarmode=tools`), Docker Compose |

---

## Database Schema (Flyway Managed)

Managed via versioned migrations ([V1__init_schema.sql](src/main/resources/db/migration/V1__init_schema.sql) and [V2__create_processed_events.sql](src/main/resources/db/migration/V2__create_processed_events.sql)) with `spring.jpa.hibernate.ddl-auto=validate` and pooled sequences (`INCREMENT BY 50`) for Hibernate JDBC batching:

| Table | Purpose | Key Constraints |
|---|---|---|
| `movies` | Movie catalog & pricing | `NUMERIC(10,2)`, `@Version` |
| `theaters` | Theater locations | Indexed by `city` |
| `screens` | Auditoriums per theater | `UNIQUE (theater_id, name)` |
| `seats` | Seats per screen | `UNIQUE (screen_id, seat_number)` |
| `movie_shows` | Scheduled shows | `UNIQUE (screen_id, show_time)`, `@Version` |
| `app_users` | Registered users & BCrypt hashes | `UNIQUE (email)` |
| `bookings` | Confirmed user bookings | `NUMERIC(12,2)`, `@Version` |
| `booking_seats` | Show-to-seat booking mapping | **`UNIQUE (show_id, seat_id)`** |
| `processed_events` | Kafka consumer idempotency log | `PRIMARY KEY (event_id)` |

---

## API Endpoints

Base URL: `http://localhost:8080` · Swagger UI: `http://localhost:8080/swagger-ui.html`

### Health & Observability
| Method | Endpoint | Access | Description |
|---|---|---|---|
| `GET` | `/hello` | Public | Liveness JSON response (`HealthResponse`) |
| `GET` | `/actuator/health/liveness` | Public | Container liveness probe |
| `GET` | `/actuator/health/readiness` | Public | Container readiness probe |
| `GET` | `/actuator/prometheus` | Authenticated | Prometheus OpenMetrics scrape endpoint |

### Authentication
| Method | Endpoint | Access | Description |
|---|---|---|---|
| `POST` | `/api/auth/register` | Public (Rate-limited) | Register user (email + password ≥ 8 chars) → `201` |
| `POST` | `/api/auth/login` | Public (Rate-limited) | Authenticate and receive Bearer JWT → `200` |

### Movies
| Method | Endpoint | Access | Description |
|---|---|---|---|
| `GET` | `/movies` | Public (Cached) | Paginated movies (`?page=0&size=20&sort=price,asc`) |
| `GET` | `/movies/{id}` | Public (Cached) | Get movie by ID |
| `GET` | `/movies/search?title=Inception` | Public | Case-insensitive title search |
| `GET` | `/movies/filter?maxPrice=300` | Public | Filter by maximum ticket price |
| `POST` | `/movies` | Authenticated | Create a movie → `201` + `Location` |
| `PUT` | `/movies/{id}` | Authenticated | Full movie update → `200` |
| `PATCH` | `/movies/{id}` | Authenticated | Update movie price → `200` |
| `DELETE` | `/movies/{id}` | Authenticated | Delete movie (`409` if shows exist) → `204` |

### Show Seats, Holds & Bookings
| Method | Endpoint | Access | Description |
|---|---|---|---|
| `GET` | `/api/shows/{showId}/seats` | Public | Live seat map (`AVAILABLE`, `HELD`, `BOOKED`) |
| `POST` | `/api/shows/{showId}/holds` | Authenticated (Rate-limited) | Atomically hold seats in Redis (5m TTL) → `201` |
| `DELETE` | `/api/shows/{showId}/holds` | Authenticated | Release caller-owned seat holds → `204` |
| `POST` | `/api/bookings` | Authenticated (Rate-limited) | Confirm seat booking with pessimistic lock → `201` |
| `GET` | `/api/bookings/me` | Authenticated | Paginated booking history (N+1-free) |
| `GET` | `/api/bookings/{id}` | Authenticated (Owner) | Owner-scoped booking details |

All error responses adhere to **RFC 9457 `application/problem+json`** with stable `errorCode` values (`MOVIE_NOT_FOUND`, `SEAT_ALREADY_BOOKED`, `SEAT_TEMPORARILY_HELD`, `RATE_LIMIT_EXCEEDED`, `VALIDATION_FAILED`, etc.).

---

## Getting Started

### Prerequisites
- Java 25 LTS (for local Maven runs)
- Docker Desktop (for Docker Compose & Testcontainers)

### 1. Run Full Stack via Docker Compose (Fastest)

```bash
cp .env.example .env
# Generate a 256-bit Base64 JWT secret and set JWT_SECRET in .env:
openssl rand -base64 32

docker compose up --build
```

Services started:
- **App:** `http://localhost:8080` (`http://localhost:8080/swagger-ui.html`)
- **PostgreSQL 17:** `localhost:5432`
- **Redis 7:** `localhost:6379`
- **Apache Kafka (KRaft):** `localhost:9092`

Stop and clean up:
```bash
docker compose down -v
```

### 2. Run Locally with Dev Sample Data

```bash
docker compose up -d postgres redis kafka

export JWT_SECRET=$(openssl rand -base64 32)
SPRING_PROFILES_ACTIVE=dev ./mvnw spring-boot:run
```

The `dev` profile runs `DevDataSeeder` on an empty database to populate sample movies, a theater, a screen, 20 seats (`A1`–`B10`), and 2 shows for immediate Swagger/cURL testing.

### 3. Quick cURL Walkthrough

```bash
# 1. Register & login
curl -s -X POST http://localhost:8080/api/auth/register \
  -H "Content-Type: application/json" \
  -d '{"email":"alice@example.com","password":"password123"}'

TOKEN=$(curl -s -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"alice@example.com","password":"password123"}' | jq -r .accessToken)

# 2. Hold seats A1 & A2 for show 1
curl -s -X POST http://localhost:8080/api/shows/1/holds \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"seatIds":[1,2]}'

# 3. Confirm booking
curl -s -X POST http://localhost:8080/api/bookings \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"showId":1,"seatIds":[1,2]}'
```

---

## Automated Testing

Run the full suite (requires Docker running for Testcontainers PostgreSQL 17, Redis 7, and Kafka):

```bash
./mvnw clean verify
```

The suite includes **69 automated tests** across the full testing pyramid:
- **Unit tests:** `MovieServiceTest`, `BookingServiceTest`, `JwtServiceTest`, `JwtPropertiesTest`
- **WebMVC slice tests:** `HealthControllerTest`, `GlobalExceptionHandlerTest`, `MovieControllerTest`
- **JPA persistence tests:** `TicketingPersistenceTest` (Flyway validation, unique constraints, `PESSIMISTIC_WRITE`)
- **Full-stack integration tests:** `MovieIntegrationTest`, `AuthIntegrationTest`, `BookingIntegrationTest`, `RedisCachingAndSeatHoldIntegrationTest`, `RateLimitAndObservabilityIntegrationTest`, `BookingKafkaIntegrationTest`
- **Multi-threaded concurrency tests:** `BookingConcurrencyIntegrationTest` (10 threads racing for identical seats → exactly 1 `201` & 9 `409`; 2 threads racing for overlapping seats → exactly 1 `201` & 1 `409`)
