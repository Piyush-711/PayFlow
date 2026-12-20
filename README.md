# PayFlow — Payment Processing Platform

**Java 21 • Spring Boot • PostgreSQL • Redis • Kafka • Docker • JWT • React • JUnit 5 • Mockito**

PayFlow is a production-grade payment processing platform featuring a strict payment state machine, Redis-backed idempotency, Kafka event decoupling with retries and a Dead-Letter Queue (DLQ), an immutable double-entry ledger with off-path reconciliation, Redis-cached balance reads, JWT + RBAC security, and a Stripe-inspired React dashboard.

---

## Key Architecture & Capabilities

1. **Strict Payment Lifecycle (`CREATED → AUTHORIZED → CAPTURED → REFUNDED`)**
   - Enforced at the domain aggregate level (`Payment.transitionTo`) with optimistic locking (`@Version`) and persisted audit trail (`payment_state_transitions`).
   - Invalid state transitions (e.g., capturing before authorizing, refunding twice, skipping states) are rejected with `409 Conflict` (`INVALID_STATE_TRANSITION`).

2. **Redis-Backed Idempotency (`IdempotencyService`)**
   - Uses atomic Redis `SET NX` locks (`IN_PROGRESS`) and stores `COMPLETED` responses with SHA-256 request payload hashing.
   - Concurrent duplicate requests receive `409 Conflict`; payload mismatches with a reused key return `422 Unprocessable Entity`; completed retries return the cached response (`X-Idempotency-Replayed: true`) without re-executing business logic.
   - Backed by a PostgreSQL partial unique index `(merchant_id, idempotency_key)` as a database safety net.

3. **Kafka Event Pipeline with Retries & Dead-Letter Queue**
   - Lifecycle transitions publish events to `payflow.payment.events`.
   - `DefaultErrorHandler` retries transient consumer failures (`payflow.kafka.retry.max-attempts`) and routes exhausted events via `DeadLetterPublishingRecoverer` to `payflow.payment.events.dlq` without blocking or losing payments.
   - Includes a live **Simulate Consumer Failure** toggle and one-click **DLQ Replay** endpoint/UI.

4. **Double-Entry Ledger & Off-Path Reconciliation**
   - Every `CAPTURE` and `REFUND` posts balanced `DEBIT` and `CREDIT` entries (`sum(debits) == sum(credits)`) across `CUSTOMER_CLEARING` and `MERCHANT_AVAILABLE` accounts.
   - **Redis Balance Cache**: `GET /api/v1/ledger/balance` serves cached merchant balances (`X-Balance-Cache: HIT|MISS`) and automatically evicts on ledger updates.
   - **Off-Path Reconciliation**: Scheduled (`@Scheduled`) and on-demand engine verifies every captured/refunded payment against ledger journals and aggregate liability balances.

5. **JWT & RBAC Security**
   - Stateless HMAC-SHA256 JWT authentication with BCrypt passwords and method-level `@PreAuthorize` guards across `ADMIN`, `MERCHANT`, and `OPERATOR` roles.

---

## Quick Start with Docker

```bash
docker compose up --build
```

- **Stripe-like React Dashboard**: `http://localhost:3000`
- **Spring Boot API**: `http://localhost:8080`

### Demo Accounts (Password: `Payflow@2026`)
| Role | Email | Scope |
|---|---|---|
| `ADMIN` | `admin@payflow.dev` | Full platform access, DLQ replay & reconciliation |
| `MERCHANT` | `merchant@acme.io` | Scoped to `merch_acme_01` payments & ledger |
| `OPERATOR` | `ops@payflow.dev` | Kafka DLQ operations & reconciliation |

---

## Running Tests & Local Dev

### Backend Unit & Slice Tests (JUnit 5 + Mockito)
```bash
cd backend
mvn test
```

### Frontend Build & Dev Server
```bash
cd frontend
npm install
npm run build
npm run dev
```
