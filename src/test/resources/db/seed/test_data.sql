-- Data the integration tests are written for, loaded instead of the demo data (E-41): a fictional RTV and AGD shop,
-- at most 10 rows per table (stock_movements: up to 20, derived from documents).
-- Stock levels are not typed in: they follow from the movements (last statement), so history matches the stock.

INSERT INTO users (username, password_hash, full_name, role)
VALUES ('jkowalski', '$2a$10$fa/bcN0TLLRiX7sV1bTASe4ts89AYdCVKWVnG19RtIorIjvNDGWOW', 'Jan Kowalski', 'EMPLOYEE'),
       ('anowak', '$2a$10$jtuIN4NvVu2r8TokW3XfjOz.iZ.29hw7s7FA5sW6P3yyVm8dka3la', 'Anna Nowak', 'EMPLOYEE');

INSERT INTO categories (name, active)
VALUES ('Telewizory', TRUE),
       ('Audio', TRUE),
       ('Małe AGD', TRUE),
       ('Duże AGD', FALSE);

INSERT INTO manufacturers (name, active)
VALUES ('Visiona', TRUE),
       ('Sonitra', TRUE),
       ('Domilux', TRUE),
       ('Frostel', FALSE);

INSERT INTO suppliers (name, phone, email, address, active)
VALUES ('Hurtownia RTV Antena', '+48 000 000 101', 'zamowienia@antena.example.com',
        'ul. Przykładowa 1, 00-001 Warszawa', TRUE),
       ('Hurtownia AGD Domowo', '+48 000 000 102', 'biuro@domowo.example.com',
        'ul. Testowa 15, 30-001 Kraków', TRUE),
       ('ChłodTech', '+48 000 000 103', NULL, 'ul. Zimna 7, 60-001 Poznań', FALSE);

INSERT INTO products (sku, name, category_id, manufacturer_id, purchase_price, sale_price, min_stock, active)
VALUES ('TV-001', 'Telewizor LED 43" 4K', (SELECT id FROM categories WHERE name = 'Telewizory'),
        (SELECT id FROM manufacturers WHERE name = 'Visiona'), 1199.00, 1699.00, 3, TRUE),
       ('TV-002', 'Telewizor QLED 55"', (SELECT id FROM categories WHERE name = 'Telewizory'),
        (SELECT id FROM manufacturers WHERE name = 'Visiona'), 2099.00, 2899.00, 3, TRUE),
       ('TV-003', 'Uchwyt ścienny do telewizora', (SELECT id FROM categories WHERE name = 'Telewizory'),
        (SELECT id FROM manufacturers WHERE name = 'Visiona'), 69.00, 129.00, 5, TRUE),
       ('AU-001', 'Soundbar 2.1 z subwooferem', (SELECT id FROM categories WHERE name = 'Audio'),
        (SELECT id FROM manufacturers WHERE name = 'Sonitra'), 499.00, 799.00, 2, TRUE),
       ('AU-002', 'Słuchawki bezprzewodowe', (SELECT id FROM categories WHERE name = 'Audio'),
        (SELECT id FROM manufacturers WHERE name = 'Sonitra'), 179.00, 299.00, 5, TRUE),
       ('AU-003', 'Głośnik przenośny Bluetooth', (SELECT id FROM categories WHERE name = 'Audio'),
        (SELECT id FROM manufacturers WHERE name = 'Sonitra'), 129.00, 219.00, 0, TRUE),
       ('MA-001', 'Czajnik elektryczny 1,7 l', (SELECT id FROM categories WHERE name = 'Małe AGD'),
        (SELECT id FROM manufacturers WHERE name = 'Domilux'), 69.00, 119.00, 5, TRUE),
       ('MA-002', 'Ekspres do kawy ciśnieniowy', (SELECT id FROM categories WHERE name = 'Małe AGD'),
        (SELECT id FROM manufacturers WHERE name = 'Domilux'), 899.00, 1299.00, 2, TRUE),
       ('MA-003', 'Odkurzacz bezprzewodowy', (SELECT id FROM categories WHERE name = 'Małe AGD'),
        (SELECT id FROM manufacturers WHERE name = 'Domilux'), 649.00, 999.00, 3, TRUE),
       ('DA-001', 'Lodówka z zamrażarką 185 cm', (SELECT id FROM categories WHERE name = 'Duże AGD'),
        (SELECT id FROM manufacturers WHERE name = 'Frostel'), 1899.00, 2599.00, 0, FALSE);

