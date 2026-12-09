package pl.warehousemanager.service;

import pl.warehousemanager.exception.InsufficientStockException;
import pl.warehousemanager.exception.InvalidOrderStateException;
import pl.warehousemanager.exception.ValidationException;
import pl.warehousemanager.model.DeliveryType;
import pl.warehousemanager.model.MovementType;
import pl.warehousemanager.model.NewOrder;
import pl.warehousemanager.model.Order;
import pl.warehousemanager.model.OrderItem;
import pl.warehousemanager.model.OrderLine;
import pl.warehousemanager.model.OrderStatus;
import pl.warehousemanager.model.User;
import pl.warehousemanager.repository.OrderRepository;
import pl.warehousemanager.repository.OrderRepository.LockedOrder;
import pl.warehousemanager.repository.ProductRepository;
import pl.warehousemanager.repository.ProductRepository.LockedProduct;
import pl.warehousemanager.repository.StockMovementRepository;
import pl.warehousemanager.repository.TransactionRunner;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Orders (REQ 3.4, TECHNICAL_DESIGN 3): a new order reserves units for 24 hours, payment takes them off the stock.
 * Repeating an operation on an order that already has its result changes nothing and is not an error (DoD 5).
 */
public class OrderService {

    private static final Pattern PHONE = Pattern.compile("[0-9+()\\- ]+");
    private static final int MIN_PHONE_DIGITS = 9;

    private final TransactionRunner transactions;
    private final OrderRepository orders;
    private final ProductRepository products;
    private final StockMovementRepository movements;
    private final SessionContext session;

    public OrderService(TransactionRunner transactions, OrderRepository orders, ProductRepository products,
                        StockMovementRepository movements, SessionContext session) {
        this.transactions = transactions;
        this.orders = orders;
        this.products = products;
        this.movements = movements;
        this.session = session;
    }

    /** Ends overdue reservations first, so the list shows current statuses. A null status means all orders. */
    public List<Order> find(OrderStatus status) {
        session.requireUser();
        return transactions.inTransaction(connection -> {
            orders.expireOverdue(connection);
            return orders.find(connection, status);
        });
    }

    public List<OrderItem> findItems(long orderId) {
        session.requireUser();
        return transactions.inTransaction(connection -> orders.findItems(connection, orderId));
    }

    public Order create(NewOrder order) {
        User user = session.requireUser();
        NewOrder valid = validate(order);
        List<OrderLine> lines = valid.lines().stream()
                .sorted(Comparator.comparingLong(OrderLine::productId))
                .toList();
        List<Long> productIds = lines.stream().map(OrderLine::productId).toList();
        return transactions.inTransaction(connection -> {
            // Products are locked first, so the reservations read next include every order saved before ours.
            Map<Long, LockedProduct> locked = products.lockForOrder(connection, productIds).stream()
                    .collect(Collectors.toMap(LockedProduct::id, Function.identity()));
            Map<Long, Integer> reserved = orders.reservedQuantities(connection, productIds);
            List<OrderItem> items = new ArrayList<>();
            for (OrderLine line : lines) {
                LockedProduct product = locked.get(line.productId());
                if (product == null || !product.active()) {
                    throw new InsufficientStockException(
                            "Co najmniej jeden produkt jest nieaktywny lub nie istnieje. Odśwież listę.");
                }
                int available = product.physicalStock() - reserved.getOrDefault(product.id(), 0);
                if (line.quantity() > available) {
                    throw new InsufficientStockException(String.format(
                            "Za mało sztuk produktu %s (%s): dostępne %d, zamówiono %d.",
                            product.name(), product.sku(), Math.max(available, 0), line.quantity()));
                }
                items.add(new OrderItem(product.id(), product.sku(), product.name(), line.quantity(),
                        product.salePrice()));
            }
            long id = orders.insert(connection, valid, OrderItem.total(items), user.id());
            orders.updateNumber(connection, id, orderNumber(id));
            for (OrderItem item : items) {
                orders.insertItem(connection, id, item);
            }
            return orders.findById(connection, id).orElseThrow();
        });
    }

    /** Manual payment confirmation; returns false when the order was already paid. */
    public boolean pay(long orderId) {
        User user = session.requireUser();
        Payment payment = transactions.inTransaction(connection -> {
            LockedOrder order = lock(connection, orderId);
            if (order.status() == OrderStatus.PAID) {
                return Payment.ALREADY_PAID;
            }
            requireAllowed(order, OrderStatus.PAID);
            if (!order.reservationValid()) {
                orders.updateStatus(connection, order.id(), OrderStatus.EXPIRED);
                return Payment.EXPIRED;
            }
            List<OrderItem> items = orders.findItems(connection, order.id());
            products.lockForOrder(connection, productIds(items));
            for (OrderItem item : items) {
                if (!products.decreaseStock(connection, item.productId(), item.quantity())) {
                    throw new InsufficientStockException(String.format(
                            "Brak %d szt. produktu %s (%s) w magazynie. Płatność nie została zapisana.",
                            item.quantity(), item.productName(), item.sku()));
                }
                movements.insert(connection, item.productId(), MovementType.ORDER_OUT, -item.quantity(),
                        order.number(), user.id());
            }
            orders.updateStatus(connection, order.id(), OrderStatus.PAID);
            return Payment.PAID;
        });
        if (payment == Payment.EXPIRED) {
            // Reported only now: the EXPIRED status above is already committed.
            throw new InvalidOrderStateException(
                    "Rezerwacja wygasła, zamówienie ma teraz status „Wygasłe”. Płatność odrzucona.");
        }
        return payment == Payment.PAID;
    }

