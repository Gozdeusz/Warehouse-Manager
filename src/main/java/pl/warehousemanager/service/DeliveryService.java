package pl.warehousemanager.service;

import pl.warehousemanager.exception.ValidationException;
import pl.warehousemanager.model.Delivery;
import pl.warehousemanager.model.DeliveryFilter;
import pl.warehousemanager.model.DeliveryItem;
import pl.warehousemanager.model.DeliveryLine;
import pl.warehousemanager.model.DeliveryStatus;
import pl.warehousemanager.model.MovementType;
import pl.warehousemanager.model.ReceivedQuantity;
import pl.warehousemanager.model.Supplier;
import pl.warehousemanager.model.User;
import pl.warehousemanager.repository.DeliveryRepository;
import pl.warehousemanager.repository.DeliveryRepository.LockedDelivery;
import pl.warehousemanager.repository.ProductRepository;
import pl.warehousemanager.repository.StockMovementRepository;
import pl.warehousemanager.repository.SupplierRepository;
import pl.warehousemanager.repository.TransactionRunner;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Deliveries: goods are ordered from a supplier and received later, after counting what
 * arrived; the receipt changes the stock in one transaction. Deliveries can be listed with their items.
 */
public class DeliveryService {

    private final TransactionRunner transactions;
    private final SupplierRepository suppliers;
    private final ProductRepository products;
    private final DeliveryRepository deliveries;
    private final StockMovementRepository movements;
    private final SessionContext session;

    public DeliveryService(TransactionRunner transactions, SupplierRepository suppliers, ProductRepository products,
                           DeliveryRepository deliveries, StockMovementRepository movements, SessionContext session) {
        this.transactions = transactions;
        this.suppliers = suppliers;
        this.products = products;
        this.deliveries = deliveries;
        this.movements = movements;
        this.session = session;
    }

    /** Most units of one product in an order to the supplier. */
    public static final int MAX_QUANTITY = 1000;

    /** Saves the order to the supplier as a delivery waiting for receipt; the stock does not change. */
    public String order(Long supplierId, List<DeliveryLine> lines) {
        User user = session.requireUser();
        Set<Long> productIds = validate(supplierId, lines);
        List<DeliveryLine> sortedLines = lines.stream()
                .sorted(Comparator.comparingLong(DeliveryLine::productId))
                .toList();
        return transactions.inTransaction(connection -> {
            Supplier supplier = suppliers.findById(connection, supplierId)
                    .filter(Supplier::active)
                    .orElseThrow(() -> new ValidationException(
                            "Wybrany dostawca jest nieaktywny lub nie istnieje. Odśwież listę."));
            if (!products.lockActiveIds(connection, productIds).containsAll(productIds)) {
                throw new ValidationException(
                        "Co najmniej jeden produkt jest nieaktywny lub nie istnieje. Odśwież listę.");
            }
            long deliveryId = deliveries.insert(connection, supplier.id(), user.id());
            String number = deliveryNumber(deliveryId);
            deliveries.updateNumber(connection, deliveryId, number);
            for (DeliveryLine line : sortedLines) {
                deliveries.insertItem(connection, deliveryId, line);
            }
            return number;
        });
    }

    /**
     * Receives a delivery waiting for receipt with the counted quantities, which may be smaller than ordered: saves
     * them, increases the stock by them and records DELIVERY movements; returns the delivery number.
     */
    public String receive(long deliveryId, List<ReceivedQuantity> counted) {
        User user = session.requireUser();
        Map<Long, Integer> quantities = validate(counted);
        return transactions.inTransaction(connection -> {
            LockedDelivery delivery = deliveries.lock(connection, deliveryId)
                    .orElseThrow(() -> new ValidationException("Ta dostawa nie istnieje. Odśwież listę."));
            if (delivery.status() != DeliveryStatus.ORDERED) {
                throw new ValidationException("Ta dostawa została już przyjęta. Odśwież listę.");
            }
            List<DeliveryItem> items = deliveries.findItems(connection, deliveryId);
            checkAgainstOrder(items, quantities);
            products.lockActiveIds(connection, quantities.entrySet().stream()
                    .filter(quantity -> quantity.getValue() > 0)
                    .map(Map.Entry::getKey)
                    .collect(Collectors.toSet()));
            for (DeliveryItem item : items) {
                int quantity = quantities.get(item.productId());
                deliveries.receiveItem(connection, deliveryId, item.productId(), quantity);
                if (quantity > 0) {
                    products.increaseStock(connection, item.productId(), quantity);
                    movements.insert(connection, item.productId(), MovementType.DELIVERY, quantity, delivery.number(),
                            user.id());
                }
            }
            if (!deliveries.markReceived(connection, deliveryId, user.id())) {
                throw new ValidationException("Ta dostawa została już przyjęta. Odśwież listę.");
            }
            return delivery.number();
        });
    }

