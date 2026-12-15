package pl.warehousemanager.ui;

import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.css.PseudoClass;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.stage.Stage;
import javafx.util.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import pl.warehousemanager.exception.AuthorizationException;
import pl.warehousemanager.exception.InvalidOrderStateException;
import pl.warehousemanager.exception.ValidationException;
import pl.warehousemanager.model.CustomerData;
import pl.warehousemanager.model.DeliveryType;
import pl.warehousemanager.model.Order;
import pl.warehousemanager.model.OrderItem;
import pl.warehousemanager.model.Product;
import pl.warehousemanager.service.OrderService;
import pl.warehousemanager.service.ProductService;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Window for composing an order (E-35, E-37). The first "+" creates the order awaiting payment, so its units are
 * reserved at once and other users see them as unavailable; every next "+" adds units to it and "−" of a line takes
 * one off. "Zapisz zamówienie" keeps the order, "Anuluj zamówienie" or closing the window gives it up and its units
 * become available again. Each section folds with the arrow in its title, eased out (E-38); the lists share their
 * space by dragging.
 */
public class NewOrderController {

    private static final Logger log = LoggerFactory.getLogger(NewOrderController.class);
    private static final PseudoClass INACTIVE = PseudoClass.getPseudoClass("inactive");
    private static final Duration REFRESH_INTERVAL = Duration.seconds(10);
    private static final double MIN_WIDTH = 900;
    private static final double MIN_HEIGHT = 720;
    private static final int MIN_PRODUCT_ROWS = 5;
    private static final int MIN_ITEM_ROWS = 2;
    private static final double ROW_HEIGHT = 32; // .table-row-cell in app.css
    private static final double TABLE_FRAME_HEIGHT = 44; // column headers 34, padding and border 10
    private static final double LISTS_DIVIDER = 0.65;

    @FXML
    private Parent root;
    @FXML
    private Label titleLabel;
    @FXML
    private Label reservationLabel;
    @FXML
    private FoldingSection customerPane;
    @FXML
    private ComboBox<DeliveryType> deliveryTypeBox;
    @FXML
    private TextField firstNameField;
    @FXML
    private TextField lastNameField;
    @FXML
    private TextField phoneField;
    @FXML
    private TextField shippingAddressField;
    @FXML
    private SplitPane listsPane;
    @FXML
    private FoldingSection productsPane;
    @FXML
    private FoldingSection itemsPane;
    @FXML
    private TextField searchField;
    @FXML
    private TableView<Product> productsTable;
    @FXML
    private TableColumn<Product, String> skuColumn;
    @FXML
    private TableColumn<Product, String> nameColumn;
    @FXML
    private TableColumn<Product, String> availableColumn;
    @FXML
    private TableColumn<Product, String> priceColumn;
    @FXML
    private TableColumn<Product, Product> quantityColumn;
    @FXML
    private TableColumn<Product, Product> addColumn;
    @FXML
    private TableView<OrderItem> itemsTable;
    @FXML
    private TableColumn<OrderItem, String> itemSkuColumn;
    @FXML
    private TableColumn<OrderItem, String> itemNameColumn;
    @FXML
    private TableColumn<OrderItem, OrderItem> itemQuantityColumn;
    @FXML
    private TableColumn<OrderItem, String> itemPriceColumn;
    @FXML
    private TableColumn<OrderItem, String> itemValueColumn;
    @FXML
    private Label totalLabel;
    @FXML
    private Button saveButton;

    private final OrderService orderService;
    private final ProductService productService;
    private final ObservableList<Product> products = FXCollections.observableArrayList();
    private final FilteredList<Product> shownProducts = new FilteredList<>(products);
    private final Map<Long, String> typedQuantities = new HashMap<>();
    private final Timeline autoRefresh = new Timeline(new KeyFrame(REFRESH_INTERVAL, event -> refreshAutomatically()));
    private Set<Long> activeProductIds = Set.of();
    private double listsDivider = LISTS_DIVIDER;
    private Stage window;
    private Order order;
    private boolean busy;
    private int productLoads;
    private Long savedOrderId;
    private String closingMessage;

