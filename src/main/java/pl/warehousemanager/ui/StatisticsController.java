package pl.warehousemanager.ui;

import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.StackedBarChart;
import javafx.scene.chart.XYChart;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.StackPane;
import javafx.scene.text.Text;
import javafx.scene.transform.Scale;
import javafx.util.Duration;
import pl.warehousemanager.model.DailyOrders;
import pl.warehousemanager.model.DailyRevenue;
import pl.warehousemanager.model.DictionaryItem;
import pl.warehousemanager.model.DictionaryType;
import pl.warehousemanager.model.Product;
import pl.warehousemanager.service.DictionaryService;
import pl.warehousemanager.service.StatisticsService;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Statistics (REQ 3.6): stock by product, and orders and revenue per day in a chosen period. The bars grow from zero,
 * eased out, whenever a chart gets new data or its tab is opened (E-38). What is not on the screen yet waits: further
 * products are drawn as the chart is scrolled, and the period is loaded once its tab is opened (E-43).
 */
public class StatisticsController {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd.MM");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final int DEFAULT_DAYS = 30;
    private static final int MONTH = 31;
    private static final int PRODUCT_ROW = 26;
    private static final int CHART_FRAME = 90;
    private static final int PRODUCTS_AT_ONCE = 30;
    private static final Duration BAR_GROWTH = Duration.millis(700);

    @FXML
    private Tab stockTab;
    @FXML
    private Tab periodTab;
    @FXML
    private Node stockPane;
    @FXML
    private ComboBox<DictionaryItem> categoryBox;
    @FXML
    private Label stockInfoLabel;
    @FXML
    private ScrollPane stockScroll;
    @FXML
    private StackedBarChart<Number, String> stockChart;
    @FXML
    private NumberAxis stockAxis;
    @FXML
    private CategoryAxis productAxis;
    @FXML
    private Node periodPane;
    @FXML
    private DatePicker fromPicker;
    @FXML
    private DatePicker toPicker;
    @FXML
    private Label ordersInfoLabel;
    @FXML
    private StackedBarChart<String, Number> ordersChart;
    @FXML
    private CategoryAxis ordersDayAxis;
    @FXML
    private NumberAxis ordersAxis;
    @FXML
    private Label revenueInfoLabel;
    @FXML
    private BarChart<String, Number> revenueChart;
    @FXML
    private CategoryAxis revenueDayAxis;
    @FXML
    private NumberAxis revenueAxis;

    private final StatisticsService statisticsService;
    private final DictionaryService dictionaryService;
    private List<Product> stock = List.of();
    private double widthOfNames;
    private int drawnProducts;
    private boolean periodLoaded;

    public StatisticsController(StatisticsService statisticsService, DictionaryService dictionaryService) {
        this.statisticsService = statisticsService;
        this.dictionaryService = dictionaryService;
    }

    @FXML
    private void initialize() {
        Labels.filter(categoryBox, DictionaryItem::name);
        categoryBox.valueProperty().addListener((property, previous, category) -> refreshStock());
        stockScroll.vvalueProperty().addListener((property, previous, position) -> drawNeededProducts());
        stockScroll.viewportBoundsProperty().addListener((property, previous, bounds) -> drawNeededProducts());
        stockTab.setOnSelectionChanged(event -> growStock());
        periodTab.setOnSelectionChanged(event -> openPeriod());
        toPicker.setValue(LocalDate.now());
        fromPicker.setValue(LocalDate.now().minusDays(DEFAULT_DAYS - 1));
        UiTasks.run(() -> dictionaryService.findAll(DictionaryType.CATEGORY),
                categories -> Labels.filterItems(categoryBox, categories), categoryBox);
        refreshStock();
    }

    @FXML
    private void onClearCategory() {
        categoryBox.setValue(null);
    }

    @FXML
    private void onShowPeriod() {
        refreshPeriod();
    }

    private void refreshStock() {
        DictionaryItem category = categoryBox.getValue();
        Long categoryId = category == null ? null : category.id();
        UiTasks.run(() -> statisticsService.stockLevels(categoryId), this::showStock, stockPane);
    }

    private void refreshPeriod() {
        LocalDate from = fromPicker.getValue();
        LocalDate to = toPicker.getValue();
        UiTasks.run(() -> new Period(statisticsService.ordersPerDay(from, to),
                statisticsService.revenuePerDay(from, to)), this::showPeriod, periodPane);
    }

