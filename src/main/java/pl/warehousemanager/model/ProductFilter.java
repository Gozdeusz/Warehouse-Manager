package pl.warehousemanager.model;

/** Catalog filters; null means "any". The text is matched against the name and the SKU. */
public record ProductFilter(String text, Long categoryId, Long manufacturerId) {

    public static final ProductFilter ALL = new ProductFilter(null, null, null);
}
