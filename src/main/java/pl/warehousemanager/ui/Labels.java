package pl.warehousemanager.ui;

import javafx.scene.control.ComboBox;
import javafx.scene.control.ListCell;
import javafx.util.StringConverter;
import pl.warehousemanager.model.DeliveryStatus;
import pl.warehousemanager.model.DeliveryType;
import pl.warehousemanager.model.MovementType;
import pl.warehousemanager.model.OrderStatus;
import pl.warehousemanager.model.Product;
import pl.warehousemanager.model.Role;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/** Polish texts for values shown in the interface. */
final class Labels {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final Locale POLISH = Locale.forLanguageTag("pl-PL");

    private Labels() {
    }

    static String role(Role role) {
        return switch (role) {
            case ADMIN -> "Administrator";
            case EMPLOYEE -> "Pracownik";
        };
    }

    static String movementType(MovementType type) {
        return switch (type) {
            case DELIVERY -> "Dostawa";
            case ORDER_OUT -> "Wydanie (zamówienie)";
            case ORDER_CANCEL_IN -> "Zwrot (anulowanie)";
        };
    }

    static String orderStatus(OrderStatus status) {
        return switch (status) {
            case NEW -> "Oczekuje na płatność";
            case PAID -> "Opłacone";
            case SHIPPED -> "Wysłane";
            case COMPLETED -> "Zrealizowane";
            case CANCELLED -> "Anulowane";
            case EXPIRED -> "Wygasłe";
        };
    }

    /** Short, for the delivery list; the details say what a waiting delivery waits for (E-40). */
    static String deliveryStatus(DeliveryStatus status) {
        return switch (status) {
            case ORDERED -> "Oczekuje";
            case RECEIVED -> "Przyjęta";
        };
    }

    static String deliveryType(DeliveryType type) {
        return switch (type) {
            case PICKUP -> "Odbiór osobisty";
            case SHIPPING -> "Wysyłka";
        };
    }

    static String yesNo(boolean value) {
        return value ? "Tak" : "Nie";
    }

    static String dateTime(LocalDateTime value) {
        return value == null ? "" : DATE_TIME.format(value);
    }

    static String date(LocalDateTime value) {
        return value == null ? "" : DATE.format(value);
    }

    static String money(BigDecimal value) {
        return value == null ? "" : String.format(POLISH, "%.2f", value);
    }

    static String delta(int value) {
        return value > 0 ? "+" + value : String.valueOf(value);
    }

    static String product(Product product) {
        return product.sku() + " — " + product.name();
    }

    /**
     * A filter ComboBox whose list starts with its prompt, e.g. "Wszystkie kategorie", standing for no filter (E-38):
     * the filter can be cleared in the list as well as with "Wyczyść filtry". Its items are set with
     * {@link #filterItems}.
     */
    static <T> void filter(ComboBox<T> box, Function<T, String> text) {
        box.setConverter(converter(text));
        box.setButtonCell(promptCell(box, text));
        box.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(T item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty ? null : item == null ? box.getPromptText() : text.apply(item));
            }
        });
    }

    /** Items of a filter's list, after its first choice: no filter. */
    static <T> void filterItems(ComboBox<T> box, List<? extends T> items) {
        List<T> choices = new ArrayList<>(items.size() + 1);
        choices.add(null);
        choices.addAll(items);
        box.getItems().setAll(choices);
    }

    /** Shown part of a ComboBox: brings its prompt back after the value is cleared (JavaFX leaves it blank). */
    private static <T> ListCell<T> promptCell(ComboBox<T> box, Function<T, String> text) {
        return new ListCell<>() {
            @Override
            protected void updateItem(T item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? box.getPromptText() : text.apply(item));
            }
        };
    }

    /** Converter for a read-only ComboBox: shows each item as the given text. */
    static <T> StringConverter<T> converter(Function<T, String> text) {
        return new StringConverter<>() {
            @Override
            public String toString(T item) {
                return item == null ? "" : text.apply(item);
            }

            @Override
            public T fromString(String value) {
                return null;
            }
        };
    }
}
