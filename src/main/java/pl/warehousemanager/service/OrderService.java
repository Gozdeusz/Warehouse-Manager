package pl.warehousemanager.service;

import pl.warehousemanager.exception.AuthorizationException;
import pl.warehousemanager.exception.InsufficientStockException;
import pl.warehousemanager.exception.InvalidOrderStateException;
import pl.warehousemanager.exception.ValidationException;
import pl.warehousemanager.model.CustomerData;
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
import java.util.stream.Collectors;

/**
 * Orders: a new order reserves units for 24 hours, payment takes them off the stock.
 * In the order window the first "+" creates the order and every next one adds units to it, so they are reserved at
 * once. Repeating an operation on an order that already has its result changes nothing and is not an error (DoD 5).
 */
public class OrderService {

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

    /** Newest first; a null status means all orders. */
    public List<Order> find(OrderStatus status) {
        return findNewest(status, Integer.MAX_VALUE);
    }

    /** At most {@code limit} orders. Overdue reservations are ended first, so the statuses are current. */
    public List<Order> findNewest(OrderStatus status, int limit) {
        session.requireUser();
        return transactions.inTransaction(connection -> {
            orders.expireOverdue(connection);
            return orders.find(connection, status, limit);
        });
    }

    /** Items of the order. */
    public List<OrderItem> findItems(long orderId) {
        session.requireUser();
        return transactions.inTransaction(connection -> orders.findItems(connection, orderId));
    }

    /** Saves a complete order at once and reserves its units for 24 hours; returns it with its number. */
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
                    throw notEnough(product, available, line.quantity());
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

    /** First "+" of the order window: creates the order with the customer's details and its first product. */
    public Order start(CustomerData customer, long productId, int quantity) {
        session.requireUser();
        CustomerData valid = validateCustomer(customer);
        return create(new NewOrder(valid.deliveryType(), valid.fullName(), valid.phone(), valid.shippingAddress(),
                List.of(new OrderLine(productId, quantity))));
    }

    /** Adds units of a product to an order of the current user that awaits payment; they are reserved at once. */
    public Order addItem(long orderId, long productId, int quantity) {
        User user = session.requireUser();
        if (quantity <= 0) {
            throw new ValidationException("Ilość musi być większa od zera.");
        }
        return transactions.inTransaction(connection -> {
            lockEditable(connection, orderId, user);
            // The product is locked after the order, so the reservations read next are current.
            LockedProduct product = products.lockForOrder(connection, List.of(productId)).stream()
                    .filter(LockedProduct::active)
                    .findFirst()
                    .orElseThrow(() -> new InsufficientStockException(
                            "Produkt jest nieaktywny lub nie istnieje. Odśwież listę."));
            int available = product.physicalStock()
                    - orders.reservedQuantities(connection, List.of(productId)).getOrDefault(productId, 0);
            if (quantity > available) {
                throw notEnough(product, available, quantity);
            }
            if (!orders.changeItemQuantity(connection, orderId, productId, quantity)) {
                orders.insertItem(connection, orderId,
                        new OrderItem(product.id(), product.sku(), product.name(), quantity, product.salePrice()));
            }
            orders.updateTotal(connection, orderId);
            return orders.findById(connection, orderId).orElseThrow();
        });
    }

    /**
     * Takes one unit of a product off such an order, so it becomes available again; the line goes with its last unit.
     * The order's last unit stays: the order is given up with "Anuluj zamówienie".
     */
    public Order decreaseItem(long orderId, long productId) {
        User user = session.requireUser();
        return transactions.inTransaction(connection -> {
            lockEditable(connection, orderId, user);
            int quantity = orders.itemQuantity(connection, orderId, productId);
            if (quantity == 1 && orders.countItems(connection, orderId) == 1) {
                throw new ValidationException("Zamówienie musi mieć co najmniej jedną pozycję. "
                        + "Aby z niego zrezygnować, użyj „Anuluj zamówienie”.");
            }
            boolean changed = quantity > 1
                    ? orders.changeItemQuantity(connection, orderId, productId, -1)
                    : quantity == 1 && orders.deleteItem(connection, orderId, productId);
            if (changed) {
                orders.updateTotal(connection, orderId);
            }
            return orders.findById(connection, orderId).orElseThrow();
        });
    }

