package pl.warehousemanager.config;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class InitialDataLoaderTest {

    @Test
    void splitsScriptIntoStatementsSkippingComments() {
        String script = """
                -- comment
                INSERT INTO a (x) VALUES (1);

                INSERT INTO b (x, y)
                VALUES ('a;b', 2),
                       ('c', 3);
                """;

        assertEquals(List.of(
                "INSERT INTO a (x) VALUES (1)",
                "INSERT INTO b (x, y)\nVALUES ('a;b', 2),\n       ('c', 3)"),
                InitialDataLoader.statements(script));
    }
}