    /**
     * One bar per product, split into available and reserved units; the first product is at the top. The scale and the
     * totals cover all products, also those not drawn yet.
     */
    private void showStock(List<Product> products) {
        stock = products;
        drawnProducts = 0;
        stockChart.getData().clear();
        productAxis.getCategories().clear(); // in place: a new list leaves the old labels on the axis (JavaFX)
        stockChart.getData().setAll(List.of(series("Dostępne"), series("Zarezerwowane")));
        countAxis(stockAxis, products.stream().mapToInt(Product::physicalStock).max().orElse(0));
        productAxis.applyCss(); // the names are measured in its font
        widthOfNames = widthOfNames(products);
        stockScroll.setVvalue(0);
        drawNextProducts();
        int availableUnits = products.stream().mapToInt(Product::availableQuantity).sum();
        int reservedUnits = products.stream().mapToInt(Product::reservedQuantity).sum();
        stockInfoLabel.setText(products.isEmpty() ? "Brak aktywnych produktów w wybranej kategorii."
                : "Produkty: " + products.size() + " · sztuki: " + (availableUnits + reservedUnits)
                + " (dostępne: " + availableUnits + ", zarezerwowane: " + reservedUnits + ")");
    }

    /** Draws the next products under those on the chart; the ones on the screen stay in their places. */
    private void drawNextProducts() {
        double above = stockScroll.getVvalue() * hiddenHeight();
        List<Product> next = stock.subList(drawnProducts, Math.min(drawnProducts + PRODUCTS_AT_ONCE, stock.size()))
                .reversed(); // a vertical axis lists its categories from the bottom
        drawnProducts += next.size();
        productAxis.getCategories().addAll(0, next.stream().map(Labels::product).toList());
        List<Node> bars = new ArrayList<>();
        for (Product product : next) {
            String label = Labels.product(product);
            XYChart.Data<Number, String> available = new XYChart.Data<>(product.availableQuantity(), label);
            XYChart.Data<Number, String> reserved = new XYChart.Data<>(product.reservedQuantity(), label);
            stockChart.getData().get(0).getData().add(available);
            stockChart.getData().get(1).getData().add(reserved);
            Tooltip tooltip = new Tooltip(label + "\ndostępne: " + product.availableQuantity()
                    + ", zarezerwowane: " + product.reservedQuantity());
            Tooltip.install(available.getNode(), tooltip);
            Tooltip.install(reserved.getNode(), tooltip);
            bars.addAll(List.of(available.getNode(), reserved.getNode()));
        }
        // room for the longer names among the products not drawn yet, which would move the chart sideways; not a fixed
        // width of the axis, because JavaFX spaces the products only while it computes that width itself
        double room = widthOfNames - widthOfNames(stock.subList(0, drawnProducts));
        StackPane.setMargin(stockChart, new Insets(0, 0, 0, room));
        stockChart.setMinHeight(drawnProducts * PRODUCT_ROW + CHART_FRAME); // with many products the card scrolls
        stockScroll.setVvalue(above == 0 ? 0 : above / hiddenHeight());
        if (stockTab.isSelected()) {
            grow(stockChart, stockAxis, bars);
        }
    }

    /** Width of the longest name on the axis. */
    private double widthOfNames(List<Product> products) {
        Text name = new Text();
        name.setFont(productAxis.getTickLabelFont());
        return products.stream().mapToDouble(product -> {
            name.setText(Labels.product(product));
            return name.getLayoutBounds().getWidth();
        }).max().orElse(0);
    }

    private void drawNeededProducts() {
        if (needsMoreProducts()) {
            Platform.runLater(() -> { // not during the layout that may have called this
                while (needsMoreProducts()) {
                    drawNextProducts();
                }
            });
        }
    }

    /** Further products are drawn when less than half of the visible height is left under the visible ones. */
    private boolean needsMoreProducts() {
        double below = hiddenHeight() * (1 - stockScroll.getVvalue());
        return drawnProducts < stock.size() && below < stockScroll.getViewportBounds().getHeight() / 2;
    }

    /** Height of the chart that does not fit in the card. */
    private double hiddenHeight() {
        return Math.max(0, stockChart.getMinHeight() - stockScroll.getViewportBounds().getHeight());
    }

    /** Loads the period when its tab is opened for the first time, later only lets its bars grow again. */
    private void openPeriod() {
        if (periodTab.isSelected() && !periodLoaded) {
            refreshPeriod();
        } else {
            growPeriod();
        }
    }

