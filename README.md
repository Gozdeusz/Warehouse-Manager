# Stash – Warehouse Manager

Desktop application for the warehouse of a small shop: products, customer orders with 24-hour stock reservations,
supplier deliveries, stock history and statistics.

![Java 21](https://img.shields.io/badge/Java-21-E76F00?logo=openjdk&logoColor=white)
![JavaFX 21](https://img.shields.io/badge/JavaFX-21-1F6FEB)
![MySQL 8+](https://img.shields.io/badge/MySQL-8%2B-4479A1?logo=mysql&logoColor=white)
![Flyway](https://img.shields.io/badge/Flyway-migrations-CC0200?logo=flyway&logoColor=white)
![Tests](https://img.shields.io/badge/tests-238%20passing-brightgreen)

![Main panel](screenshots/dashboard.png)

## Features

- **Orders** – pickup or shipping. The first product reserves stock for 24 hours, payment takes it off the shelf,
  cancelling brings it back. Row locks stop two employees from selling the last unit twice.
- **Deliveries** – order from a supplier (1–1000 units per item), then receive it with the counted quantities;
  stock grows only on receipt.
- **Products** – catalogue with search and filters, physical / reserved / available stock and a low-stock threshold.
- **History and statistics** – every stock change is recorded; dashboard figures, stock chart, orders and daily revenue.
- **Roles** – administrator (users, catalogue, categories, manufacturers, suppliers) and employee; BCrypt passwords.

The user interface is in Polish.

## Screenshots

| Orders | New order |
| --- | --- |
| ![Orders](screenshots/orders.png) | ![New order](screenshots/new-order.png) |
| **Deliveries** | **Statistics** |
| ![Deliveries](screenshots/deliveries.png) | ![Statistics](screenshots/statistics.png) |

## Tech stack

- **UI:** JavaFX 21 (FXML views, CSS); controllers run database work in the background.
- **Logic:** services with the business rules and role checks, one transaction per operation.
- **Data:** MySQL 8 through plain JDBC repositories (PreparedStatement), HikariCP pool, Flyway migrations.
- **Tests:** JUnit 5 and Mockito (149 unit tests), 89 integration tests on a real MySQL database.

## Getting started

Requirements: JDK 21 (on Windows with `JAVA_HOME` pointing to it) and MySQL 8.0 or newer.

1. Create the database and its user:
   ```sql
   CREATE DATABASE warehouse_manager;
   CREATE USER 'warehouse_app'@'localhost' IDENTIFIED BY 'choose-a-password';
   GRANT ALL ON warehouse_manager.* TO 'warehouse_app'@'localhost';
   ```
2. Copy `application.example.properties` to `application.properties` and fill in `db.password`
   and `app.admin.password` (8–72 characters).
3. Run `./mvnw javafx:run` (Windows: `.\mvnw.cmd javafx:run`).
   Or, on Windows, download `Stash-windows.zip` from [Releases](../../releases), unzip it and start `Stash.exe`;
   its `application.properties` goes next to it, made from the example file included there.
4. Log in as `admin` with the password from step 2. The first start creates the tables and, with `app.demo=true`,
   loads half a year of demo data.

**Tests:** `./mvnw verify`. The integration tests need a second database, `warehouse_manager_test`, set in
`application-test.properties` (also a copy of the example file); they recreate its tables on every run.

**Build Stash.exe:** `.\build-exe.ps1` (output in `target\dist`). **API docs:** `./mvnw javadoc:javadoc`.

<details>
<summary><b>Database schema</b></summary>

```mermaid
erDiagram
    categories ||--o{ products : groups
    manufacturers ||--o{ products : makes
    products ||--o{ order_items : "ordered as"
    products ||--o{ delivery_items : "delivered as"
    products ||--o{ stock_movements : "stock changes"
    orders ||--|{ order_items : contains
    suppliers ||--o{ deliveries : supplies
    deliveries ||--|{ delivery_items : contains
    users ||--o{ orders : creates
    users ||--o{ deliveries : "orders / receives"
    users ||--o{ stock_movements : records

    products {
        bigint id PK
        varchar sku UK
        varchar name
        bigint category_id FK
        bigint manufacturer_id FK
        decimal purchase_price
        decimal sale_price
        int physical_stock
        int min_stock
        boolean active
    }
    orders {
        bigint id PK
        varchar order_number UK
        varchar delivery_type "PICKUP, SHIPPING"
        varchar status "NEW, PAID, SHIPPED, COMPLETED, CANCELLED, EXPIRED"
        varchar customer_name
        varchar customer_phone
        varchar shipping_address
        decimal total_amount
        bigint created_by FK
        datetime reserved_until
        datetime paid_at
        datetime completed_at
    }
    order_items {
        bigint id PK
        bigint order_id FK
        bigint product_id FK
        int quantity
        decimal unit_price
    }
    deliveries {
        bigint id PK
        varchar delivery_number UK
        bigint supplier_id FK
        varchar status "ORDERED, RECEIVED"
        bigint created_by FK
        bigint received_by FK
        datetime received_at
    }
    delivery_items {
        bigint id PK
        bigint delivery_id FK
        bigint product_id FK
        int ordered_quantity
        int received_quantity
        decimal unit_purchase_price
    }
    stock_movements {
        bigint id PK
        bigint product_id FK
        varchar movement_type "DELIVERY, ORDER_OUT, ORDER_CANCEL_IN"
        int quantity_delta
        varchar reference_number
        bigint created_by FK
        datetime created_at
    }
    users {
        bigint id PK
        varchar username UK
        char password_hash
        varchar full_name
        varchar role "ADMIN, EMPLOYEE"
        boolean active
    }
    suppliers {
        bigint id PK
        varchar name UK
        varchar phone
        varchar email
        varchar address
        boolean active
    }
    categories {
        bigint id PK
        varchar name UK
        boolean active
    }
    manufacturers {
        bigint id PK
        varchar name UK
        boolean active
    }
```

</details>
