# High-QPS Vendor Flash-Sale Backend

Spring Boot backend for high-contention flash sales. The request path sheds excess traffic before inventory, Redis performs the atomic reservation, Kafka durably buffers accepted reservations, and PostgreSQL stores the order and cancellation ledger.

This repository deliberately treats delivery as **at least once**. Correctness comes from stable idempotency keys, a Redis reservation ledger, a Kafka broker acknowledgement, and a PostgreSQL Inbox—not from claiming that distributed processing is exactly once.

## Request path

```mermaid
flowchart TD
    C[Client] --> W[CDN / WAF]
    W --> N[Nginx IP + product limits]
    N --> L[Local bounded token buckets]
    L --> D[Distributed IP/user limits]
    D --> R[Redis partition-local Lua reservation]
    R --> K[Kafka reservation topic]
    K --> I[PostgreSQL Inbox]
    I --> O[Pending order]
    O --> E[SKIP LOCKED expiry workers]
    E --> X[Inventory-return Outbox]
    X --> R
```

Only a broker-acknowledged reservation receives `202 Accepted`. If the broker acknowledgement is uncertain, the API returns `503` and the client must retry with the same `Idempotency-Key` or poll by request ID.

## Implemented production controls

### Multi-level admission

- Nginx limits both source IP and normalized product URI.
- A bounded Caffeine token-bucket cache drops per-instance bursts without contacting Redis.
- Redis token buckets enforce distributed IP, user, and user/product limits using Redis server time.
- A short sold-out negative cache avoids repeating the full reservation script. Idempotent retries check their reservation marker before being rejected.
- Redis unavailability fails the inventory path closed. Perimeter IP limiting may fail open because deeper business limits still fail closed.

The local product limit protects each application instance; it is not a global entitlement counter. A real sale must also enforce campaign admission at the CDN, WAF, API gateway, or waiting-room layer.

### Partitioned Redis inventory

Products are assigned to logical Redis partitions. Keys touched by one Lua script share a partition-specific cluster hash tag:

```text
flash-sale:{campaign:p17}:stock:1001
flash-sale:{campaign:p17}:buyer:1001:<hashed-user>
flash-sale:{campaign:p17}:reservation:<request-id>
flash-sale:{campaign:p17}:unpublished-reservations
flash-sale:{campaign:p17}:unmaterialized-reservations
```

This avoids the former design where every product and one global Stream were forced into one Redis slot. One extremely hot SKU still has one serialization point; upstream admission must cap requests reaching that key. Splitting a single SKU across escrow buckets is a separate business design because one-user/one-product enforcement and stock redistribution become distributed-consistency problems.

### Redis to Kafka recovery

The reservation Lua script atomically:

1. validates Redis key types;
2. checks the one-user/one-product marker;
3. checks and decrements inventory;
4. writes the buyer and reservation records;
5. indexes the reservation as `unpublished` and `unmaterialized`.

The API publishes the event with Kafka producer idempotence and `acks=all`. Two repair paths close acknowledgement gaps:

- `ReservationPublicationRecovery` leases and republishes reservations that were never confirmed in Kafka.
- `ReservationMaterializationReconciler` checks reservations that still have no durable database order and replays them.

A Kafka acknowledgement followed by a crash can produce a duplicate. That is intentional and safe: Kafka events are keyed by request ID for distribution, while the database Inbox removes duplicates.

### Kafka consumption

- Reservation and dead-letter topics are explicitly created with matching partition counts.
- Consumers run concurrently and commit offsets only after the listener returns successfully.
- The database transaction inserts the Inbox record and order together.
- `ON CONFLICT` makes the consumer idempotent under redelivery and consumer rebalancing.
- Poison records use exponential retry and then move to the dead-letter topic.

Production should use at least three brokers, replication factor three, `min.insync.replicas=2`, rack awareness, disk alerts, consumer-lag alerts, and tested DLT replay procedures. The one-broker Compose configuration is strictly for local execution.

### Five-minute cancellation

Expired orders are claimed in database batches with `FOR UPDATE SKIP LOCKED`, allowing multiple application replicas to cancel different rows concurrently. Each successful `PENDING -> CANCELLED` transition inserts an inventory-return Outbox row in the same transaction.

Outbox workers also use `SKIP LOCKED`. Redis inventory is restored only when the buyer marker still belongs to that request, making retries safe. Payment and cancellation both use conditional state transitions, so only one can win.

## Idempotency contract