-- On an empty database these rows get ids 1-3, so the numbers follow the application's PZ/<id> format.
-- Each delivery was ordered from the supplier a few days before it was received (E-40).
INSERT INTO deliveries (delivery_number, supplier_id, status, created_by, created_at, received_by, received_at)
VALUES ('PZ/000001', (SELECT id FROM suppliers WHERE name = 'Hurtownia RTV Antena'), 'RECEIVED',
        (SELECT id FROM users WHERE username = 'anowak'), CURRENT_DATE - INTERVAL 14 DAY + INTERVAL '15:20' HOUR_MINUTE,
        (SELECT id FROM users WHERE username = 'jkowalski'), CURRENT_DATE - INTERVAL 12 DAY + INTERVAL '9:15' HOUR_MINUTE),
       ('PZ/000002', (SELECT id FROM suppliers WHERE name = 'Hurtownia AGD Domowo'), 'RECEIVED',
        (SELECT id FROM users WHERE username = 'anowak'), CURRENT_DATE - INTERVAL 10 DAY + INTERVAL '11:05' HOUR_MINUTE,
        (SELECT id FROM users WHERE username = 'anowak'), CURRENT_DATE - INTERVAL 8 DAY + INTERVAL '13:30' HOUR_MINUTE),
       ('PZ/000003', (SELECT id FROM suppliers WHERE name = 'Hurtownia RTV Antena'), 'RECEIVED',
        (SELECT id FROM users WHERE username = 'jkowalski'), CURRENT_DATE - INTERVAL 5 DAY + INTERVAL '16:45' HOUR_MINUTE,
        (SELECT id FROM users WHERE username = 'jkowalski'), CURRENT_DATE - INTERVAL 3 DAY + INTERVAL '10:40' HOUR_MINUTE);

-- PZ/000003 arrived with 2 pieces of AU-002 missing.
INSERT INTO delivery_items (delivery_id, product_id, ordered_quantity, received_quantity, unit_purchase_price)
VALUES ((SELECT id FROM deliveries WHERE delivery_number = 'PZ/000001'), (SELECT id FROM products WHERE sku = 'TV-001'), 6, 6, 1199.00),
       ((SELECT id FROM deliveries WHERE delivery_number = 'PZ/000001'), (SELECT id FROM products WHERE sku = 'TV-002'), 3, 3, 2099.00),
       ((SELECT id FROM deliveries WHERE delivery_number = 'PZ/000001'), (SELECT id FROM products WHERE sku = 'TV-003'), 10, 10, 69.00),
       ((SELECT id FROM deliveries WHERE delivery_number = 'PZ/000001'), (SELECT id FROM products WHERE sku = 'AU-001'), 4, 4, 499.00),
       ((SELECT id FROM deliveries WHERE delivery_number = 'PZ/000002'), (SELECT id FROM products WHERE sku = 'MA-001'), 12, 12, 69.00),
       ((SELECT id FROM deliveries WHERE delivery_number = 'PZ/000002'), (SELECT id FROM products WHERE sku = 'MA-002'), 3, 3, 899.00),
       ((SELECT id FROM deliveries WHERE delivery_number = 'PZ/000002'), (SELECT id FROM products WHERE sku = 'MA-003'), 2, 2, 649.00),
       ((SELECT id FROM deliveries WHERE delivery_number = 'PZ/000003'), (SELECT id FROM products WHERE sku = 'AU-002'), 12, 10, NULL),
       ((SELECT id FROM deliveries WHERE delivery_number = 'PZ/000003'), (SELECT id FROM products WHERE sku = 'TV-001'), 2, 2, 1189.00),
       ((SELECT id FROM deliveries WHERE delivery_number = 'PZ/000003'), (SELECT id FROM products WHERE sku = 'TV-003'), 5, 5, 68.00);

