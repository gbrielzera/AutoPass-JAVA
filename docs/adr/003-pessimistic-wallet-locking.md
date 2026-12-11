# ADR 003 — Pessimistic locking on the wallet

**Status:** accepted

## Context
Two charges against the same wallet can arrive together (balance 20, two charges of 15). Only one
may be approved.

## Options
- **Optimistic locking (`@Version`)**: no waiting, but a hot wallet produces many retries.
- **Pessimistic lock (`SELECT ... FOR UPDATE`)**: serialises charges per wallet; the second one
  simply waits a few milliseconds and then sees the new balance.

## Decision
Pessimistic write lock on the wallet row. Contention is per wallet (one driver), so waiting is cheap
and there is no retry logic. The wallet is read *under* the lock, never before, so the balance is
never stale.

Lock order matters: the wallet is locked **before** inserting the transaction row. Inserting first
makes the foreign key take a shared lock on the wallet, and two concurrent charges then deadlock
trying to upgrade to exclusive. This was found by the concurrency tests.

The ledger (`wallet_transactions`) is append-only, enforced by database triggers, with
`balance_before` / `balance_after` on every line and CHECK constraints against negative balances.

## Consequences
- Proven by tests: 2 parallel charges of 15 on 20 → one approved, one rejected, balance 5; 10 parallel
  charges of 10 on 30 → exactly 3 approved.
- The triggers require `log_bin_trust_function_creators=1` on MySQL (set in docker-compose and the
  Testcontainers config). A managed database such as RDS needs the same parameter in its parameter group.
