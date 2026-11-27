-- ═══════════════════════════════════════════════════════════════════════════
-- V1__init_schema.sql
-- Initial schema for the Flash Sale & Reservation Engine.
-- ═══════════════════════════════════════════════════════════════════════════

-- ── Flash Sales ──────────────────────────────────────────────────────────────
CREATE TABLE flash_sales (
    id             BIGSERIAL PRIMARY KEY,
    name           VARCHAR(200)   NOT NULL,
    product_code   VARCHAR(50)    NOT NULL UNIQUE,
    original_price NUMERIC(12, 2) NOT NULL,
    sale_price     NUMERIC(12, 2) NOT NULL,
    total_stock    INT            NOT NULL CHECK (total_stock > 0),
    reserved_stock INT            NOT NULL DEFAULT 0 CHECK (reserved_stock >= 0),
    status         VARCHAR(20)    NOT NULL DEFAULT 'SCHEDULED',
    starts_at      TIMESTAMPTZ    NOT NULL,
    ends_at        TIMESTAMPTZ    NOT NULL,
    version        BIGINT         NOT NULL DEFAULT 0,
    created_at     TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    updated_at     TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_stock_integrity CHECK (reserved_stock <= total_stock),
    CONSTRAINT chk_dates CHECK (ends_at > starts_at)
);

CREATE INDEX idx_flash_sales_status    ON flash_sales (status);
CREATE INDEX idx_flash_sales_starts_at ON flash_sales (starts_at);

-- ── Orders ────────────────────────────────────────────────────────────────────
CREATE TABLE orders (
    id                UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    idempotency_key   VARCHAR(36)    NOT NULL UNIQUE,
    customer_id       VARCHAR(36)    NOT NULL,
    flash_sale_id     BIGINT         NOT NULL REFERENCES flash_sales(id),
    quantity          INT            NOT NULL CHECK (quantity > 0),
    unit_price        NUMERIC(12, 2) NOT NULL,
    status            VARCHAR(20)    NOT NULL DEFAULT 'PENDING',
    payment_reference VARCHAR(100),
    created_at        TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ    NOT NULL DEFAULT NOW()
);

CREATE UNIQUE INDEX idx_orders_idempotency_key ON orders (idempotency_key);
CREATE        INDEX idx_orders_customer_id     ON orders (customer_id);
CREATE        INDEX idx_orders_flash_sale_id   ON orders (flash_sale_id);

-- ── Idempotency Records ───────────────────────────────────────────────────────
CREATE TABLE idempotency_records (
    id              BIGSERIAL    PRIMARY KEY,
    idempotency_key VARCHAR(36)  NOT NULL UNIQUE,
    response_body   TEXT,
    http_status     INT,
    state           VARCHAR(20)  NOT NULL DEFAULT 'PROCESSING',
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE UNIQUE INDEX idx_idempotency_key ON idempotency_records (idempotency_key);
