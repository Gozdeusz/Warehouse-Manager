-- E-40: a delivery starts as an order to the supplier (ORDERED) and changes the stock only once received (RECEIVED).
-- created_by / created_at: who ordered it and when; received_by / received_at: who received it and when.
ALTER TABLE deliveries
    ADD COLUMN status      VARCHAR(20) NOT NULL DEFAULT 'RECEIVED' AFTER supplier_id,
    ADD COLUMN received_by BIGINT      NULL AFTER created_at,
    ADD COLUMN received_at DATETIME    NULL AFTER received_by;

-- Deliveries saved before this migration were received when they were saved.
UPDATE deliveries SET received_by = created_by, received_at = created_at;

ALTER TABLE deliveries
    ALTER COLUMN status SET DEFAULT 'ORDERED',
    ADD CONSTRAINT fk_deliveries_receiver FOREIGN KEY (received_by) REFERENCES users (id),
    ADD CONSTRAINT ck_deliveries_status CHECK (status IN ('ORDERED', 'RECEIVED')),
    ADD CONSTRAINT ck_deliveries_received
        CHECK ((status = 'RECEIVED') = (received_by IS NOT NULL AND received_at IS NOT NULL));

-- The ordered quantity, and the quantity counted at receipt: NULL until then, at most the ordered one.
ALTER TABLE delivery_items DROP CHECK ck_delivery_items_quantity;
ALTER TABLE delivery_items RENAME COLUMN quantity TO ordered_quantity;
ALTER TABLE delivery_items ADD COLUMN received_quantity INT NULL AFTER ordered_quantity;

UPDATE delivery_items SET received_quantity = ordered_quantity;

ALTER TABLE delivery_items
    ADD CONSTRAINT ck_delivery_items_ordered CHECK (ordered_quantity > 0),
    ADD CONSTRAINT ck_delivery_items_received CHECK (received_quantity BETWEEN 0 AND ordered_quantity);
