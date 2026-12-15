package pl.warehousemanager.ui;

public enum View {
    LOGIN("login-view.fxml", "Logowanie"),
    MAIN("main-view.fxml", "Panel główny"),
    DASHBOARD("dashboard-view.fxml", "Panel główny"),
    USERS("users-view.fxml", "Użytkownicy"),
    PRODUCTS("products-view.fxml", "Produkty"),
    DELIVERIES("deliveries-view.fxml", "Dostawy"),
    NEW_DELIVERY("new-delivery-view.fxml", "Zamówienie u dostawcy"),
    RECEIVE_DELIVERY("receive-delivery-view.fxml", "Przyjęcie dostawy"),
    ORDERS("order-list-view.fxml", "Zamówienia"),
    NEW_ORDER("new-order-view.fxml", "Nowe zamówienie"),
    HISTORY("history-view.fxml", "Historia magazynu"),
    STATISTICS("statistics-view.fxml", "Statystyki"),
    SETTINGS("settings-view.fxml", "Ustawienia"),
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
