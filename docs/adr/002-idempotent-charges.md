# ADR 002 — Idempotent charges

**Status:** accepted

## Context
Partners call `POST /transactions` over an unreliable network and will retry on timeouts. A retry
must never debit a driver twice.

## Decision
- The partner sends an `Idempotency-Key` header. `(partner_id, idempotency_key)` is a UNIQUE index.
- Each attempt stores a SHA-256 of its normalized content. Same key + same content returns the
  stored result (header `Idempotent-Replayed: true`); same key + different content is refused with
  422 `IDEMPOTENCY_KEY_REUSED`.
- The transaction row is inserted *before* any money moves, so concurrent duplicates collide on the
  unique index. The loser catches the violation outside its transaction and returns the winner's result.
- Separately, a reference (e.g. one toll passage) can be APPROVED only once per partner: a generated
  column holds the reference only while APPROVED and carries a UNIQUE index. A rejected attempt can
  be retried later with the same reference.
- Business refusals are persisted as REJECTED transactions (HTTP 422 with the transaction as body),
  not thrown, so they commit and can be replayed too.

## Consequences
- Correctness is enforced by the database, not only by application checks, and survives races.
- Keys are retained forever (no expiry job yet): a roadmap item.
