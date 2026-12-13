-- DispatchX Phase 1: Seed Data for Immediate Demonstration
-- Demo Password for all seeded accounts: DispatchX@123

INSERT INTO users (id, email, password_hash, full_name, phone, role, active) VALUES
(1, 'admin@dispatchx.io',   '$2a$10$CDIc4.UzKcdwjQM3FDlssutcPZqV1D0n7wuTtdFTw0lYfFEcvVT4q', 'Aarav Mehta',    '+919820000001', 'ADMIN', TRUE),
(2, 'customer@dispatchx.io','$2a$10$CDIc4.UzKcdwjQM3FDlssutcPZqV1D0n7wuTtdFTw0lYfFEcvVT4q', 'Priya Sharma',   '+919820000002', 'CUSTOMER', TRUE),
(3, 'rohan@dispatchx.io',   '$2a$10$CDIc4.UzKcdwjQM3FDlssutcPZqV1D0n7wuTtdFTw0lYfFEcvVT4q', 'Rohan Verma',    '+919820000003', 'CUSTOMER', TRUE),
(4, 'rider1@dispatchx.io',  '$2a$10$CDIc4.UzKcdwjQM3FDlssutcPZqV1D0n7wuTtdFTw0lYfFEcvVT4q', 'Vikram Nair',    '+919820000004', 'DELIVERY_PARTNER', TRUE),
(5, 'rider2@dispatchx.io',  '$2a$10$CDIc4.UzKcdwjQM3FDlssutcPZqV1D0n7wuTtdFTw0lYfFEcvVT4q', 'Karan Patil',    '+919820000005', 'DELIVERY_PARTNER', TRUE),
(6, 'rider3@dispatchx.io',  '$2a$10$CDIc4.UzKcdwjQM3FDlssutcPZqV1D0n7wuTtdFTw0lYfFEcvVT4q', 'Siddharth Rao',  '+919820000006', 'DELIVERY_PARTNER', TRUE);

INSERT INTO customers (id, user_id, default_address, zone, latitude, longitude) VALUES
(1, 2, '14 Pali Hill Road, Bandra West, Mumbai', 'Bandra', 19.0607, 72.8295),
(2, 3, '220 Senapati Bapat Marg, Lower Parel, Mumbai', 'Lower Parel', 19.0008, 72.8304);

INSERT INTO stores (id, name, zone, address, latitude, longitude, avg_prep_time_minutes, active) VALUES
(1, 'DispatchX Dark Store - Bandra West', 'Bandra', 'Hill Road Hub, Bandra West, Mumbai', 19.0544, 72.8322, 8, TRUE),
(2, 'DispatchX Dark Store - Lower Parel', 'Lower Parel', 'High Street Hub, Lower Parel, Mumbai', 18.9977, 72.8273, 10, TRUE),
(3, 'DispatchX Dark Store - Powai',       'Powai', 'Hiranandani Gardens, Powai, Mumbai', 19.1197, 72.9051, 9, TRUE);

INSERT INTO products (id, store_id, sku, name, description, category, price, active) VALUES
(1, 1, 'DX-BND-001', 'Organic Whole Milk 1L',         'Farm-fresh homogenized A2 milk', 'Dairy & Breakfast', 85.00, TRUE),
(2, 1, 'DX-BND-002', 'Sourdough Artisanal Loaf',      'Slow-fermented 400g bakery loaf', 'Bakery', 145.00, TRUE),
(3, 1, 'DX-BND-003', 'Hass Avocados (Pack of 2)',     'Ready-to-eat imported avocados', 'Fresh Produce', 220.00, TRUE),
(4, 1, 'DX-BND-004', 'Cold Brew Coffee Bottle 250ml', '18-hour steeped arabica cold brew', 'Beverages', 130.00, TRUE),
(5, 2, 'DX-LPR-001', 'Greek Yogurt High Protein 400g','Strained unsweetened yogurt', 'Dairy & Breakfast', 160.00, TRUE),
(6, 2, 'DX-LPR-002', 'Hydroponic Baby Spinach 200g',  'Pesticide-free washed greens', 'Fresh Produce', 95.00, TRUE),
(7, 3, 'DX-POW-001', 'Almond Milk Unsweetened 1L',    'Plant-based barista almond milk', 'Beverages', 240.00, TRUE);

INSERT INTO inventory (id, product_id, available_quantity, reserved_quantity, low_stock_threshold, version) VALUES
(1, 1, 45, 0, 10, 0),
(2, 2, 20, 0, 5,  0),
(3, 3, 15, 0, 5,  0),
(4, 4, 30, 0, 8,  0),
(5, 5, 25, 0, 5,  0),
(6, 6, 18, 0, 5,  0),
(7, 7, 12, 0, 4,  0);

INSERT INTO delivery_partners (id, user_id, zone, latitude, longitude, availability_status, active_deliveries_count, max_active_deliveries, avg_delivery_time_minutes, rating, vehicle_type, version) VALUES
(1, 4, 'Bandra',      19.0565, 72.8340, 'AVAILABLE', 0, 3, 14.5, 4.9, 'EV_SCOOTER', 0),
(2, 5, 'Bandra',      19.0620, 72.8310, 'AVAILABLE', 1, 3, 16.2, 4.7, 'EV_SCOOTER', 0),
(3, 6, 'Lower Parel', 19.0012, 72.8289, 'AVAILABLE', 0, 3, 15.0, 4.8, 'MOTORCYCLE', 0);

-- Reset identity sequences after explicit seed IDs
ALTER TABLE users ALTER COLUMN id RESTART WITH 100;
ALTER TABLE customers ALTER COLUMN id RESTART WITH 100;
ALTER TABLE stores ALTER COLUMN id RESTART WITH 100;
ALTER TABLE products ALTER COLUMN id RESTART WITH 100;
ALTER TABLE inventory ALTER COLUMN id RESTART WITH 100;
ALTER TABLE delivery_partners ALTER COLUMN id RESTART WITH 100;
