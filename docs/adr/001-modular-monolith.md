# ADR 001 — Modular monolith

**Status:** accepted

## Context
The domain (users, wallets, partners, charges, notifications) is small, but charging needs a
consistent wallet debit, a ledger line and a transaction record at the same time.

## Decision
One Spring Boot application organised in modules (`user`, `vehicle`, `tag`, `wallet`, `partner`,
`transaction`, `notification`, `auth`), each with its own controller / service / repository /
entity layers. Modules talk through services and application events, not through each other's
repositories where it can be avoided.

## Consequences
- A charge is a single ACID database transaction: no sagas, no distributed consistency problem.
- One deployable unit, simple to run (`docker compose up`).
- Module boundaries stay explicit, so a module (e.g. notifications) could be extracted later: it
  already communicates through an event.
- Trade-off: the modules share one database and one release cycle.
