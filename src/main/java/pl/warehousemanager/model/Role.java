package pl.warehousemanager.model;

/** What a user may do. */
public enum Role {
    /** Everything, including the settings: accounts, dictionaries, suppliers and the product catalog. */
    ADMIN,
    /** Orders and deliveries; reads the catalog, the stock history and the statistics. */
    EMPLOYEE
}
