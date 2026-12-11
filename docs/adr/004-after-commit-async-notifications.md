# ADR 004 — Notifications after commit, asynchronously

**Status:** accepted

## Context
Drivers should be told about charges, but a slow or failing notification channel must never slow
down or fail a charge, and a rolled-back charge must never notify anyone.

## Decision
- The charge publishes a `ChargeProcessedEvent`. The listener is
  `@TransactionalEventListener(AFTER_COMMIT)` + `@Async` on a small bounded executor
  (caller-runs when saturated, so nothing is silently dropped).
- The notification row has a UNIQUE `(transaction_id, type)` index, which makes handling idempotent.
- Delivery is a separate step. A failure is stored on the row (`FAILED`, attempts, last error) and a
  scheduled job retries up to 3 times. Abandoned `PENDING` rows are picked up too.

## Consequences
- The partner's response time is independent of notification work.
- If the process dies between commit and the listener, the event is lost (no outbox). Accepted for
  a simulated channel; the transactional outbox pattern is the production answer.
- With several instances every instance runs the retry job; a distributed lock would be needed.