    /** Deliveries waiting for receipt first, then the received ones, newest first. */
    public List<Delivery> find(DeliveryFilter filter) {
        session.requireUser();
        if (filter.from() != null && filter.to() != null && filter.from().isAfter(filter.to())) {
            throw new ValidationException("Data „od” nie może być późniejsza niż data „do”.");
        }
        return transactions.inTransaction(connection -> deliveries.find(connection, filter));
    }

    /** Items of the delivery. */
    public List<DeliveryItem> findItems(long deliveryId) {
        session.requireUser();
        return transactions.inTransaction(connection -> deliveries.findItems(connection, deliveryId));
    }

    /** Suppliers to filter the list by: those who delivered at least once, inactive ones too. */
    public List<Supplier> findSuppliers() {
        session.requireUser();
        return transactions.inTransaction(suppliers::findWithDeliveries);
    }

    /** Also used by the order window, which reports a wrong quantity as soon as the item is added. */
    public static void checkQuantity(int quantity) {
        if (quantity <= 0 || quantity > MAX_QUANTITY) {
            throw new ValidationException("Ilość w pozycji musi wynosić od 1 do " + MAX_QUANTITY + " szt.");
        }
    }

    static String deliveryNumber(long deliveryId) {
        return String.format("PZ/%06d", deliveryId);
    }

    private static Set<Long> validate(Long supplierId, List<DeliveryLine> lines) {
        if (supplierId == null) {
            throw new ValidationException("Wybierz dostawcę.");
        }
        if (lines == null || lines.isEmpty()) {
            throw new ValidationException("Dodaj co najmniej jedną pozycję dostawy.");
        }
        Set<Long> productIds = new HashSet<>();
        for (DeliveryLine line : lines) {
            checkQuantity(line.quantity());
            if (line.unitPurchasePrice() != null) {
                Validation.requirePrice(line.unitPurchasePrice(), "Cena zakupu");
            }
            if (!productIds.add(line.productId())) {
                throw new ValidationException("Produkt może wystąpić tylko raz w jednej dostawie.");
            }
        }
        return productIds;
    }

    private static Map<Long, Integer> validate(List<ReceivedQuantity> counted) {
        if (counted == null || counted.isEmpty()) {
            throw new ValidationException("Brak pozycji do przyjęcia.");
        }
        Map<Long, Integer> quantities = new HashMap<>();
        for (ReceivedQuantity quantity : counted) {
            if (quantity.quantity() < 0) {
                throw new ValidationException("Przyjęta ilość nie może być ujemna.");
            }
            if (quantities.put(quantity.productId(), quantity.quantity()) != null) {
                throw new ValidationException("Produkt może wystąpić tylko raz w jednej dostawie.");
            }
        }
        if (quantities.values().stream().allMatch(quantity -> quantity == 0)) {
            throw new ValidationException("Nie przyjęto żadnego towaru. Wpisz, ile sztuk przyjęto.");
        }
        return quantities;
    }

    /** Every item of the delivery needs its counted quantity, at most the ordered one. */
    private static void checkAgainstOrder(List<DeliveryItem> items, Map<Long, Integer> quantities) {
        Set<Long> ordered = items.stream().map(DeliveryItem::productId).collect(Collectors.toSet());
        if (!ordered.equals(quantities.keySet())) {
            throw new ValidationException("Pozycje dostawy nie zgadzają się z zamówieniem. Odśwież listę.");
        }
        for (DeliveryItem item : items) {
            if (quantities.get(item.productId()) > item.orderedQuantity()) {
                throw new ValidationException("Przyjęta ilość produktu " + item.sku()
                        + " nie może być większa niż zamówiona (" + item.orderedQuantity() + ").");
            }
        }
    }
}
