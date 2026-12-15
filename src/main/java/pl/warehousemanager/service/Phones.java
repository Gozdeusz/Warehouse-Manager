package pl.warehousemanager.service;

import pl.warehousemanager.exception.ValidationException;

import java.util.regex.Pattern;

/**
 * Phone numbers of customers and suppliers (E-37). A Polish company, so 9 digits are typed without the prefix and saved
 * as "+48 600 100 200"; a prefix typed anyway (+48, 48 or 0048) is accepted.
 */
public final class Phones {

    private static final Pattern ALLOWED = Pattern.compile("[0-9+()\\- ]+");
    private static final int DIGITS = 9;

    private Phones() {
    }

    /** The 9 digits after the prefix, e.g. to find a number typed without it. */
    public static String withoutPrefix(String phone) {
        String digits = phone == null ? "" : phone.replaceAll("\\D", "");
        if (digits.length() == DIGITS + 2 && digits.startsWith("48")) {
            return digits.substring(2);
        }
        if (digits.length() == DIGITS + 4 && digits.startsWith("0048")) {
            return digits.substring(4);
        }
        return digits;
    }

    /** A saved number as "600 100 200", for a field shown next to the fixed prefix; empty for none. */
    public static String local(String phone) {
        String digits = withoutPrefix(phone);
        return digits.length() == DIGITS ? grouped(digits) : phone == null ? "" : phone;
    }

    static String required(String value) {
        return normalize(Validation.required(value, 30, "Telefon"));
    }

    /** Returns null for an empty value. */
    static String optional(String value) {
        String text = Validation.optional(value, 30, "Telefon");
        return text == null ? null : normalize(text);
    }

    private static String normalize(String text) {
        if (!ALLOWED.matcher(text).matches() || withoutPrefix(text).length() != DIGITS) {
            throw new ValidationException("Podaj telefon: 9 cyfr bez prefiksu, „+48” zostanie dodane automatycznie.");
        }
        return "+48 " + grouped(withoutPrefix(text));
    }

    private static String grouped(String digits) {
        return digits.substring(0, 3) + " " + digits.substring(3, 6) + " " + digits.substring(6);
    }
}