    private void showPeriod(Period period) {
        periodLoaded = true;
        List<String> days = period.orders().stream().map(day -> DAY.format(day.day())).toList();
        double gap = days.size() > MONTH ? 2 : 10;

        XYChart.Series<String, Number> pickup = series("Odbiór osobisty");
        XYChart.Series<String, Number> shipping = series("Wysyłka");
        for (DailyOrders day : period.orders()) {
            pickup.getData().add(new XYChart.Data<>(DAY.format(day.day()), day.pickup()));
            shipping.getData().add(new XYChart.Data<>(DAY.format(day.day()), day.shipping()));
        }
        ordersDayAxis.getCategories().setAll(days);
        ordersChart.setCategoryGap(gap);
        ordersChart.getData().setAll(List.of(pickup, shipping));
        countAxis(ordersAxis, period.orders().stream().mapToInt(DailyOrders::total).max().orElse(0));
        for (int i = 0; i < period.orders().size(); i++) {
            DailyOrders day = period.orders().get(i);
            Tooltip tooltip = new Tooltip(DATE.format(day.day()) + "\nodbiór osobisty: " + day.pickup()
                    + ", wysyłka: " + day.shipping());
            Tooltip.install(pickup.getData().get(i).getNode(), tooltip);
            Tooltip.install(shipping.getData().get(i).getNode(), tooltip);
        }

        XYChart.Series<String, Number> revenue = series("Przychód");
        for (DailyRevenue day : period.revenue()) {
            revenue.getData().add(new XYChart.Data<>(DAY.format(day.day()), day.amount()));
        }
        BigDecimal total = period.revenue().stream().map(DailyRevenue::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        revenueDayAxis.getCategories().setAll(days);
        revenueChart.setCategoryGap(gap);
        revenueChart.getData().setAll(List.of(revenue));
        revenueAxis.setAutoRanging(total.signum() > 0); // without any revenue the axis would have no range
        if (total.signum() == 0) {
            revenueAxis.setLowerBound(0);
            revenueAxis.setUpperBound(100);
            revenueAxis.setTickUnit(20);
        }
        for (int i = 0; i < period.revenue().size(); i++) {
            DailyRevenue day = period.revenue().get(i);
            Tooltip.install(revenue.getData().get(i).getNode(),
                    new Tooltip(DATE.format(day.day()) + "\n" + Labels.money(day.amount()) + " zł"));
        }

        growPeriod();
        int pickupTotal = period.orders().stream().mapToInt(DailyOrders::pickup).sum();
        int shippingTotal = period.orders().stream().mapToInt(DailyOrders::shipping).sum();
        ordersInfoLabel.setText("razem: " + (pickupTotal + shippingTotal) + " (odbiór osobisty: " + pickupTotal
                + ", wysyłka: " + shippingTotal + ")");
        revenueInfoLabel.setText("razem: " + Labels.money(total) + " zł");
    }

    private void growStock() {
        if (stockTab.isSelected()) {
            grow(stockChart, stockAxis, bars(stockChart));
        }
    }

    private void growPeriod() {
        if (periodTab.isSelected()) {
            grow(ordersChart, ordersAxis, bars(ordersChart));
            grow(revenueChart, revenueAxis, bars(revenueChart));
        }
    }

    private static <X, Y> List<Node> bars(XYChart<X, Y> chart) {
        return chart.getData().stream().flatMap(series -> series.getData().stream())
                .map(XYChart.Data::getNode).filter(Objects::nonNull).toList();
    }

    /**
     * The bars grow from zero of the value axis, so a stack grows as a whole. The charts' own animation eases in and
     * out and moves the axis with the bars, so it stays off.
     */
    private static void grow(XYChart<?, ?> chart, NumberAxis valueAxis, List<Node> bars) {
        boolean horizontal = chart.getXAxis() == valueAxis;
        List<Scale> scales = bars.stream().map(bar -> new Scale(horizontal ? 0 : 1, horizontal ? 1 : 0)).toList();
        for (int i = 0; i < bars.size(); i++) {
            bars.get(i).getTransforms().add(scales.get(i));
        }
        Animations.play(BAR_GROWTH, growth -> {
            double zero = valueAxis.getDisplayPosition(0);
            for (int i = 0; i < bars.size(); i++) {
                Scale scale = scales.get(i);
                if (horizontal) {
                    scale.setPivotX(zero - bars.get(i).getLayoutX());
                    scale.setX(growth);
                } else {
                    scale.setPivotY(zero - bars.get(i).getLayoutY());
                    scale.setY(growth);
                }
                if (growth == 1) {
                    bars.get(i).getTransforms().remove(scale);
                }
            }
        });
    }

    /** Whole-number ticks from zero, about ten of them, ending one step above the given maximum. */
    private static void countAxis(NumberAxis axis, int max) {
        int step = Math.max(1, (int) Math.ceil(max / 10.0));
        axis.setAutoRanging(false);
        axis.setLowerBound(0);
        axis.setUpperBound((max / step + 1) * step);
        axis.setTickUnit(step);
    }

    private static <X, Y> XYChart.Series<X, Y> series(String name) {
        XYChart.Series<X, Y> series = new XYChart.Series<>();
        series.setName(name);
        return series;
    }

    private record Period(List<DailyOrders> orders, List<DailyRevenue> revenue) {
    }
}
