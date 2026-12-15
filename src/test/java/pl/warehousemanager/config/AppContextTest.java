package pl.warehousemanager.config;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.assertThrows;

class AppContextTest {

    /** The login window opens without waiting for the database, so its error must not come from the start itself (E-43). */
    @Test
    void unreachableDatabaseFailsInBackground() {
        AppConfig config = new AppConfig("jdbc:mysql://localhost:1/none?connectTimeout=500", "nobody", "", false);

        try (AppContext context = AppContext.start(config)) {
            assertThrows(CompletionException.class, () -> context.database().join());
        }
    }
}
