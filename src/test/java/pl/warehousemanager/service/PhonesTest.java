package pl.warehousemanager.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import pl.warehousemanager.exception.ValidationException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** E-37: a Polish number is typed without the prefix and saved with "+48". */
class PhonesTest {

    @ParameterizedTest
    @ValueSource(strings = {"600100200", " 600 100 200 ", "600-100-200", "+48 600 100 200", "48600100200",
            "0048 600 100 200", "(+48) 600-100-200"})
    void numberIsSavedWithThePrefixWhetherOrNotItWasTyped(String typed) {
        assertEquals("+48 600 100 200", Phones.required(typed));
    }

    @ParameterizedTest
    @ValueSource(strings = {"60010020", "6001002001", "+49 600 100 200", "600 100 200 wew. 5", "telefon"})
    void numberMustHaveNineDigitsAfterThePolishPrefix(String typed) {
        ValidationException error = assertThrows(ValidationException.class, () -> Phones.required(typed));

        assertEquals("Podaj telefon: 9 cyfr bez prefiksu, „+48” zostanie dodane automatycznie.", error.getMessage());
    }

    @Test
    void emptyNumberIsRequiredOnlyWhereItMustBeGiven() {
        assertThrows(ValidationException.class, () -> Phones.required(" "));
        assertNull(Phones.optional(" "));
        assertNull(Phones.optional(null));
        assertEquals("+48 221 234 567", Phones.optional("22 123 45 67"));
    }

    @Test
    void savedNumberIsComparedAndShownWithoutThePrefix() {
        assertEquals("600100200", Phones.withoutPrefix("+48 600 100 200"));
        assertEquals("486001002", Phones.withoutPrefix("486 001 002"));
        assertEquals("600 100 200", Phones.local("+48 600 100 200"));
        assertEquals("", Phones.local(null));
    }
}