    public NewOrderController(OrderService orderService, ProductService productService) {
        this.orderService = orderService;
        this.productService = productService;
    }

    @FXML
    private void initialize() {
        Tables.column(skuColumn, Product::sku);
        Tables.column(nameColumn, Product::name);
        Tables.column(availableColumn, product -> String.valueOf(product.availableQuantity()));
        Tables.column(priceColumn, product -> Labels.money(product.salePrice()));
        // An empty quantity means 1.
        Tables.field(quantityColumn, typedQuantities, "1", this::add, product -> product.availableQuantity() <= 0);
        Tables.button(addColumn, "+", "Dodaj do zamówienia", this::add, product -> product.availableQuantity() <= 0);
        productsTable.setItems(shownProducts);
        productsTable.setMinHeight(TABLE_FRAME_HEIGHT + MIN_PRODUCT_ROWS * ROW_HEIGHT);
        Tables.search(searchField, shownProducts, Product::name, Product::sku);

        Tables.column(itemSkuColumn, OrderItem::sku);
        Tables.column(itemNameColumn, OrderItem::productName);
        itemQuantityColumn.setCellValueFactory(data -> new ReadOnlyObjectWrapper<>(data.getValue()));
        itemQuantityColumn.setCellFactory(column -> new StepperCell());
        Tables.column(itemPriceColumn, item -> Labels.money(item.unitPrice()));
        Tables.column(itemValueColumn, item -> Labels.money(item.value()));
        itemsTable.setRowFactory(table -> new ItemRow());
        itemsTable.setMinHeight(TABLE_FRAME_HEIGHT + MIN_ITEM_ROWS * ROW_HEIGHT);

        listsPane.setDividerPositions(LISTS_DIVIDER);
        foldable(productsPane, itemsPane);
        foldable(itemsPane, productsPane);

        deliveryTypeBox.getItems().setAll(DeliveryType.values());
        deliveryTypeBox.setConverter(Labels.converter(Labels::deliveryType));
        deliveryTypeBox.setValue(DeliveryType.PICKUP);
        shippingAddressField.disableProperty()
                .bind(deliveryTypeBox.valueProperty().isNotEqualTo(DeliveryType.SHIPPING));
        showOrder();
        loadProducts(Dialogs::showError);
    }

