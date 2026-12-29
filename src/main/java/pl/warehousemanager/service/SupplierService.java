package pl.warehousemanager.service;

import pl.warehousemanager.exception.ValidationException;
import pl.warehousemanager.model.Supplier;
import pl.warehousemanager.model.SupplierData;
import pl.warehousemanager.repository.SupplierRepository;
import pl.warehousemanager.repository.TransactionRunner;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.regex.Pattern;

/** Suppliers: administrators manage them, every user picks an active one for a delivery. */
public class SupplierService {

    private static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");
    private static final String NAME_TAKEN = "Dostawca o tej nazwie już istnieje.";

    private final TransactionRunner transactions;
    private final SupplierRepository suppliers;
    private final SessionContext session;

    public SupplierService(TransactionRunner transactions, SupplierRepository suppliers, SessionContext session) {
        this.transactions = transactions;
        this.suppliers = suppliers;
        this.session = session;
    }

    /** All suppliers, inactive ones too. */
    public List<Supplier> findAll() {
        session.requireAdmin();
        return transactions.inTransaction(suppliers::findAll);
    }

    /** Active suppliers, to order a delivery from. */
    public List<Supplier> findActive() {
        session.requireUser();
        return transactions.inTransaction(suppliers::findAll).stream().filter(Supplier::active).toList();
    }

    /** Adds a supplier with a unique name. */
    public Supplier add(SupplierData data) {
        session.requireAdmin();
        SupplierData valid = validate(data);
        return Validation.translateDuplicate(() -> transactions.inTransaction(connection -> {
            if (suppliers.existsByName(connection, valid.name(), 0)) {
                throw new ValidationException(NAME_TAKEN);
            }
            long id = suppliers.insert(connection, valid);
            return find(connection, id);
        }), NAME_TAKEN);
    }

    /** Saves a supplier's details. */
    public Supplier update(long id, SupplierData data) {
        session.requireAdmin();
        SupplierData valid = validate(data);
        return Validation.translateDuplicate(() -> transactions.inTransaction(connection -> {
            find(connection, id);
            if (suppliers.existsByName(connection, valid.name(), id)) {
                throw new ValidationException(NAME_TAKEN);
            }
            suppliers.update(connection, id, valid);
            return find(connection, id);
        }), NAME_TAKEN);
    }

    /** Activates or deactivates a supplier. */
    public Supplier setActive(long id, boolean active) {
        session.requireAdmin();
        return transactions.inTransaction(connection -> {
            find(connection, id);
            suppliers.updateActive(connection, id, active);
            return find(connection, id);
        });
    }

    private Supplier find(Connection connection, long id) throws SQLException {
        return suppliers.findById(connection, id)
                .orElseThrow(() -> new ValidationException("Nie znaleziono dostawcy. Odśwież listę."));
    }

    private static SupplierData validate(SupplierData data) {
        String name = Validation.required(data.name(), 150, "Nazwa");
        String phone = Phones.optional(data.phone());
        String email = Validation.optional(data.email(), 150, "E-mail");
        if (email != null && !EMAIL.matcher(email).matches()) {
            throw new ValidationException("Podaj poprawny adres e-mail, np. biuro@firma.pl.");
        }
        String address = Validation.optional(data.address(), 255, "Adres");
        return new SupplierData(name, phone, email, address);
    }
}
