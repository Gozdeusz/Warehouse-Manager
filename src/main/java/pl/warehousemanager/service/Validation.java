package pl.warehousemanager.service;

import pl.warehousemanager.exception.DataAccessException;
import pl.warehousemanager.exception.ValidationException;

import java.math.BigDecimal;
import java.util.function.Supplier;

/** Shared input checks; messages name the form field so the user knows what to fix. */
final class Validation {

    private static final BigDecimal MAX_PRICE = new BigDecimal("99999999.99");

    private Validation() {
    }

    static String required(String value, int maxLength, String field) {
        String text = value == null ? "" : value.strip();
        if (text.isEmpty()) {
            throw new ValidationException("Pole „" + field + "” jest wymagane.");
        }
        return checkLength(text, maxLength, field);
    }

    /** Returns null for an empty value. */
    static String optional(String value, int maxLength, String field) {
        String text = value == null ? "" : value.strip();
        return text.isEmpty() ? null : checkLength(text, maxLength, field);
    }

    static void requirePrice(BigDecimal price, String field) {
        if (price == null) {
            throw new ValidationException("Pole „" + field + "” jest wymagane.");
        }
        if (price.signum() <= 0) {
            throw new ValidationException("Pole „" + field + "” musi być większe od zera.");
        }
        if (price.stripTrailingZeros().scale() > 2) {
            throw new ValidationException("Pole „" + field + "” może mieć najwyżej 2 miejsca po przecinku.");
        }
        if (price.compareTo(MAX_PRICE) > 0) {
            throw new ValidationException("Pole „" + field + "” ma za dużą wartość.");
        }
    }

    /** Turns a UNIQUE violation (e.g. two users saving the same name at once) into a message for the user. */
    static <T> T translateDuplicate(Supplier<T> operation, String message) {
        try {
            return operation.get();
        } catch (DataAccessException e) {
            if (e.isDuplicateKey()) {
                throw new ValidationException(message);
            }
            throw e;
        }
    }

    private static String checkLength(String text, int maxLength, String field) {
        if (text.length() > maxLength) {
            throw new ValidationException("Pole „" + field + "” może mieć najwyżej " + maxLength + " znaków.");
        }
        return text;
    }
}
