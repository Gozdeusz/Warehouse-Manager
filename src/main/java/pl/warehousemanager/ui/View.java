package pl.warehousemanager.ui;

public enum View {
    LOGIN("login-view.fxml", "Logowanie"),
    MAIN("main-view.fxml", "Panel główny"),
    USERS("users-view.fxml", "Użytkownicy"),
    PRODUCTS("products-view.fxml", "Produkty"),
    DELIVERIES("deliveries-view.fxml", "Dostawy"),
    ORDERS("orders-view.fxml", "Zamówienia"),
    ORDER_LIST("order-list-view.fxml", "Lista zamówień"),
    NEW_ORDER("new-order-view.fxml", "Nowe zamówienie"),
    HISTORY("history-view.fxml", "Historia magazynu"),
    DICTIONARIES("dictionaries-view.fxml", "Słowniki"),
    DICTIONARY("dictionary-view.fxml", "Słownik"),
    SUPPLIERS("suppliers-view.fxml", "Dostawcy");

    private final String fxml;
    private final String title;

    View(String fxml, String title) {
        this.fxml = fxml;
        this.title = title;
    }

    public String fxml() {
        return fxml;
    }

    public String title() {
        return title;
    }
}
