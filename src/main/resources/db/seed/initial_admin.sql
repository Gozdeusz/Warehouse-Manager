-- Main administrator, created on a database without users. Password: see the project documentation.
INSERT INTO users (username, password_hash, full_name, role)
VALUES ('admin', '$2a$10$BxRzB0PV63ovb5LPEb6h.e9t5F1nd1lRGDQlSrRLgxRF6gDtsbzgy', 'Główny administrator', 'ADMIN');
