# ADR 006 — gRPC charge endpoint

**Status:** accepted

## Context
Partner integrations with high call volume often prefer a typed, binary contract. The charge use
case must behave identically whichever protocol is used.

## Decision
- `charge.proto` defines `ChargeService.CreateCharge`; the Java stubs are generated at build time.
- `ChargeGrpcService` is a thin adapter over the same `ChargeService` the REST controller calls: it only
  translates the wire format, validates with the same Bean Validation rules, and maps errors to gRPC
  status codes. No business rule lives in it.
- Authentication reuses the REST `JwtDecoder`: the same partner access token (metadata `authorization`)
  is accepted, and revocation (rotated credentials, inactive partner) applies to both protocols.
- Idempotency key travels as call metadata (`idempotency-key`), as the header does over HTTP.
- Amounts are strings (`"15.00"`), never floating point.
- A business refusal is a normal response with `status = REJECTED` (mirrors the HTTP 422 body);
  protocol/contract problems use gRPC status codes.
- The server is a plain grpc-java `Server` managed as a Spring `SmartLifecycle` on its own port
  (default 9090) instead of a Spring gRPC starter: fewer moving parts and no coupling to a starter's
  Spring Boot version.

## Consequences
- REST and gRPC share idempotency and duplicate-reference rules (covered by a cross-protocol test).
- Plaintext only: TLS is expected to be terminated by the platform (load balancer / service mesh).
- No reflection or health service yet; clients need the `.proto` file.