-- One order in every status; ids 1-8 match the ZAM/<id> numbers. Paid orders were paid by the employee who took them.
INSERT INTO orders (order_number, delivery_type, status, customer_name, customer_phone, shipping_address, total_amount,
                    created_by, created_at, reserved_until, paid_at, completed_at)
VALUES ('ZAM/000001', 'PICKUP', 'COMPLETED', 'Piotr Wiśniewski', '+48 000 000 301', NULL, 238.00,
        (SELECT id FROM users WHERE username = 'anowak'),
        CURRENT_DATE - INTERVAL 7 DAY + INTERVAL '10:05' HOUR_MINUTE, CURRENT_DATE - INTERVAL 6 DAY + INTERVAL '10:05' HOUR_MINUTE,
        CURRENT_DATE - INTERVAL 7 DAY + INTERVAL '10:20' HOUR_MINUTE, CURRENT_DATE - INTERVAL 7 DAY + INTERVAL '16:00' HOUR_MINUTE),
       ('ZAM/000002', 'SHIPPING', 'COMPLETED', 'Katarzyna Zielińska', '+48 000 000 302', 'ul. Lipowa 3, 31-001 Kraków', 1878.00,
        (SELECT id FROM users WHERE username = 'jkowalski'),
        CURRENT_DATE - INTERVAL 6 DAY + INTERVAL '9:40' HOUR_MINUTE, CURRENT_DATE - INTERVAL 5 DAY + INTERVAL '9:40' HOUR_MINUTE,
        CURRENT_DATE - INTERVAL 6 DAY + INTERVAL '12:00' HOUR_MINUTE, CURRENT_DATE - INTERVAL 4 DAY + INTERVAL '14:30' HOUR_MINUTE),
       ('ZAM/000003', 'PICKUP', 'CANCELLED', 'Ewa Szymańska', '+48 000 000 303', NULL, 799.00,
        (SELECT id FROM users WHERE username = 'jkowalski'),
        CURRENT_DATE - INTERVAL 5 DAY + INTERVAL '13:00' HOUR_MINUTE, CURRENT_DATE - INTERVAL 4 DAY + INTERVAL '13:00' HOUR_MINUTE,
        CURRENT_DATE - INTERVAL 5 DAY + INTERVAL '13:10' HOUR_MINUTE, NULL),
       ('ZAM/000004', 'PICKUP', 'EXPIRED', 'Paweł Wójcik', '+48 000 000 304', NULL, 999.00,
        (SELECT id FROM users WHERE username = 'anowak'),
        CURRENT_DATE - INTERVAL 3 DAY + INTERVAL '12:30' HOUR_MINUTE, CURRENT_DATE - INTERVAL 2 DAY + INTERVAL '12:30' HOUR_MINUTE,
        NULL, NULL),
       ('ZAM/000005', 'SHIPPING', 'SHIPPED', 'Tomasz Lewandowski', '+48 000 000 305', 'ul. Polna 12, 61-001 Poznań', 598.00,
        (SELECT id FROM users WHERE username = 'anowak'),
        CURRENT_DATE - INTERVAL 2 DAY + INTERVAL '11:15' HOUR_MINUTE, CURRENT_DATE - INTERVAL 1 DAY + INTERVAL '11:15' HOUR_MINUTE,
        CURRENT_DATE - INTERVAL 2 DAY + INTERVAL '11:45' HOUR_MINUTE, NULL),
       ('ZAM/000006', 'SHIPPING', 'PAID', 'Marek Dąbrowski', '+48 000 000 306', 'ul. Słoneczna 8, 80-001 Gdańsk', 2899.00,
        (SELECT id FROM users WHERE username = 'anowak'),
        CURRENT_DATE - INTERVAL 1 DAY + INTERVAL '9:10' HOUR_MINUTE, CURRENT_DATE + INTERVAL '9:10' HOUR_MINUTE,
        CURRENT_DATE - INTERVAL 1 DAY + INTERVAL '9:30' HOUR_MINUTE, NULL),
       ('ZAM/000007', 'PICKUP', 'PAID', 'Agnieszka Kamińska', '+48 000 000 307', NULL, 1299.00,
        (SELECT id FROM users WHERE username = 'jkowalski'),
        CURRENT_DATE - INTERVAL 1 DAY + INTERVAL '15:20' HOUR_MINUTE, CURRENT_DATE + INTERVAL '15:20' HOUR_MINUTE,
        CURRENT_DATE - INTERVAL 1 DAY + INTERVAL '15:30' HOUR_MINUTE, NULL),
       ('ZAM/000008', 'SHIPPING', 'NEW', 'Joanna Kowalczyk', '+48 000 000 308', 'ul. Ogrodowa 21, 90-001 Łódź', 4295.00,
        (SELECT id FROM users WHERE username = 'jkowalski'),
        NOW() - INTERVAL 2 HOUR, NOW() + INTERVAL 22 HOUR, NULL, NULL);