    /**
     * Saves such an order when its window is closed with "Zapisz": the customer's details may have changed meanwhile.
     * Its products must still be active, an administrator may have deactivated one after it was added.
     */
    public Order save(long orderId, CustomerData customer) {
        User user = session.requireUser();
        CustomerData valid = validateCustomer(customer);
        return transactions.inTransaction(connection -> {
            lockEditable(connection, orderId, user);
            List<OrderItem> items = orders.findItems(connection, orderId);
            Set<Long> active = products.lockActiveIds(connection, productIds(items));
            List<String> inactive = items.stream()
                    .filter(item -> !active.contains(item.productId()))
                    .map(item -> item.productName() + " (" + item.sku() + ")")
                    .toList();
            if (!inactive.isEmpty()) {
                throw new InsufficientStockException("Te produkty zostały dezaktywowane: " + String.join(", ", inactive)
                        + ". Usuń je z zamówienia i zapisz je ponownie.");
            }
            orders.updateCustomer(connection, orderId, valid);
            return orders.findById(connection, orderId).orElseThrow();
        });
    }

    /**
     * Gives up such an order when its window is closed without saving; its units become available again at once.
     * Unlike {@link #cancel(long)} it never cancels an order that someone has paid meanwhile.
     */
    public void abandon(long orderId) {
        User user = session.requireUser();
        transactions.inTransaction(connection -> {
            lockEditable(connection, orderId, user);
            orders.updateStatus(connection, orderId, OrderStatus.CANCELLED);
            return null;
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
            throw new InvalidOrderStateException("Rezerwacja wygasła, nie można opłacić zamówienia.");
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

    /** Lines and details may be changed only by the author of the order, and only while it awaits payment. */
    private LockedOrder lockEditable(Connection connection, long orderId, User user) throws SQLException {
        LockedOrder order = lock(connection, orderId);
        if (order.createdBy() != user.id()) {
            throw new AuthorizationException(
                    "Zamówienie " + order.number() + " może zmieniać tylko osoba, która je utworzyła.");
        }
        OrderStatus status = order.status() == OrderStatus.NEW && !order.reservationValid()
                ? OrderStatus.EXPIRED : order.status();
        if (status != OrderStatus.NEW) {
            throw new InvalidOrderStateException("Zamówienia " + order.number() + " nie można już zmieniać: ma status „"
                    + statusName(status) + "”.");
        }
        return order;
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
            throw new InvalidOrderStateException(
                    "Zamówienia z odbiorem osobistym nie wysyła się — oznacz je jako zrealizowane.");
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

    private static InsufficientStockException notEnough(LockedProduct product, int available, int quantity) {
        return new InsufficientStockException(String.format(
                "Za mało sztuk produktu %s (%s): dostępne %d, zamówiono %d.",
                product.name(), product.sku(), Math.max(available, 0), quantity));
    }

    private static List<Long> productIds(List<OrderItem> items) {
        return items.stream().map(OrderItem::productId).toList();
    }

    /** The first and the last name together fit the order's single name field of 150 characters. */
    private static CustomerData validateCustomer(CustomerData customer) {
        DeliveryType deliveryType = requireDeliveryType(customer.deliveryType());
        return new CustomerData(deliveryType, Validation.required(customer.firstName(), 50, "Imię"),
                Validation.required(customer.lastName(), 99, "Nazwisko"), Phones.required(customer.phone()),
                shippingAddress(deliveryType, customer.shippingAddress()));
    }

    private static DeliveryType requireDeliveryType(DeliveryType deliveryType) {
        if (deliveryType == null) {
            throw new ValidationException("Wybierz sposób realizacji.");
        }
        return deliveryType;
    }

    private static String shippingAddress(DeliveryType deliveryType, String address) {
        return deliveryType == DeliveryType.SHIPPING ? Validation.required(address, 255, "Adres dostawy") : null;
    }

    private static NewOrder validate(NewOrder order) {
        DeliveryType deliveryType = requireDeliveryType(order.deliveryType());
        String name = Validation.required(order.customerName(), 150, "Imię i nazwisko");
        String phone = Phones.required(order.customerPhone());
        String address = shippingAddress(deliveryType, order.shippingAddress());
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
        return new NewOrder(deliveryType, name, phone, address, List.copyOf(order.lines()));
    }

    private enum Payment {
        PAID,
        ALREADY_PAID,
        EXPIRED
    }
}
