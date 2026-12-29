package pl.warehousemanager.model;

/** A supplier the deliveries are ordered from. */
public record Supplier(long id, String name, String phone, String email, String address, boolean active) {
}
