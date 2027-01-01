package run.halo.app.migration;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;

class LegacyH2DatabaseMigratorLobTest {

    @TempDir
    Path tempDir;

    @Test
    void shouldMigrateLargeClobAndBlobData() throws Exception {
        String clob = buildLargeClob();
        byte[] blob = buildLargeBlob();

        Path legacyJar = tempDir.resolve("legacy-h2.jar");
        try (InputStream in = LegacyH2DatabaseMigratorLobTest.class
            .getResourceAsStream("/migration/legacy-h2-1.4.199.jar")) {
            assertNotNull(in, "Bundled legacy H2 jar is missing");
            Files.copy(in, legacyJar, StandardCopyOption.REPLACE_EXISTING);
        }

        String dbPath = tempDir.resolve("lobdb").toAbsolutePath().toString()
            .replace('\\', '/');
        try (URLClassLoader loader = new URLClassLoader(
            new URL[] {legacyJar.toUri().toURL()}, ClassLoader.getPlatformClassLoader())) {
            Class<?> driverClass = loader.loadClass("org.h2.Driver");
            Constructor<?> constructor = driverClass.getDeclaredConstructor();
            constructor.setAccessible(true);
            Driver driver = (Driver) constructor.newInstance();
            Properties properties = new Properties();
            properties.setProperty("user", "sa");
            properties.setProperty("password", "");
            try (Connection connection = driver.connect("jdbc:h2:file:" + dbPath, properties);
                 Statement statement = connection.createStatement()) {
                statement.execute("CREATE TABLE LOB_TEST("
                    + "ID INT PRIMARY KEY, CLOB_VALUE CLOB, BLOB_VALUE BLOB)");
                try (PreparedStatement insert = connection.prepareStatement(
                    "INSERT INTO LOB_TEST VALUES(?, ?, ?)")) {
                    insert.setInt(1, 1);
                    insert.setString(2, clob);
                    insert.setBytes(3, blob);
                    assertEquals(1, insert.executeUpdate());
                }
                Path exportFile = tempDir.resolve("raw-legacy.sql");
                statement.execute("SCRIPT TO '"
                    + exportFile.toAbsolutePath().toString().replace('\\', '/')
                        .replace("'", "''")
                    + "' CHARSET 'UTF-8'");
                String rawScript = Files.readString(exportFile);
                assertTrue(rawScript.contains("SYSTEM_LOB_STREAM"),
                    "Fixture must actually exercise H2 1.4 SYSTEM_LOB_STREAM export");
                assertTrue(rawScript.contains("CREATE PRIMARY KEY SYSTEM_LOB_STREAM_PRIMARY_KEY"));
            }
        }

        MockEnvironment environment = new MockEnvironment();
        environment.setProperty("spring.datasource.url", "jdbc:h2:file:" + dbPath);
        environment.setProperty("spring.datasource.username", "sa");
        environment.setProperty("spring.datasource.password", "");
        LegacyH2DatabaseMigrator migrator = new LegacyH2DatabaseMigrator();
        migrator.setEnvironment(environment);
        migrator.postProcessBeanFactory(null);

        assertTrue(Files.exists(tempDir.resolve("lobdb.mv.db")));
        assertTrue(Files.exists(tempDir.resolve("lobdb.mv.db.halo161.bak")));

        try (Connection connection = java.sql.DriverManager.getConnection(
            "jdbc:h2:file:" + dbPath, "sa", "")) {
            try (Statement statement = connection.createStatement();
                 ResultSet resultSet = statement.executeQuery(
                     "SELECT CLOB_VALUE, BLOB_VALUE FROM LOB_TEST WHERE ID = 1")) {
                assertTrue(resultSet.next());
                assertEquals(clob, resultSet.getString(1));
                assertArrayEquals(blob, resultSet.getBytes(2));
            }
        }
    }

    private static String buildLargeClob() {
        StringBuilder builder = new StringBuilder(50000);
        for (int i = 0; i < 1000; i++) {
            builder.append("第 ").append(i).append(" 行：large CLOB content -> \"quoted\" & ")
                .append("special chars\n");
        }
        return builder.toString();
    }

    private static byte[] buildLargeBlob() {
        byte[] bytes = new byte[50000];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) (i * 31 + (i / 7));
        }
        return bytes;
    }
}
