package pl.warehousemanager.model;

public record Supplier(long id, String name, String phone, String email, String address, boolean active) {
}