-- ZAM/000002 keeps its historical TV-001 price (1749.00); the catalog price was lowered later.
INSERT INTO order_items (order_id, product_id, quantity, unit_price)
VALUES ((SELECT id FROM orders WHERE order_number = 'ZAM/000001'), (SELECT id FROM products WHERE sku = 'MA-001'), 2, 119.00),
       ((SELECT id FROM orders WHERE order_number = 'ZAM/000002'), (SELECT id FROM products WHERE sku = 'TV-001'), 1, 1749.00),
       ((SELECT id FROM orders WHERE order_number = 'ZAM/000002'), (SELECT id FROM products WHERE sku = 'TV-003'), 1, 129.00),
       ((SELECT id FROM orders WHERE order_number = 'ZAM/000003'), (SELECT id FROM products WHERE sku = 'AU-001'), 1, 799.00),
       ((SELECT id FROM orders WHERE order_number = 'ZAM/000004'), (SELECT id FROM products WHERE sku = 'MA-003'), 1, 999.00),
       ((SELECT id FROM orders WHERE order_number = 'ZAM/000005'), (SELECT id FROM products WHERE sku = 'AU-002'), 2, 299.00),
       ((SELECT id FROM orders WHERE order_number = 'ZAM/000006'), (SELECT id FROM products WHERE sku = 'TV-002'), 1, 2899.00),
       ((SELECT id FROM orders WHERE order_number = 'ZAM/000007'), (SELECT id FROM products WHERE sku = 'MA-002'), 1, 1299.00),
       ((SELECT id FROM orders WHERE order_number = 'ZAM/000008'), (SELECT id FROM products WHERE sku = 'TV-001'), 2, 1699.00),
       ((SELECT id FROM orders WHERE order_number = 'ZAM/000008'), (SELECT id FROM products WHERE sku = 'AU-002'), 3, 299.00);

INSERT INTO stock_movements (product_id, movement_type, quantity_delta, reference_number, created_by, created_at)
SELECT di.product_id, 'DELIVERY', di.received_quantity, d.delivery_number, d.received_by, d.received_at
FROM delivery_items di
JOIN deliveries d ON d.id = di.delivery_id
WHERE di.received_quantity > 0
ORDER BY d.id, di.product_id;

INSERT INTO stock_movements (product_id, movement_type, quantity_delta, reference_number, created_by, created_at)
SELECT oi.product_id, 'ORDER_OUT', -oi.quantity, o.order_number, o.created_by, o.paid_at
FROM order_items oi
JOIN orders o ON o.id = oi.order_id
WHERE o.paid_at IS NOT NULL
ORDER BY o.id, oi.product_id;

-- ZAM/000003 was cancelled after payment, so its unit went back to stock.
INSERT INTO stock_movements (product_id, movement_type, quantity_delta, reference_number, created_by, created_at)
VALUES ((SELECT id FROM products WHERE sku = 'AU-001'), 'ORDER_CANCEL_IN', 1, 'ZAM/000003',
        (SELECT id FROM users WHERE username = 'jkowalski'), CURRENT_DATE - INTERVAL 5 DAY + INTERVAL '17:45' HOUR_MINUTE);

UPDATE products p
SET p.physical_stock = (SELECT COALESCE(SUM(m.quantity_delta), 0) FROM stock_movements m WHERE m.product_id = p.id);
