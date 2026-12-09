package pl.warehousemanager.ui;

import org.junit.jupiter.api.Test;
import pl.warehousemanager.exception.ValidationException;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class InputsTest {

    @Test
    void priceAcceptsCommaOrDotAndSpacesBetweenDigits() {
        assertEquals(new BigDecimal("12.50"), Inputs.price("12,50", "Cena"));
        assertEquals(new BigDecimal("1250.00"), Inputs.price(" 1 250.00 ", "Cena"));
        assertEquals(new BigDecimal("1250.00"), Inputs.price("1 250,00", "Cena"));
    }

    @Test
    void emptyPriceIsNull() {
        assertNull(Inputs.price("  ", "Cena"));
        assertNull(Inputs.price(null, "Cena"));
    }

    @Test
    void priceRejectsText() {
        assertThrows(ValidationException.class, () -> Inputs.price("12 zł", "Cena"));
        assertThrows(ValidationException.class, () -> Inputs.price("1,250.00", "Cena"));
    }

    @Test
    void integerAcceptsOnlyWholeNumbers() {
        assertEquals(15, Inputs.integer(" 15 ", "Ilość"));
        assertThrows(ValidationException.class, () -> Inputs.integer("2.5", "Ilość"));
        assertThrows(ValidationException.class, () -> Inputs.integer("", "Ilość"));
        assertThrows(ValidationException.class, () -> Inputs.integer(null, "Ilość"));
    }
}
