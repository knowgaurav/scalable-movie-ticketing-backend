# Scalable Movie Ticketing Backend

A production-oriented RESTful Movie Ticket Booking Backend built with **Java 25 LTS**, **Spring Boot 4**, **PostgreSQL**, **Redis**, and **Apache Kafka**.

Designed to handle concurrent seat bookings safely while scaling read-heavy catalog traffic and asynchronous post-booking workflows.

## Tech Stack

| Layer | Technology |
|---|---|
| Language & Runtime | Java 25 LTS (Virtual Threads enabled) |
| Framework | Spring Boot 4.2, Spring Web, Spring Validation |
| Persistence | Spring Data JPA, Hibernate, PostgreSQL 17, Flyway |
| Security | Spring Security, Stateless JWT (JJWT), BCrypt |
| Caching & Seat Holds | Redis (Catalog caching + TTL seat locks) |
| Async Events | Apache Kafka (Booking notifications) |
| Observability | Spring Boot Actuator, Micrometer / Prometheus |
| API Docs | OpenAPI 3 / Swagger UI (`springdoc-openapi`) |
| Testing | JUnit 5, Spring Boot Test, Testcontainers |
| Containerization | Docker, Docker Compose |

## Architecture Overview

```text
Client (Web / Mobile / Postman)
          |
          v
  REST Controllers + Rate Limiting + JWT Security Filter
          |
          v
     Service Layer (Transactions, Pessimistic Locking, Redis Seat Holds)
       /      |       \
      v       v        v
  PostgreSQL Redis   Kafka (Async Events)
```

## Getting Started

### Prerequisites

- Java 25 LTS (or Docker)
- Docker Desktop (for PostgreSQL, Redis, and Testcontainers)

### 1. Configure Environment Variables

```bash
cp .env.example .env
```

Update `.env` with your local credentials and a Base64-encoded 256-bit `JWT_SECRET`.

### 2. Start Infrastructure (PostgreSQL & Redis)

```bash
docker compose up -d postgres redis
```

### 3. Run the Application Locally

```bash
./mvnw spring-boot:run
```

The API will be available at:
- Application: `http://localhost:8080`
- Health Check: `http://localhost:8080/hello` and `http://localhost:8080/actuator/health`
- Swagger UI: `http://localhost:8080/swagger-ui/index.html`

### 4. Run Tests

```bash
./mvnw clean test
```

### 5. Run Full Stack with Docker Compose

```bash
docker compose up --build
```

## Project Roadmap

- **Phase 0 (Base Setup):** Spring Boot 4 + Java 25 scaffold, Docker Compose, OpenAPI/Swagger, Actuator, Health endpoint.
- **Phase 1 (Data Layer):** PostgreSQL, Spring Data JPA, Flyway migrations, domain entities (`movies`, `theaters`, `screens`, `movie_shows`, `seats`, `app_users`, `bookings`, `booking_seats`).
- **Phase 2 (Movie Catalog APIs):** CRUD endpoints, title search & price filtering, Java `record` DTOs, Jakarta validation, global exception handling (`ProblemDetail`).
- **Phase 3 (Authentication & Security):** BCrypt registration/login, stateless JWT filter, public vs protected routes.
- **Phase 4 (Transactional Booking Engine):** Pessimistic locking (`PESSIMISTIC_WRITE`), DB unique constraint `(show_id, seat_id)`, concurrency integration tests with Testcontainers.
- **Phase 5 (Redis Caching & TTL Seat Holds):** Cache-aside movie/show reads and distributed temporary seat holds before checkout confirmation.
- **Phase 6 (Rate Limiting & Observability):** Bucket4j/Redis rate limiting, structured JSON logging, Prometheus metrics.
- **Phase 7 (Event-Driven Notifications):** Kafka producer/consumer for asynchronous booking confirmation events.
