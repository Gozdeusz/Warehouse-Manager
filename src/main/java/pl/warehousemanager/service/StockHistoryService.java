package pl.warehousemanager.service;

import pl.warehousemanager.exception.ValidationException;
import pl.warehousemanager.model.MovementFilter;
import pl.warehousemanager.model.StockMovement;
import pl.warehousemanager.repository.StockMovementRepository;
import pl.warehousemanager.repository.TransactionRunner;

import java.util.List;

/** Read-only stock history (REQ 3.5). */
public class StockHistoryService {

    private final TransactionRunner transactions;
    private final StockMovementRepository movements;
    private final SessionContext session;

    public StockHistoryService(TransactionRunner transactions, StockMovementRepository movements,
                               SessionContext session) {
        this.transactions = transactions;
        this.movements = movements;
        this.session = session;
    }

    /** Newest first. */
    public List<StockMovement> find(MovementFilter filter) {
        return findNewest(filter, Integer.MAX_VALUE);
    }

    /** At most {@code limit} movements. */
    public List<StockMovement> findNewest(MovementFilter filter, int limit) {
        session.requireUser();
        if (filter.from() != null && filter.to() != null && filter.from().isAfter(filter.to())) {
            throw new ValidationException("Data „od” nie może być późniejsza niż data „do”.");
        }
        return transactions.inTransaction(connection -> movements.find(connection, filter, limit));
    }
}
