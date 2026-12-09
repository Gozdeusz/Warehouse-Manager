package pl.warehousemanager.service;

import pl.warehousemanager.exception.ValidationException;
import pl.warehousemanager.model.DeliveryLine;
import pl.warehousemanager.model.MovementType;
import pl.warehousemanager.model.Supplier;
import pl.warehousemanager.model.User;
import pl.warehousemanager.repository.DeliveryRepository;
import pl.warehousemanager.repository.ProductRepository;
import pl.warehousemanager.repository.StockMovementRepository;
import pl.warehousemanager.repository.SupplierRepository;
import pl.warehousemanager.repository.TransactionRunner;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Receiving goods (REQ 3.3, TECHNICAL_DESIGN 3 "Przyjęcie dostawy"): one transaction for the whole delivery. */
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

    /** Saves the delivery, increases the stock and records DELIVERY movements; returns the delivery number. */
    public String receive(Long supplierId, List<DeliveryLine> lines) {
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
                throw new ValidationException("Co najmniej jeden produkt jest nieaktywny lub nie istnieje. Odśwież listę.");
            }
            long deliveryId = deliveries.insert(connection, supplier.id(), user.id());
            String number = deliveryNumber(deliveryId);
            deliveries.updateNumber(connection, deliveryId, number);
            for (DeliveryLine line : sortedLines) {
                deliveries.insertItem(connection, deliveryId, line);
                products.increaseStock(connection, line.productId(), line.quantity());
                movements.insert(connection, line.productId(), MovementType.DELIVERY, line.quantity(), number, user.id());
            }
            return number;
        });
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
            if (line.quantity() <= 0) {
                throw new ValidationException("Ilość w każdej pozycji musi być większa od zera.");
            }
            if (line.unitPurchasePrice() != null) {
                Validation.requirePrice(line.unitPurchasePrice(), "Cena zakupu");
            }
            if (!productIds.add(line.productId())) {
                throw new ValidationException("Produkt może wystąpić tylko raz w jednej dostawie.");
            }
        }
        return productIds;
    }
}
