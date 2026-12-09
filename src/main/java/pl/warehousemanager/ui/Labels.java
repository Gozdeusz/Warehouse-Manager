package pl.warehousemanager.ui;

import javafx.util.StringConverter;
import pl.warehousemanager.model.DeliveryType;
import pl.warehousemanager.model.MovementType;
import pl.warehousemanager.model.OrderStatus;
import pl.warehousemanager.model.Product;
import pl.warehousemanager.model.Role;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.function.Function;

/** Polish texts for values shown in the interface. */
final class Labels {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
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

    static String money(BigDecimal value) {
        return value == null ? "" : String.format(POLISH, "%.2f", value);
    }

    static String delta(int value) {
        return value > 0 ? "+" + value : String.valueOf(value);
    }

    static String product(Product product) {
        return product.sku() + " — " + product.name();
    }

    static String productWithAvailability(Product product) {
        return product(product) + " (dostępne: " + product.availableQuantity() + ")";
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
