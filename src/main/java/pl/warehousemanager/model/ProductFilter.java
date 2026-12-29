package pl.warehousemanager.model;

/**
 * Catalog filters; null means "any". The text is matched against the name and the SKU. {@code belowMinStock} keeps
 * only active products with fewer units than their minimum, as counted on the main panel.
 */
public record ProductFilter(String text, Long categoryId, Long manufacturerId, boolean belowMinStock) {

    public static final ProductFilter ALL = new ProductFilter(null, null, null);

    /** A filter without the minimum stock condition. */
    public ProductFilter(String text, Long categoryId, Long manufacturerId) {
        this(text, categoryId, manufacturerId, false);
    }
}
