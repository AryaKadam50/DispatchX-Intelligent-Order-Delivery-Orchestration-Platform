-- DispatchX Phase 4 Hardening: Query Performance Indexes
-- Compatible with PostgreSQL 17 and H2 PostgreSQL mode

CREATE INDEX idx_orders_created_at ON orders (created_at DESC);
CREATE INDEX idx_payments_created_at ON payments (created_at DESC);
CREATE INDEX idx_eta_actual_duration ON eta_predictions (actual_duration_minutes);
