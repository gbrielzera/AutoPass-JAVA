# Architecture

Diagrams are written in Mermaid, which GitHub renders directly.

## Data model

```mermaid
erDiagram
    USERS ||--|| WALLETS : owns
    USERS ||--o{ VEHICLES : owns
    VEHICLES ||--o{ TAGS : "has (one ACTIVE at a time)"
    WALLETS ||--o{ WALLET_TRANSACTIONS : "append-only ledger"
    PARTNERS ||--o{ TRANSACTIONS : submits
    TAGS |o--o{ TRANSACTIONS : "charged through"
    WALLETS |o--o{ TRANSACTIONS : "debited by"
    TRANSACTIONS |o--o{ WALLET_TRANSACTIONS : "explains debit"
    USERS ||--o{ NOTIFICATIONS : receives
    TRANSACTIONS ||--o{ NOTIFICATIONS : "triggers"

    USERS { bigint id PK "email unique, cpf unique" varchar role "DRIVER | ADMIN" varchar status }
    WALLETS { bigint id PK decimal balance "CHECK >= 0" varchar status }
    VEHICLES { bigint id PK varchar plate UK varchar vehicle_type varchar status }
    TAGS { bigint id PK varchar code UK varchar status "ACTIVE | BLOCKED | INACTIVE" }
    PARTNERS { bigint id PK varchar document UK varchar client_id UK int credential_version }
    TRANSACTIONS { bigint id PK varchar idempotency_key "UK with partner" varchar external_reference decimal amount varchar status "APPROVED | REJECTED" varchar rejection_reason }
    WALLET_TRANSACTIONS { bigint id PK varchar type "CREDIT | DEBIT" decimal balance_before decimal balance_after }
    NOTIFICATIONS { bigint id PK varchar type varchar status "PENDING | SENT | FAILED" int attempts }
```

## Charge sequence

```mermaid
sequenceDiagram
    autonumber
    participant P as Partner
    participant API as TransactionController
    participant S as ChargeService
    participant C as ChargeProcessor (1 DB transaction)
    participant DB as MySQL
    participant L as Notification listener (async)

    P->>API: POST /api/v1/transactions + Idempotency-Key
    API->>S: charge(partner, key, request)
    S->>C: process()
    C->>DB: find by (partner, key)
    alt key already used
        DB-->>C: stored transaction
        C-->>S: replay (same content) or IDEMPOTENCY_KEY_REUSED
    else new key
        C->>DB: resolve tag, vehicle, owner
        C->>DB: SELECT wallet FOR UPDATE
        C->>DB: INSERT transaction (unique key)
        alt eligible and balance covers amount
            C->>DB: INSERT ledger DEBIT, update balance, status APPROVED
        else refused
            C->>DB: status REJECTED + reason
        end
        C->>DB: COMMIT
        C--)L: ChargeProcessedEvent (AFTER_COMMIT)
        L->>DB: INSERT notification, deliver (retry if it fails)
    end
    S-->>API: result
    API-->>P: 201 APPROVED / 422 REJECTED (+ Idempotent-Replayed on replay)
    Note over S,DB: A concurrent request with the same key hits the unique index;<br/>S catches it and returns the winner's result.
```

## Module map

```mermaid
flowchart LR
    auth --> user
    vehicle --> user
    tag --> vehicle
    wallet --> user
    partner
    transaction --> partner & tag & wallet
    notification -. "event" .-> transaction
    security --> user & partner
```
