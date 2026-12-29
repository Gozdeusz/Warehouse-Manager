package pl.warehousemanager.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class AppConfigTest {

    @TempDir
    Path folder;

    @Test
    void readsAdminPasswordButDoesNotShowPasswords() throws IOException {
        AppConfig config = load("db.url=jdbc:mysql://localhost/shop\ndb.user=shop\ndb.password=db-secret\n"
                + "app.admin.password=admin-secret\napp.demo=true\n");

        assertEquals("admin-secret", config.adminPassword());
        assertFalse(config.toString().contains("secret"));
    }

    @Test
    void adminPasswordMayBeLeftOutOnceDatabaseHasUsers() throws IOException {
        assertEquals("", load("db.url=jdbc:mysql://localhost/shop\ndb.user=shop\n").adminPassword());
    }

    private AppConfig load(String properties) throws IOException {
        Path file = folder.resolve("application.properties");
        Files.writeString(file, properties);
        return AppConfig.load(file);
    }
}
