-- ═══════════════════════════════════════════════════════════════════════════
-- V2__seed_demo_data.sql
-- Demo flash sales for local development and integration tests.
-- ═══════════════════════════════════════════════════════════════════════════

INSERT INTO flash_sales (name, product_code, original_price, sale_price, total_stock, status, starts_at, ends_at)
VALUES
  ('PS5 Console Drop',         'PS5-CONSOLE-2024',  499.99, 149.99, 1000, 'SCHEDULED',
   NOW() + INTERVAL '1 hour',  NOW() + INTERVAL '2 hours'),

  ('Limited AirPods Pro Sale', 'AIRPODS-PRO-V2',    249.99,  79.99,  500, 'SCHEDULED',
   NOW() + INTERVAL '2 hours', NOW() + INTERVAL '3 hours'),

  ('RTX 4090 Graphics Card',   'GPU-RTX4090-BLACK', 1599.99, 499.99,  200, 'SCHEDULED',
   NOW() + INTERVAL '30 minutes', NOW() + INTERVAL '90 minutes');
