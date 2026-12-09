package pl.warehousemanager.config;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public record AppConfig(String dbUrl, String dbUser, String dbPassword, boolean demo) {

    public static AppConfig load(Path file) throws IOException {
        if (!Files.exists(file)) {
            throw new IllegalStateException("Missing " + file.toAbsolutePath()
                    + " - copy application.example.properties and fill in the database settings");
        }
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            properties.load(reader);
        }
        return new AppConfig(
                required(properties, "db.url", file),
                required(properties, "db.user", file),
                properties.getProperty("db.password", ""),
                Boolean.parseBoolean(properties.getProperty("app.demo", "false").strip()));
    }

    private static String required(Properties properties, String key, Path file) {
        String value = properties.getProperty(key, "").trim();
        if (value.isEmpty()) {
            throw new IllegalStateException("Missing " + key + " in " + file.toAbsolutePath());
        }
        return value;
    }

    @Override
    public String toString() {
        return "AppConfig[dbUrl=" + dbUrl + ", dbUser=" + dbUser + ", demo=" + demo + "]";
    }
}
