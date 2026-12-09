CREATE TABLE users (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    username      VARCHAR(50)  NOT NULL,
    password_hash CHAR(60)     NOT NULL,
    full_name     VARCHAR(100) NOT NULL,
    role          VARCHAR(20)  NOT NULL,
    active        BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uq_users_username UNIQUE (username),
    CONSTRAINT ck_users_role CHECK (role IN ('ADMIN', 'EMPLOYEE'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_as_ci;

CREATE TABLE categories (
    id     BIGINT       NOT NULL AUTO_INCREMENT,
    name   VARCHAR(100) NOT NULL,
    active BOOLEAN      NOT NULL DEFAULT TRUE,
    PRIMARY KEY (id),
    CONSTRAINT uq_categories_name UNIQUE (name)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_as_ci;

CREATE TABLE manufacturers (
    id     BIGINT       NOT NULL AUTO_INCREMENT,
    name   VARCHAR(100) NOT NULL,
    active BOOLEAN      NOT NULL DEFAULT TRUE,
    PRIMARY KEY (id),
    CONSTRAINT uq_manufacturers_name UNIQUE (name)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_as_ci;

CREATE TABLE suppliers (
    id      BIGINT       NOT NULL AUTO_INCREMENT,
    name    VARCHAR(150) NOT NULL,
    phone   VARCHAR(30)  NULL,
    email   VARCHAR(150) NULL,
    address VARCHAR(255) NULL,
    active  BOOLEAN      NOT NULL DEFAULT TRUE,
    PRIMARY KEY (id),
    CONSTRAINT uq_suppliers_name UNIQUE (name)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_as_ci;

CREATE TABLE products (
    id              BIGINT         NOT NULL AUTO_INCREMENT,
    sku             VARCHAR(50)    NOT NULL,
    name            VARCHAR(200)   NOT NULL,
    category_id     BIGINT         NOT NULL,
    manufacturer_id BIGINT         NOT NULL,
    purchase_price  DECIMAL(10, 2) NOT NULL,
    sale_price      DECIMAL(10, 2) NOT NULL,
    physical_stock  INT            NOT NULL DEFAULT 0,
    min_stock       INT            NOT NULL DEFAULT 0,
    active          BOOLEAN        NOT NULL DEFAULT TRUE,
    PRIMARY KEY (id),
    CONSTRAINT uq_products_sku UNIQUE (sku),
    CONSTRAINT fk_products_category FOREIGN KEY (category_id) REFERENCES categories (id),
    CONSTRAINT fk_products_manufacturer FOREIGN KEY (manufacturer_id) REFERENCES manufacturers (id),
    CONSTRAINT ck_products_physical_stock CHECK (physical_stock >= 0),
    CONSTRAINT ck_products_min_stock CHECK (min_stock >= 0),
    CONSTRAINT ck_products_purchase_price CHECK (purchase_price > 0),
    CONSTRAINT ck_products_sale_price CHECK (sale_price > 0),
    INDEX ix_products_name (name)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_as_ci;

CREATE TABLE deliveries (
    id              BIGINT      NOT NULL AUTO_INCREMENT,
    delivery_number VARCHAR(50) NOT NULL,
    supplier_id     BIGINT      NOT NULL,
    created_by      BIGINT      NOT NULL,
    created_at      DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uq_deliveries_number UNIQUE (delivery_number),
    CONSTRAINT fk_deliveries_supplier FOREIGN KEY (supplier_id) REFERENCES suppliers (id),
    CONSTRAINT fk_deliveries_user FOREIGN KEY (created_by) REFERENCES users (id),
    INDEX ix_deliveries_created_at (created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_as_ci;

CREATE TABLE delivery_items (
    id                  BIGINT         NOT NULL AUTO_INCREMENT,
    delivery_id         BIGINT         NOT NULL,
    product_id          BIGINT         NOT NULL,
    quantity            INT            NOT NULL,
    unit_purchase_price DECIMAL(10, 2) NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_delivery_items_product UNIQUE (delivery_id, product_id),
    CONSTRAINT fk_delivery_items_delivery FOREIGN KEY (delivery_id) REFERENCES deliveries (id),
    CONSTRAINT fk_delivery_items_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT ck_delivery_items_quantity CHECK (quantity > 0),
    CONSTRAINT ck_delivery_items_price CHECK (unit_purchase_price > 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_as_ci;

CREATE TABLE orders (
    id               BIGINT         NOT NULL AUTO_INCREMENT,
    order_number     VARCHAR(50)    NOT NULL,
    delivery_type    VARCHAR(20)    NOT NULL,
    status           VARCHAR(20)    NOT NULL DEFAULT 'NEW',
    customer_name    VARCHAR(150)   NOT NULL,
    customer_phone   VARCHAR(30)    NOT NULL,
    shipping_address VARCHAR(255)   NULL,
    total_amount     DECIMAL(10, 2) NOT NULL,
    created_by       BIGINT         NOT NULL,
    created_at       DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    reserved_until   DATETIME       NOT NULL,
    paid_at          DATETIME       NULL,
    completed_at     DATETIME       NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_orders_number UNIQUE (order_number),
    CONSTRAINT fk_orders_user FOREIGN KEY (created_by) REFERENCES users (id),
    CONSTRAINT ck_orders_delivery_type CHECK (delivery_type IN ('PICKUP', 'SHIPPING')),
    CONSTRAINT ck_orders_status CHECK (status IN
        ('NEW', 'PAID', 'SHIPPED', 'COMPLETED', 'CANCELLED', 'EXPIRED')),
    CONSTRAINT ck_orders_address CHECK
        (delivery_type = 'PICKUP' OR shipping_address IS NOT NULL),
    CONSTRAINT ck_orders_total CHECK (total_amount > 0),
    INDEX ix_orders_status_reserved (status, reserved_until),
    INDEX ix_orders_created_at (created_at),
    INDEX ix_orders_completed_at (completed_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_as_ci;

CREATE TABLE order_items (
    id         BIGINT         NOT NULL AUTO_INCREMENT,
    order_id   BIGINT         NOT NULL,
    product_id BIGINT         NOT NULL,
    quantity   INT            NOT NULL,
    unit_price DECIMAL(10, 2) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_order_items_product UNIQUE (order_id, product_id),
    CONSTRAINT fk_order_items_order FOREIGN KEY (order_id) REFERENCES orders (id),
    CONSTRAINT fk_order_items_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT ck_order_items_quantity CHECK (quantity > 0),
    CONSTRAINT ck_order_items_price CHECK (unit_price > 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_as_ci;

CREATE TABLE stock_movements (
    id               BIGINT      NOT NULL AUTO_INCREMENT,
    product_id       BIGINT      NOT NULL,
    movement_type    VARCHAR(20) NOT NULL,
    quantity_delta   INT         NOT NULL,
    reference_number VARCHAR(50) NOT NULL,
    created_by       BIGINT      NOT NULL,
    created_at       DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT fk_stock_movements_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT fk_stock_movements_user FOREIGN KEY (created_by) REFERENCES users (id),
    CONSTRAINT ck_stock_movements_type CHECK (movement_type IN
        ('DELIVERY', 'ORDER_OUT', 'ORDER_CANCEL_IN')),
    CONSTRAINT ck_stock_movements_sign CHECK (
        (movement_type = 'ORDER_OUT' AND quantity_delta < 0)
        OR (movement_type IN ('DELIVERY', 'ORDER_CANCEL_IN') AND quantity_delta > 0)),
    INDEX ix_stock_movements_created_at (created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_as_ci;
