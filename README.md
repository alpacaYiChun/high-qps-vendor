# High-QPS Vendor Flash-Sale Backend

A production-oriented Spring Boot flash-sale service. Redis handles the high-contention admission path, while PostgreSQL remains the durable source of truth for orders.

## What is implemented

- Atomic Redis stock pre-decrement with Lua.
- The stock decrement, one-user/one-product marker, and Redis Stream event are written in the **same Redis transaction boundary**.
- Asynchronous order creation through a Redis Stream consumer group.
- Idempotent order creation using a unique client request ID.
- Five-minute payment deadline.
- Conditional database transitions prevent payment and cancellation from both winning.
- Transactional outbox guarantees eventual Redis inventory return after cancellation.
- Three-layer token-bucket rate limiting: IP, user, and user/product.
- Redis server time is used by the distributed rate limiter, avoiding application-node clock skew.
- Idle pending messages are reclaimed from dead consumers with `XPENDING` + `XCLAIM`.
- Flyway migrations, Actuator probes, Prometheus metrics, Docker Compose, CI, and unit tests.

## Architecture

```mermaid
flowchart TD
    C[Client] --> E[Edge IP limit]
    E --> A[Spring Boot API]
    A --> B[Redis user limits]
    B --> L[Lua reserve]
    L --> R[(Redis stock)]
    L --> S[Redis Stream]
    S --> W[Order consumer]
    W --> D[(PostgreSQL orders)]
    D --> X[Expiry scanner]
    X --> O[(Return outbox)]
    O --> P[Outbox publisher]
    P --> R
```

The important boundary is the reservation Lua script:

1. Check the buyer marker.
2. Check available inventory.
3. Decrement inventory.
4. Set the buyer marker.
5. Append `ORDER_RESERVED` to the Redis Stream.

All five operations execute atomically. There is no gap in which stock is deducted but the order event is lost.

## Run locally

Requirements: Docker with Compose.

```bash
docker compose up --build
```

Wait for the app to become healthy:

```bash
curl http://localhost:8080/actuator/health/readiness
```

The Flyway migration creates seed product `1001` with stock `100`.

### Reserve one item

Use a stable `Idempotency-Key` when retrying the same logical request.

```bash
curl -i -X POST http://localhost:8080/api/v1/products/1001/purchase \
  -H 'X-User-Id: user-42' \
  -H 'Idempotency-Key: purchase-42-0001'
```

The endpoint returns `202 Accepted`. It does not wait for the database order insert.

### Poll asynchronous order creation

```bash
curl http://localhost:8080/api/v1/orders/by-request/purchase-42-0001 \
  -H 'X-User-Id: user-42'
```

The response is either `PROCESSING` or contains the durable order ID and `PENDING` status.

### Pay

```bash
curl -X POST http://localhost:8080/api/v1/orders/ORDER_UUID/pay \
  -H 'X-User-Id: user-42'
```

For a real payment provider, this endpoint should be replaced by a signed, idempotent payment webhook. Never trust a browser to assert that payment succeeded.

If payment does not win before the deadline, the scanner changes `PENDING -> CANCELLED` and creates an inventory-return outbox record in the same PostgreSQL transaction. The publisher then runs an idempotent Lua script that increments inventory only when the buyer marker still belongs to the cancelled request.

## API behavior

| Endpoint | Result |
|---|---|
| `POST /api/v1/products/{id}/purchase` | `202`, `409 sold-out/duplicate`, or `429` |
| `GET /api/v1/orders/by-request/{requestId}` | `202 PROCESSING` or `200` |
| `GET /api/v1/orders/{orderId}` | Current durable order state |
| `POST /api/v1/orders/{orderId}/pay` | Paid order or `409` after expiry |

`X-User-Id` is a gateway identity adapter. Populate it only from a verified JWT/session principal at a trusted gateway; do not trust this header from the public internet.

## Rate limiting

Rate limiting is deliberately layered:

| Layer | Default | Failure policy | Purpose |
|---|---:|---|---|
| Edge/IP | 10 requests/s, burst 30 | Fail open in app | Absorb bots and accidental floods |
| User | 5 requests/s, burst 10 | Fail closed | Bound an authenticated account |
| User + product | 0.5 requests/s, burst 2 | Fail closed | Stop purchase-button hammering |

The application buckets are stored in Redis and updated atomically by Lua, so limits work across multiple application replicas. Identities are SHA-256 hashed before becoming Redis keys. `deploy/nginx.conf` shows the matching edge limit.

`TRUST_FORWARD_HEADERS` defaults to `false`, which prevents clients from spoofing `X-Forwarded-For`. Set it to `true` only when direct access to the service is blocked and a trusted proxy overwrites the header.

## Consistency and failure behavior

- **API dies after reserve:** the event already exists in Redis Stream; a consumer creates the order.
- **Database is unavailable:** the Stream message remains pending and is retried/reclaimed.
- **Consumer dies after DB commit but before ACK:** unique `request_id` makes redelivery idempotent.
- **Payment races cancellation:** both use `WHERE status = 'PENDING'`; only one update succeeds.
- **Redis is unavailable:** purchase admission fails closed, preventing untracked sales.
- **Redis data is lost:** on restart, missing stock keys are reconstructed from product total stock minus durable `PENDING` and `PAID` quantity.
- **App dies after DB cancellation:** the durable outbox keeps retrying the Redis return.

Redis is configured with AOF in Compose. Production should use Redis replication/managed failover and PostgreSQL backups. The stream, stock, and buyer keys share the campaign hash tag (`{vendor-flash-sale-2026}`), allowing the reservation Lua script to run on Redis Cluster. Very large campaigns should be partitioned into multiple campaign/shard hash tags to avoid a single hot Redis slot.

## Configuration

| Environment variable | Default |
|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/vendor_flash_sale` |
| `DB_USER` / `DB_PASSWORD` | `vendor_app` / `local_vendor_password` |
| `REDIS_HOST` / `REDIS_PORT` | `localhost` / `6379` |
| `CAMPAIGN_ID` | `vendor-flash-sale-2026` |
| `TRUST_FORWARD_HEADERS` | `false` |

Additional limits and worker intervals are under `flash-sale` in `application.yml`.

## Build and test

```bash
mvn clean verify
```

The project targets Java 21 and Spring Boot 4.1.0.

## Production extensions

Before a real public sale, add verified authentication, signed payment callbacks, product/campaign administration, fraud scoring, WAF/CDN controls, alerts for Stream pending depth and outbox age, load tests, database partitioning/retention, and a reconciliation job comparing Redis inventory with durable orders. Multi-region active/active inventory requires a deliberate ownership or escrow design; do not stretch a single Redis counter across regions and assume it remains correct.
