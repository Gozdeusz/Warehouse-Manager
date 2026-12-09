package pl.warehousemanager.ui;

import javafx.fxml.FXML;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import pl.warehousemanager.service.OrderService;
import pl.warehousemanager.service.ProductService;

/** Orders module: the order list and the new order form in two tabs. */
public class OrdersController {

    @FXML
    private TabPane tabs;
    @FXML
    private Tab listTab;
    @FXML
    private Tab newOrderTab;

    private final OrderService orderService;
    private final ProductService productService;
    private final Navigator navigator;

    public OrdersController(OrderService orderService, ProductService productService, Navigator navigator) {
        this.orderService = orderService;
        this.productService = productService;
        this.navigator = navigator;
    }

    @FXML
    private void initialize() {
        OrderListController list = new OrderListController(orderService);
        NewOrderController newOrder = new NewOrderController(orderService, productService);
        listTab.setContent(navigator.load(View.ORDER_LIST, list));
        newOrderTab.setContent(navigator.load(View.NEW_ORDER, newOrder));
        // An opened tab shows current data: orders saved meanwhile, availability changed by them.
        tabs.getSelectionModel().selectedItemProperty().addListener((observable, previous, tab) -> {
            if (tab == listTab) {
                list.refresh();
            } else {
                newOrder.reloadProducts();
            }
        });
    }
}