    /** Shows the window and returns once it is closed. */
    void showAndWait(Stage window) {
        this.window = window;
        window.setMinWidth(MIN_WIDTH);
        window.setMinHeight(MIN_HEIGHT);
        window.setOnCloseRequest(event -> {
            event.consume(); // the window closes itself once the order is saved or given up
            requestCancel();
        });
        window.getScene().addEventHandler(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                event.consume();
                requestCancel();
            }
        });
        autoRefresh.setCycleCount(Animation.INDEFINITE);
        autoRefresh.play();
        window.showAndWait();
        autoRefresh.stop();
    }

    /** The order saved in the window, for the list to select it; null when none was saved. */
    Long savedOrderId() {
        return savedOrderId;
    }

    /** What became of the order, for the list's message; null when nothing did. */
    String closingMessage() {
        return closingMessage;
    }

    @FXML
    private void onSave() {
        long orderId = order.id();
        CustomerData customer = customer();
        setBusy(true);
        UiTasks.run(() -> orderService.save(orderId, customer), saved -> {
            savedOrderId = saved.id();
            closingMessage = "Zapisano zamówienie " + saved.number() + " na kwotę " + Labels.money(saved.totalAmount())
                    + " zł. Rezerwacja do " + Labels.dateTime(saved.reservedUntil()) + ".";
            close();
        }, this::customerFailed);
    }

    @FXML
    private void onCancel() {
        requestCancel();
    }

    private void add(Product product) {
        String typed = typedQuantities.getOrDefault(product.id(), "");
        int quantity;
        try {
            quantity = typed.isBlank() ? 1 : Inputs.integer(typed, "Ilość");
        } catch (ValidationException e) {
            Dialogs.showWarning(e.getMessage());
            return;
        }
        if (order == null) {
            CustomerData customer = customer();
            change(() -> orderService.start(customer, product.id(), quantity), product.id(), this::customerFailed);
        } else {
            long orderId = order.id();
            change(() -> orderService.addItem(orderId, product.id(), quantity), product.id(), this::failed);
        }
    }

    private void increase(OrderItem item) {
        long orderId = order.id();
        change(() -> orderService.addItem(orderId, item.productId(), 1), null, this::failed);
    }

    private void decrease(OrderItem item) {
        long orderId = order.id();
        change(() -> orderService.decreaseItem(orderId, item.productId()), null, this::failed);
    }

    /** The changed order is remembered at once, so a failure of the reading that follows cannot lose it. */
    private void change(Callable<Order> work, Long typedProductId, Consumer<Throwable> onError) {
        setBusy(true);
        productLoads++; // an automatic refresh started earlier would show the availability from before the change
        UiTasks.run(work, changed -> {
            order = changed;
            typedQuantities.remove(typedProductId);
            showOrder();
            loadDetails();
        }, onError);
    }

    private CustomerData customer() {
        return new CustomerData(deliveryTypeBox.getValue(), firstNameField.getText(), lastNameField.getText(),
                phoneField.getText(), shippingAddressField.getText());
    }

    /** Reads the order's lines and the current availability after a change; the window stays busy meanwhile. */
    private void loadDetails() {
        long orderId = order.id();
        productLoads++;
        UiTasks.run(() -> new Details(orderService.findItems(orderId), productService.findActive()), details -> {
            showProducts(details.products());
            itemsTable.getItems().setAll(details.items());
            setBusy(false);
        }, error -> {
            setBusy(false);
            Dialogs.showError(error);
        });
    }

    /** "Anuluj zamówienie", the window's close button and Esc: a created order is given up after a confirmation. */
    private void requestCancel() {
        if (busy) {
            return; // the running change decides what there is to give up
        }
        if (order == null) {
            close();
            return;
        }
        if (!Dialogs.confirm("Anulować zamówienie " + order.number()
                + "? Zarezerwowane produkty wrócą do puli dostępnych.")) {
            return;
        }
        Order abandoned = order;
        setBusy(true);
        UiTasks.run(() -> {
            orderService.abandon(abandoned.id());
            return abandoned;
        }, done -> {
            closingMessage = "Anulowano zamówienie " + done.number() + ". Zarezerwowane produkty wróciły do puli dostępnych.";
            close();
        }, this::failed);
    }

    /** The message may be about a field of the folded customer section, so it is unfolded. */
    private void customerFailed(Throwable error) {
        if (error instanceof ValidationException) {
            customerPane.setExpanded(true);
        }
        failed(error);
    }

    /** An order paid, cancelled or ended meanwhile cannot be changed any more, so its window closes. */
    private void failed(Throwable error) {
        setBusy(false);
        Dialogs.showError(error);
        if (error instanceof InvalidOrderStateException || error instanceof AuthorizationException) {
            close();
        } else {
            loadProducts(reloadError -> log.warn("Reloading the products of the order window failed", reloadError));
        }
    }

    private void refreshAutomatically() {
        if (!busy && !typingQuantity()) {
            loadProducts(error -> log.warn("Automatic refresh of the products in the order window failed", error));
        }
    }

    /** A changed row is drawn again and its quantity field would lose the focus, so the refresh waits for "+". */
    private boolean typingQuantity() {
        Node focused = root.getScene().getFocusOwner();
        return focused instanceof TextField field && field.getStyleClass().contains("cell-field")
                && !field.getText().isBlank();
    }

    /** Only the newest reading is shown, an older one may finish later. */
    private void loadProducts(Consumer<Throwable> onError) {
        int load = ++productLoads;
        UiTasks.run(productService::findActive, loaded -> {
            if (load == productLoads) {
                showProducts(loaded);
            }
        }, onError);
    }

    /** Replaces only the rows whose data changed, so that a quantity being typed is not disturbed. */
    private void showProducts(List<Product> loaded) {
        if (loaded.equals(products)) {
            return;
        }
        boolean sameRows = loaded.size() == products.size()
                && IntStream.range(0, loaded.size()).allMatch(i -> loaded.get(i).id() == products.get(i).id());
        if (sameRows) {
            for (int i = 0; i < loaded.size(); i++) {
                if (!loaded.get(i).equals(products.get(i))) {
                    products.set(i, loaded.get(i));
                }
            }
        } else {
            products.setAll(loaded);
        }
        activeProductIds = loaded.stream().map(Product::id).collect(Collectors.toSet());
        itemsTable.refresh(); // "+" of a line follows the availability, lines of deactivated products are marked
    }

    /** One more unit can be added while the product is active and has units available. */
    private boolean canAddOne(long productId) {
        return products.stream().anyMatch(product -> product.id() == productId && product.availableQuantity() > 0);
    }

    /**
     * A folded list gives its space to the other one; unfolded, it takes back its share from before folding, or all
     * the space when the other list is folded. While both are unfolded the split pane keeps each at its minimum
     * number of rows.
     */
    private void foldable(FoldingSection pane, FoldingSection other) {
        pane.expandedProperty().addListener((observable, wasExpanded, expanded) -> {
            if (!expanded && other.isExpanded()) {
                listsDivider = listsPane.getDividerPositions()[0];
            }
        });
        pane.setUnfoldedHeight(() -> {
            double space = listsPane.getHeight() - dividerHeight();
            if (!other.isExpanded()) {
                return space - other.foldedHeight();
            }
            double productsHeight = listsDivider * listsPane.getHeight(); // the divider is below the products
            return pane == productsPane ? productsHeight : space - productsHeight;
        });
    }

    private double dividerHeight() {
        Node divider = listsPane.lookup(".split-pane-divider");
        return divider == null ? 0 : divider.getLayoutBounds().getHeight();
    }

    private void showOrder() {
        boolean created = order != null;
        titleLabel.setText(created ? "Zamówienie " + order.number() : "Nowe zamówienie");
        reservationLabel.setText(created
                ? "Towar jest zarezerwowany do " + Labels.dateTime(order.reservedUntil()) + "."
                : "Uzupełnij dane klienta i dodawaj produkty przyciskiem „+”. "
                + "Pierwszy produkt tworzy zamówienie i rezerwuje towar na 24 godziny.");
        totalLabel.setText("Razem: " + Labels.money(created ? order.totalAmount() : BigDecimal.ZERO) + " zł");
        saveButton.setDisable(!created);
    }

    private void setBusy(boolean busy) {
        this.busy = busy;
        root.setDisable(busy);
    }

    private void close() {
        autoRefresh.stop();
        window.close();
    }

    private record Details(List<OrderItem> items, List<Product> products) {
    }

    /** Quantity of a line between "−", which takes one unit off and is always active, and "+", which adds one. */
    private final class StepperCell extends TableCell<OrderItem, OrderItem> {

        private final Button minus = Tables.cellButton("−", "Odejmij sztukę, wróci do puli dostępnych");
        private final Button plus = Tables.cellButton("+", "Dodaj sztukę");
        private final Label quantity = new Label();
        private final HBox stepper = new HBox(4, minus, quantity, plus);

        StepperCell() {
            quantity.getStyleClass().add("stepper-value");
            stepper.setAlignment(Pos.CENTER_LEFT);
            minus.setOnAction(event -> decrease(getItem()));
            plus.setOnAction(event -> increase(getItem()));
        }

        @Override
        protected void updateItem(OrderItem item, boolean empty) {
            super.updateItem(item, empty);
            if (empty || item == null) {
                setGraphic(null);
                return;
            }
            quantity.setText(String.valueOf(item.quantity()));
            plus.setDisable(!canAddOne(item.productId()));
            setGraphic(stepper);
        }
    }

    /** A line of a product deactivated meanwhile is marked: the order cannot be saved with it. */
    private final class ItemRow extends TableRow<OrderItem> {

        @Override
        protected void updateItem(OrderItem item, boolean empty) {
            super.updateItem(item, empty);
            boolean inactive = !empty && item != null && !activeProductIds.contains(item.productId());
            pseudoClassStateChanged(INACTIVE, inactive);
            setTooltip(inactive ? new Tooltip("Produkt został dezaktywowany. Odejmij go z zamówienia przyciskiem „−”.")
                    : null);
        }
    }
}
