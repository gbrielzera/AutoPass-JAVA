# AutoPass

Backend that simulates an automatic payment platform for tolls and parking: drivers register vehicles and tags, keep a digital wallet, and partners (toll booths, parking lots) charge them through a secured API.

> Portfolio project. All payments are simulated; no real payment data is handled.

## Stack

Java 21 · Spring Boot 4 · Spring Security (OAuth2 resource server / JWT) · Spring Data JPA · MySQL 8 · Flyway · Testcontainers · Docker

## Running locally

```bash
docker compose up -d mysql
./mvnw spring-boot:run
```

Copy `.env.example` to `.env` to override database credentials.

## Status

Phase 0 (project setup) done. See the roadmap in `docs/` as it grows.