    /** Cancels a new or paid order (a paid one returns its units to stock); returns false when already cancelled. */
    public boolean cancel(long orderId) {
        User user = session.requireUser();
        return transactions.inTransaction(connection -> {
            LockedOrder order = lock(connection, orderId);
            if (order.status() == OrderStatus.CANCELLED) {
                return false;
            }
            requireAllowed(order, OrderStatus.CANCELLED);
            if (order.status() == OrderStatus.PAID) {
                List<OrderItem> items = orders.findItems(connection, order.id());
                products.lockForOrder(connection, productIds(items));
                for (OrderItem item : items) {
                    products.increaseStock(connection, item.productId(), item.quantity());
                    movements.insert(connection, item.productId(), MovementType.ORDER_CANCEL_IN, item.quantity(),
                            order.number(), user.id());
                }
            }
            orders.updateStatus(connection, order.id(), OrderStatus.CANCELLED);
            return true;
        });
    }

    /** Returns false when the order was already shipped. */
    public boolean markShipped(long orderId) {
        return changeStatus(orderId, OrderStatus.SHIPPED);
    }

    /** Returns false when the order was already completed. */
    public boolean markCompleted(long orderId) {
        return changeStatus(orderId, OrderStatus.COMPLETED);
    }

    static String orderNumber(long orderId) {
        return String.format("ZAM/%06d", orderId);
    }

    private boolean changeStatus(long orderId, OrderStatus target) {
        session.requireUser();
        return transactions.inTransaction(connection -> {
            LockedOrder order = lock(connection, orderId);
            if (order.status() == target) {
                return false;
            }
            requireAllowed(order, target);
            orders.updateStatus(connection, order.id(), target);
            return true;
        });
    }

    private LockedOrder lock(Connection connection, long orderId) throws SQLException {
        return orders.lockById(connection, orderId)
                .orElseThrow(() -> new ValidationException("Nie znaleziono zamówienia. Odśwież listę."));
    }

    private static void requireAllowed(LockedOrder order, OrderStatus target) {
        if (order.status().canChangeTo(target, order.deliveryType())) {
            return;
        }
        if (order.status() == OrderStatus.PAID && target == OrderStatus.SHIPPED) {
            throw new InvalidOrderStateException("Zamówienia z odbiorem osobistym nie wysyła się — oznacz je jako zrealizowane.");
        }
        if (order.status() == OrderStatus.PAID && target == OrderStatus.COMPLETED) {
            throw new InvalidOrderStateException("Zamówienie z wysyłką najpierw oznacz jako wysłane.");
        }
        throw new InvalidOrderStateException("Tej operacji nie można wykonać: zamówienie " + order.number()
                + " ma status „" + statusName(order.status()) + "”. Odśwież listę.");
    }

    private static String statusName(OrderStatus status) {
        return switch (status) {
            case NEW -> "Oczekuje na płatność";
            case PAID -> "Opłacone";
            case SHIPPED -> "Wysłane";
            case COMPLETED -> "Zrealizowane";
            case CANCELLED -> "Anulowane";
            case EXPIRED -> "Wygasłe";
        };
    }

    private static List<Long> productIds(List<OrderItem> items) {
        return items.stream().map(OrderItem::productId).toList();
    }

    private static NewOrder validate(NewOrder order) {
        if (order.deliveryType() == null) {
            throw new ValidationException("Wybierz sposób realizacji.");
        }
        String name = Validation.required(order.customerName(), 150, "Imię i nazwisko");
        String phone = Validation.required(order.customerPhone(), 30, "Telefon");
        if (!PHONE.matcher(phone).matches() || phone.chars().filter(Character::isDigit).count() < MIN_PHONE_DIGITS) {
            throw new ValidationException(
                    "Podaj poprawny telefon: co najmniej 9 cyfr, dozwolone też spacje, „+”, „-” i nawiasy.");
        }
        String address = order.deliveryType() == DeliveryType.SHIPPING
                ? Validation.required(order.shippingAddress(), 255, "Adres dostawy")
                : null;
        if (order.lines() == null || order.lines().isEmpty()) {
            throw new ValidationException("Dodaj co najmniej jedną pozycję zamówienia.");
        }
        Set<Long> productIds = new HashSet<>();
        for (OrderLine line : order.lines()) {
            if (line.quantity() <= 0) {
                throw new ValidationException("Ilość w każdej pozycji musi być większa od zera.");
            }
            if (!productIds.add(line.productId())) {
                throw new ValidationException("Produkt może wystąpić tylko raz w jednym zamówieniu.");
            }
        }
        return new NewOrder(order.deliveryType(), name, phone, address, List.copyOf(order.lines()));
    }

    private enum Payment {
        PAID,
        ALREADY_PAID,
        EXPIRED
    }
}
