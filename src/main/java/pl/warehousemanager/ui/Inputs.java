package pl.warehousemanager.ui;

import pl.warehousemanager.exception.ValidationException;

import java.math.BigDecimal;

/** Turns text typed into form fields into numbers; the services check the business rules. */
final class Inputs {

    private Inputs() {
    }

    /** Accepts "12,50" and "12.50"; returns null for an empty field. */
    static BigDecimal price(String text, String field) {
        String value = text == null ? "" : text.strip().replace(" ", "").replace(" ", "").replace(',', '.');
        if (value.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(value);
        } catch (NumberFormatException e) {
            throw new ValidationException("Pole „" + field + "” musi być liczbą, np. 12,50.");
        }
    }

    static int integer(String text, String field) {
        try {
            return Integer.parseInt(text == null ? "" : text.strip());
        } catch (NumberFormatException e) {
            throw new ValidationException("Pole „" + field + "” musi być liczbą całkowitą.");
        }
    }
}