`Idempotency-Key` is required and must remain stable for every retry of one logical purchase. The system enforces idempotency at four boundaries:

| Boundary | Mechanism |
|---|---|
| HTTP retry | Redis buyer/reservation marker |
| Kafka producer ambiguity | Stable request ID and safe republish |
| Kafka consumer redelivery | PostgreSQL `reservation_event_inbox` |
| Inventory-return retry | Redis compare-and-restore Lua script |

Do not generate a new key after a timeout. A `503` can mean the Redis reservation succeeded while Kafka acknowledgement was not observed.

## Local execution

Requirements: Docker with Compose.

```bash
export DB_PASSWORD="$(openssl rand -hex 24)"
docker compose up --build
```

Compose starts PostgreSQL, Redis with AOF, a single Kafka broker, and the application. It enables controlled inventory bootstrap for seed product `1001`. Production defaults to bootstrap disabled because reconstructing live Redis stock from an incomplete database snapshot can oversell.

Check readiness:

```bash
curl http://localhost:8080/actuator/health/readiness
```

Reserve one item:

```bash
curl -i -X POST http://localhost:8080/api/v1/products/1001/purchase \
  -H 'X-User-Id: user-42' \
  -H 'Idempotency-Key: purchase-42-0001'
```

Poll order materialization:

```bash
curl http://localhost:8080/api/v1/orders/by-request/purchase-42-0001 \
  -H 'X-User-Id: user-42'
```

The identity header is an adapter for a trusted gateway. Public deployments must derive it from a verified session or JWT and must prevent direct access to the application service.

## Load test

The k6 workload uses constant arrival rate and treats accepted, sold-out, throttled, and retryable-uncertain responses as bounded outcomes:

```bash
k6 run \
  -e BASE_URL=http://localhost:8080 \
  -e PRODUCT_ID=1001 \
  -e REQUEST_RATE=5000 \
  -e DURATION=30s \
  load/k6-flash-sale.js
```

Do not publish a capacity number from a laptop run. Run staged tests against the intended instance sizes and failure modes, recording at least:

- admission rate at every layer;
- Redis shard CPU, command latency, rejected connections and replication lag;
- Kafka produce latency, ISR changes, partition skew and consumer lag;
- Inbox conflict rate and database lock/connection saturation;
- unpublished and unmaterialized reservation age;
- expiry backlog and inventory-return Outbox age;
- end-to-end accepted-to-order latency.

## Important configuration

| Variable | Local default | Production direction |
|---|---:|---|
| `REDIS_PARTITION_COUNT` | `64` | Size from catalog distribution and shard count |
| `KAFKA_TOPIC_PARTITIONS` | `48` | Size from accepted order throughput and consumer fleet |
| `KAFKA_REPLICATION_FACTOR` | `1` | `3` |
| `KAFKA_CONSUMER_CONCURRENCY` | `8` | Tune with partitions and DB capacity |
| `INVENTORY_BOOTSTRAP_ENABLED` | `false` | Keep false while a campaign is live |
| `DB_POOL_SIZE` | `20` | Bound below database connection budget |
| `TRUST_FORWARD_HEADERS` | `false` | Enable only behind a proxy that overwrites the header |

Detailed timings and rate policies are in `src/main/resources/application.yml`.

## Failure semantics

| Failure | Behavior |
|---|---|
| Application dies before Redis reserve | No reservation exists |
| Application dies after Redis reserve, before Kafka ACK | `unpublished` lease republishes |
| Kafka ACK succeeds but Redis marker update fails | Safe duplicate publish; Inbox deduplicates |
| Consumer dies before DB commit | Kafka redelivers |
| Consumer dies after DB commit, before offset commit | Inbox suppresses duplicate order |
| Database remains unavailable | Kafka lag grows; admission should be reduced before storage is exhausted |
| Payment races expiry | Conditional update allows only one terminal transition |
| Outbox worker dies after Redis restore | Retry sees marker removed and cannot restore twice |
| Redis loses acknowledged data | Redis replication/AOF settings determine loss; pause the campaign and reconcile before reopening |

Redis is not presented as a consensus ledger. `WAIT`/`WAITAOF`, replicas, AOF policy, `noeviction`, memory isolation, and a campaign pause/reconciliation runbook must be chosen from the business loss budget.

## Build

```bash
mvn clean verify
```

The project targets Java 21 and Spring Boot 4.1.0. CI runs the Maven verification and container build on every pull request.
