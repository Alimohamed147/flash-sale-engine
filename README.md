# ⚡ Flash Sale & Reservation Engine

> **A high-throughput, concurrency-safe reservation engine** built with Spring Boot 3, designed to handle extreme flash-sale traffic without overselling inventory, crashing servers, or double-charging customers.

---

## 📋 Table of Contents
- [Business Problem](#-business-problem)
- [Architecture Overview](#-architecture-overview)
- [Core Features](#-core-features)
- [Technology Stack](#-technology-stack)
- [Project Structure](#-project-structure)
- [Getting Started](#-getting-started)
- [API Reference](#-api-reference)
- [Concurrency Design Deep-Dive](#-concurrency-design-deep-dive)
- [Running Tests](#-running-tests)
- [KPIs & Success Metrics](#-kpis--success-metrics)

---

## 🏢 Business Problem

During a high-profile flash sale (e.g., 1,000 gaming consoles at 70% off), traffic spikes **100x to 1000x within a single second**. Standard e-commerce architectures fail in three disastrous ways:

| Problem | Impact |
|---|---|
| **Overselling** — two customers buy the last unit simultaneously | Financial loss, refund costs, brand damage |
| **Thread Exhaustion** — millions of requests block DB connections | HTTP 500s, full platform crash |
| **Double Charging** — user clicks "Buy Now" 3 times on a slow API | Duplicate orders, refund nightmares |

This engine solves all three.

---

## 🏛 Architecture Overview

```
                        ┌──────────────────────────────────────────┐
   HTTP Request ──────► │        ReservationController              │
                        └────────────────┬─────────────────────────┘
                                         │
                        ┌────────────────▼─────────────────────────┐
                        │       ReservationServiceImpl              │
                        │                                           │
                        │  1. Idempotency check (no duplicate work) │
                        │  2. Cache pre-screen (lock-free, <1ms)    │
                        │  3. Validate sale is ACTIVE + open        │
                        │  4. Atomic SQL decrement (zero oversell)  │
                        │  5. Persist Order (PENDING)               │
                        │  6. Async hand-off → Worker Pool          │
                        └───┬────────────────────────┬─────────────┘
                            │                        │
              ┌─────────────▼────────┐    ┌──────────▼─────────────┐
              │  StockCacheService   │    │ OrderFulfillmentWorker  │
              │  (Caffeine L1 cache) │    │ (Thread Pool, @Async)   │
              └──────────────────────┘    │  - Payment processing   │
                                          │  - Shipping dispatch     │
              ┌───────────────────────┐   └─────────────────────────┘
              │   PostgreSQL          │
              │  - flash_sales        │   202 Accepted returned to
              │  - orders             │   customer BEFORE worker runs
              │  - idempotency_records│
              └───────────────────────┘
```

---

## 🔑 Core Features

### 1. High-Speed Stock Verification (In-Memory Cache)
- **Caffeine** L1 cache holds available stock per sale in memory
- Sold-out requests rejected in **< 1ms** without touching PostgreSQL
- Cache is pre-warmed on sale creation and evicted on sale expiry

### 2. Zero Overselling — Two Locking Strategies
The engine implements and benchmarks **both** locking approaches:

| Strategy | Mechanism | Trade-off |
|---|---|---|
| **Optimistic Lock** | `@Version` column; retried on `OptimisticLockException` | High read throughput, expensive under contention |
| **Pessimistic Lock** | `SELECT … FOR UPDATE`; competing threads wait | Serialises writes, predictable under heavy load |
| **Atomic SQL** ⭐ | Single `UPDATE … WHERE available >= qty` | Best throughput; no retry needed |

The **atomic SQL path** (`FlashSaleRepository.atomicDecrementStock`) is the default: a single UPDATE with an inline stock check guarantees atomicity at the database level without application-layer locking.

### 3. Asynchronous Order Processing
- API validates + reserves stock, commits to DB, and returns **202 Accepted immediately**
- Background worker pool (`ThreadPoolTaskExecutor`: 20 core / 100 max / 5000 queue) handles:
  - Payment gateway calls
  - Shipping label generation
  - Email notification dispatch

### 4. Idempotency Protection
Every purchase request requires a client-generated **UUID v4 idempotency key**:

```
Client generates UUID → sends request → network timeout → retries with SAME UUID
                                                               ↓
                                              Engine detects duplicate key
                                              Returns original response (isDuplicate=true)
                                              No second charge, no second order
```

The idempotency pipeline:
1. **PROCESSING** record written before reservation starts (in-flight detection)
2. **COMPLETED** record with response JSON saved after success (replay on retry)
3. **FAILED** record allows safe retry if the original attempt errored

---

## 🛠 Technology Stack

| Layer | Technology | Reason |
|---|---|---|
| Framework | Spring Boot 3.3 (Java 21) | LTS, virtual thread ready |
| Persistence | Spring Data JPA + Hibernate | ORM with JPQL for atomic updates |
| Database | PostgreSQL 16 | MVCC, row-level locking, `gen_random_uuid()` |
| Cache | Caffeine (Window TinyLFU) | Near-optimal hit rate, O(1) reads |
| Migration | Flyway | Versioned, reproducible schema |
| Security | Spring Security (HTTP Basic / BCrypt) | Pluggable; replace with JWT in prod |
| Async | Spring `@Async` + `ThreadPoolTaskExecutor` | Non-blocking order processing |
| Testing | JUnit 5 + Mockito + MockMvc | Unit, web, and concurrency layers |
| Build | Maven 3 | Dependency management + test orchestration |

---

## 📁 Project Structure

```
src/
├── main/java/com/flashsale/engine/
│   ├── FlashSaleApplication.java       ← Entry point (@EnableCaching, @EnableAsync)
│   ├── domain/
│   │   ├── model/
│   │   │   ├── FlashSale.java          ← JPA entity with @Version optimistic lock
│   │   │   ├── Order.java              ← Order with idempotency key UNIQUE constraint
│   │   │   └── IdempotencyRecord.java  ← Request deduplication store
│   │   └── enums/
│   │       ├── OrderStatus.java        ← PENDING → CONFIRMED → FULFILLED / CANCELLED
│   │       └── SaleStatus.java         ← SCHEDULED → ACTIVE → SOLD_OUT / ENDED
│   ├── repository/
│   │   ├── FlashSaleRepository.java    ← Optimistic/Pessimistic lock queries + atomic UPDATE
│   │   ├── OrderRepository.java        ← Pagination, audit counts, bulk cancel
│   │   └── IdempotencyRecordRepository.java
│   ├── cache/
│   │   └── StockCacheService.java      ← Caffeine-backed stock counter with @Cacheable
│   ├── service/
│   │   ├── ReservationService.java     ← Interface (contract)
│   │   ├── FlashSaleService.java
│   │   ├── AuditService.java
│   │   └── impl/
│   │       ├── ReservationServiceImpl.java  ← Core pipeline (see Concurrency Deep-Dive)
│   │       ├── FlashSaleServiceImpl.java
│   │       └── AuditServiceImpl.java
│   ├── worker/
│   │   ├── OrderFulfillmentWorker.java  ← @Async payment + shipping processing
│   │   └── SaleLifecycleScheduler.java  ← Activates/expires sales on schedule
│   ├── controller/
│   │   ├── ReservationController.java   ← POST /purchase, GET /orders
│   │   └── FlashSaleController.java     ← CRUD + audit endpoints
│   ├── dto/
│   │   ├── request/  CreateFlashSaleRequest, PurchaseRequest
│   │   └── response/ FlashSaleResponse, PurchaseResponse, SaleAuditReport, ApiError
│   ├── exception/
│   │   ├── OutOfStockException.java
│   │   ├── SaleNotActiveException.java
│   │   ├── IdempotencyConflictException.java
│   │   └── GlobalExceptionHandler.java  ← Uniform error envelope (@RestControllerAdvice)
│   └── config/
│       ├── CacheConfig.java             ← Caffeine bean + TTL settings
│       ├── AsyncConfig.java             ← Thread pool sizing (20 core / 100 max / 5000 queue)
│       ├── SecurityConfig.java          ← Roles: ADMIN, CUSTOMER
│       └── JacksonConfig.java           ← ISO-8601 Instant serialisation
├── main/resources/
│   ├── application.yml                  ← Hikari pool, Flyway, logging
│   └── db/migration/
│       ├── V1__init_schema.sql          ← Tables + constraints + indexes
│       └── V2__seed_demo_data.sql       ← Demo flash sales for local dev
└── test/java/com/flashsale/engine/
    ├── service/
    │   ├── ReservationServiceTest.java  ← Mockito unit tests (happy + edge paths)
    │   ├── FlashSaleServiceTest.java    ← Validation logic tests
    │   └── AuditServiceTest.java
    ├── controller/
    │   └── ReservationControllerTest.java  ← MockMvc web layer tests
    └── concurrency/
        └── InventoryConcurrencyTest.java   ← 200 threads, 50 units, zero oversell
```

---

## 🚀 Getting Started

### Prerequisites
- Java 21+
- Maven 3.9+
- PostgreSQL 14+ (or Docker)

### 1. Start PostgreSQL

```bash
docker run -d \
  --name flashsale-db \
  -e POSTGRES_DB=flashsale \
  -e POSTGRES_USER=flashsale_user \
  -e POSTGRES_PASSWORD=flashsale_pass \
  -p 5432:5432 \
  postgres:16-alpine
```

### 2. Run the Application

```bash
./mvnw spring-boot:run
```

Flyway automatically runs `V1__init_schema.sql` and `V2__seed_demo_data.sql` on startup.

### 3. Create a Flash Sale (Admin)

```bash
curl -X POST http://localhost:8080/api/v1/admin/sales \
  -u admin:admin-secret \
  -H "Content-Type: application/json" \
  -d '{
    "name": "PS5 Console Drop",
    "productCode": "PS5-2024",
    "originalPrice": 499.99,
    "salePrice": 149.99,
    "totalStock": 1000,
    "startsAt": "2025-01-01T12:00:00Z",
    "endsAt":   "2025-01-01T13:00:00Z"
  }'
```

### 4. Purchase (with Idempotency Key)

```bash
# Generate a UUID locally (this is YOUR idempotency key — store it before sending)
IDEM_KEY=$(python3 -c "import uuid; print(uuid.uuid4())")

curl -X POST http://localhost:8080/api/v1/sales/1/purchase \
  -u customer1:pass123 \
  -H "Content-Type: application/json" \
  -d "{
    \"idempotencyKey\": \"$IDEM_KEY\",
    \"customerId\": \"customer-42\",
    \"quantity\": 1
  }"
```

**Response (202 Accepted):**
```json
{
  "orderId": "a3f8c...",
  "status": "PENDING",
  "isDuplicate": false,
  "totalAmount": 149.99,
  "reservedAt": "2025-01-01T12:00:01Z"
}
```

**Retry with same key (idempotent replay — 200 OK):**
```json
{
  "orderId": "a3f8c...",
  "status": "CONFIRMED",
  "isDuplicate": true,
  "totalAmount": 149.99
}
```

---

## 📡 API Reference

### Public Endpoints

| Method | Path | Auth | Description |
|---|---|---|---|
| `GET` | `/api/v1/sales/active` | None | List all active sales |
| `GET` | `/api/v1/sales/{saleId}` | None | Get sale details + live stock |
| `GET` | `/api/v1/sales/code/{code}` | None | Lookup by product code |
| `POST` | `/api/v1/sales/{saleId}/purchase` | CUSTOMER | Reserve stock (**idempotent**) |
| `GET` | `/api/v1/orders/{orderId}` | CUSTOMER | Poll order status |
| `GET` | `/api/v1/orders?customerId=X` | CUSTOMER | Customer order history |

### Admin Endpoints

| Method | Path | Description |
|---|---|---|
| `POST` | `/api/v1/admin/sales` | Create a flash sale |
| `PATCH` | `/api/v1/admin/sales/{id}/status` | Transition sale status |
| `GET` | `/api/v1/admin/sales/{id}/audit` | Inventory accuracy report |

---

## 🔬 Concurrency Design Deep-Dive

### The 7-Stage Reservation Pipeline

```
Request arrives
     │
     ├─ 1. Idempotency check ──► COMPLETED record? Return cached response (replay)
     │                      ──► PROCESSING record? Return 409 + Retry-After
     │                      ──► No record: write PROCESSING record
     │
     ├─ 2. Cache pre-screen ──► AtomicInteger says 0? Return 409 immediately (<1ms)
     │
     ├─ 3. Sale validation ──── isOpen()? (ACTIVE + within time window)
     │
     ├─ 4. Atomic SQL: UPDATE flash_sales
     │      SET reserved_stock = reserved_stock + :qty
     │    WHERE id = :id AND (total_stock - reserved_stock) >= :qty
     │                   ──► 0 rows updated? Cache stale → evict + 409
     │
     ├─ 5. Persist Order (status=PENDING)
     │
     ├─ 6. Mark idempotency record COMPLETED + store response JSON
     │
     └─ 7. @Async hand-off → OrderFulfillmentWorker → return 202 Accepted
```

### Why Atomic SQL Beats Application-Level Locking

The critical UPDATE includes a WHERE guard:
```sql
UPDATE flash_sales
   SET reserved_stock = reserved_stock + :qty
 WHERE id = :id
   AND (total_stock - reserved_stock) >= :qty
```

If 500 concurrent threads execute this simultaneously, PostgreSQL's row-level MVCC ensures that at most `totalStock` rows are updated across all transactions. Zero race conditions, zero overselling — without any `synchronized` blocks or Java-level locks.

---

## 🧪 Running Tests

```bash
# All unit and concurrency tests (H2 in-memory, no Docker needed)
./mvnw test

# Skip concurrency tests for fast feedback
./mvnw test -Dgroups="!concurrency"
```

### Test Coverage

| Test Class | Type | What It Verifies |
|---|---|---|
| `ReservationServiceTest` | Unit | Pipeline stages, out-of-stock, inactive sale |
| `FlashSaleServiceTest` | Unit | Business validation (dates, pricing) |
| `AuditServiceTest` | Unit | Inventory balance calculation |
| `ReservationControllerTest` | Web (MockMvc) | HTTP status codes, auth, error envelopes |
| `InventoryConcurrencyTest` | Stress | 200 threads vs 50 units → 0 overselling |

---

## 📊 KPIs & Success Metrics

| KPI | Target | Measured By |
|---|---|---|
| **Inventory Accuracy** | 100% (zero overselling) | `InventoryConcurrencyTest` + `/admin/sales/{id}/audit` |
| **API Response Latency** | < 50ms p95 (reservation path) | Actuator `/actuator/metrics` |
| **Duplicate Orders** | 0% on retried requests | Idempotency concurrency test |
| **Worker Throughput** | 1000+ orders/sec queued | ThreadPoolTaskExecutor queue depth |
| **Cache Hit Rate** | > 95% during active sale | Actuator `/actuator/caches` (Caffeine stats) |

---

## 🗺 Future Roadmap

- [ ] Replace HTTP Basic with JWT / OAuth2
- [ ] Add Redis distributed cache for multi-node deployments
- [ ] Implement WebSocket push notifications for real-time stock updates
- [ ] Add Prometheus + Grafana dashboard for live KPI monitoring
- [ ] Kafka event streaming for order events (payment, fulfilment)
- [ ] Rate limiting per customer (Bucket4j / Redis)

---

## 📄 License

MIT — built as a demonstration project for the MLH Fellowship application.
