# AutoPass

Backend that simulates an automatic payment platform for tolls and parking. Drivers register vehicles and tags and keep a digital wallet; partners (toll booths, parking lots) charge them through a secured, idempotent API.

> Portfolio project. All payments are simulated; no real payment data is handled.

[![CI](https://github.com/gbrielzera/AutoPass-JAVA/actions/workflows/ci.yml/badge.svg)](https://github.com/gbrielzera/AutoPass-JAVA/actions/workflows/ci.yml)

## Highlights

- **Idempotent charges** — `Idempotency-Key` + request fingerprint; retries return the original result, concurrent duplicates charge once ([ADR 002](docs/adr/002-idempotent-charges.md)).
- **Concurrency-safe wallet** — pessimistic row lock, append-only ledger enforced by database triggers; proven with parallel-request tests ([ADR 003](docs/adr/003-pessimistic-wallet-locking.md)).
- **Two authentication models** — JWT for people, OAuth2 *client credentials* for partner systems, with immediate token revocation ([ADR 005](docs/adr/005-stateless-jwt-and-oauth2-client-credentials.md)).
- **gRPC charge endpoint** — the same use case over gRPC, reusing the domain service and the same partner tokens ([ADR 006](docs/adr/006-grpc-charge-endpoint.md)).
- **Async notifications** — after-commit events, failure tracking and scheduled retry ([ADR 004](docs/adr/004-after-commit-async-notifications.md)).
- **Invariants live in the database** too: one ACTIVE tag per vehicle, one APPROVED charge per reference, no negative balance, immutable ledger.
- 110 JUnit tests (unit + integration against a real MySQL via Testcontainers) plus 10 black-box [Karate](src/test/resources/karate) API scenarios.

## Stack

Java 21 · Spring Boot 4 · Spring Security (OAuth2 resource server) · Spring Data JPA / Hibernate · MySQL 8.4 · Flyway · springdoc OpenAPI · JUnit 5 · Mockito · Testcontainers · Docker · GitHub Actions

Architecture, ER and sequence diagrams: [docs/architecture.md](docs/architecture.md). Decisions: [docs/adr](docs/adr).

## Running

Everything in containers:

```bash
cp .env.example .env        # optional; set ADMIN_EMAIL / ADMIN_PASSWORD to create the first admin
docker compose up -d --build
```

For development (app from the IDE or Maven, only MySQL in Docker):

```bash
docker compose up -d mysql
ADMIN_EMAIL=admin@autopass.local ADMIN_PASSWORD=choose-a-password ./mvnw spring-boot:run
```

- API: http://localhost:8080 · Swagger UI: http://localhost:8080/swagger-ui.html (use **Authorize** with a token) · Health: `/actuator/health`

Tests (need Docker running for Testcontainers):

```bash
./mvnw verify
```

`KarateApiTest` starts the real application on a random port (with a Testcontainers MySQL) and runs the Karate features in `src/test/resources/karate` over HTTP: charge + idempotency, authorization boundaries (including credential rotation killing a partner token) and asynchronous notifications. Run only them with `./mvnw test -Dtest=KarateApiTest`; the HTML report is written to `target/karate-reports`.

## Configuration

| Variable | Default | Purpose |
|---|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | local MySQL | datasource |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | empty | first ADMIN, created at startup only when both are set |
| `AUTOPASS_GRPC_ENABLED`, `AUTOPASS_GRPC_PORT` | `true`, `9090` | gRPC server (port `0` picks a free port) |
| `JWT_TTL` / `JWT_PARTNER_TTL` | `PT1H` / `PT15M` | access token lifetimes |

MySQL must run with `log_bin_trust_function_creators=1` (already set in `docker-compose.yml`), because the ledger triggers are created by a non-SUPER user. Managed databases need it in their parameter group.

## API overview

| Area | Endpoints | Who |
|---|---|---|
| Auth | `POST /api/v1/auth/register`, `/auth/login`, `GET /auth/me` | public / any |
| Vehicles & tags | `/api/v1/vehicles`, `/vehicles/{id}/tags`, `/tags/{id}/status` | driver (admin can block tags) |
| Wallet | `GET /wallet`, `POST /wallet/top-ups` (simulated), `GET /wallet/transactions` | driver |
| Partners | `/api/v1/partners`, `/{id}/credentials` (rotate / revoke) | admin |
| Partner token | `POST /oauth2/token` (`grant_type=client_credentials`) | partner |
| Charges | `POST /api/v1/transactions` + `Idempotency-Key`, `GET /transactions[/{id}]` | partner writes; each role reads its own |
| Notifications | `GET /api/v1/notifications`, `PATCH /{id}/read` | driver |

### Charge semantics

| Outcome | HTTP | Body |
|---|---|---|
| Approved | `201` | transaction, status `APPROVED` |
| Refused by business rule (no balance, tag blocked...) | `422` | the *recorded* transaction, status `REJECTED` + `rejectionReason` |
| Same key, same content | same as the first answer | header `Idempotent-Replayed: true` |
| Same key, different content | `422` | error `IDEMPOTENCY_KEY_REUSED` |
| Reference already approved | `409` | error `DUPLICATE_REFERENCE` |

A refusal still returns the transaction (with its id) so the partner can reconcile it.

### gRPC

`CreateCharge` in [`src/main/proto/charge.proto`](src/main/proto/charge.proto), port 9090. Authenticate with the same partner token (`authorization: Bearer ...` metadata) and send the `idempotency-key` metadata. A business refusal is a normal response with `status: REJECTED`; protocol problems use status codes (`UNAUTHENTICATED`, `PERMISSION_DENIED`, `INVALID_ARGUMENT`, `ALREADY_EXISTS`, `FAILED_PRECONDITION`).

```bash
grpcurl -plaintext -import-path src/main/proto -proto charge.proto \
  -H "authorization: Bearer $PTOKEN" -H "idempotency-key: passage-0002" \
  -d '{"tag_code":"TAG-DEMO-0001","amount":"5.00","external_reference":"passage-0002"}' \
  localhost:9090 autopass.v1.ChargeService/CreateCharge
```

## Toll simulator (Kotlin)

[`tools/toll-simulator`](tools/toll-simulator) is a standalone Kotlin + coroutines tool that behaves like many toll booths at once. It provisions a partner and a driver through the public API, then fires charges concurrently over REST, gRPC or both. A share of the passages is sent twice at the same instant with the same idempotency key. At the end it audits the driver's wallet and **fails (exit code 1)** if money does not add up.

```bash
./mvnw -f tools/toll-simulator/pom.xml package        # builds target/toll-simulator.jar (also runs its unit tests)
java -jar tools/toll-simulator/target/toll-simulator.jar \
  --admin-email "$ADMIN_EMAIL" --admin-password "$ADMIN_PASSWORD" \
  --protocol mixed --passages 60 --concurrency 20
```

With the defaults (balance 100.00, amount 7.50) exactly 13 passages must be approved, whatever the interleaving. Run `--help` for all options. The gRPC stubs are generated from the same `charge.proto` the API serves.

## Demo

```bash
BASE=http://localhost:8080
# 1. a driver registers, logs in, adds a vehicle + tag and tops up R$ 20
curl -s $BASE/api/v1/auth/register -H 'Content-Type: application/json' \
  -d '{"name":"Maria Silva","email":"maria@example.com","password":"a-strong-password","cpf":"52998224725"}'
TOKEN=$(curl -s $BASE/api/v1/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"maria@example.com","password":"a-strong-password"}' | jq -r .accessToken)
VEHICLE=$(curl -s $BASE/api/v1/vehicles -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"plate":"ABC1D23","model":"Gol","brand":"VW","color":"Prata","vehicleType":"CAR"}' | jq -r .id)
curl -s $BASE/api/v1/vehicles/$VEHICLE/tags -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"code":"TAG-DEMO-0001"}'
curl -s $BASE/api/v1/wallet/top-ups -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"amount":20.00}'

# 2. an admin registers a partner and gets its credentials (the secret is shown only once)
ADMIN=$(curl -s $BASE/api/v1/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"'$ADMIN_EMAIL'","password":"'$ADMIN_PASSWORD'"}' | jq -r .accessToken)
CREDS=$(curl -s $BASE/api/v1/partners -H "Authorization: Bearer $ADMIN" -H 'Content-Type: application/json' \
  -d '{"name":"Toll Plaza North","document":"11222333000181","partnerType":"TOLL"}')

# 3. the partner gets a token and charges R$ 15 twice with the same key
PTOKEN=$(curl -s $BASE/oauth2/token -d grant_type=client_credentials \
  -d client_id=$(echo $CREDS | jq -r .clientId) -d client_secret=$(echo $CREDS | jq -r .clientSecret) | jq -r .access_token)
for i in 1 2; do
  curl -si $BASE/api/v1/transactions -H "Authorization: Bearer $PTOKEN" -H 'Idempotency-Key: passage-0001' \
    -H 'Content-Type: application/json' \
    -d '{"tagCode":"TAG-DEMO-0001","amount":15.00,"externalReference":"passage-0001"}' | grep -E 'HTTP|Idempotent|status'
done
# -> 201 APPROVED, then 201 with Idempotent-Replayed: true. The wallet balance is R$ 5.00, not -10.00.
```

## Design trade-offs

- **Modular monolith** instead of microservices: one ACID transaction per charge ([ADR 001](docs/adr/001-modular-monolith.md)).
- **Refusals are data, not exceptions**: they are committed as REJECTED transactions, which keeps an audit trail and makes them replayable.
- **Notifications are best-effort** (no outbox yet): documented in ADR 004.
- **JWT signing key is generated at startup**: tokens do not survive a restart and the app is single-instance until the key is externalised (ADR 005).

## Roadmap

Rate limiting on login and token endpoints · transactional outbox · idempotency-key expiry · AWS deployment.
