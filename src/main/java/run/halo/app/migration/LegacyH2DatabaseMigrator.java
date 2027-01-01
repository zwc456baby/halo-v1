package run.halo.app.migration;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;
import lombok.extern.slf4j.Slf4j;
import org.h2.tools.RunScript;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.EnvironmentAware;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Automatically migrates a Halo v1.6.1 H2 1.4.199 database file to the H2 2.x format before the
 * DataSource is created. The original file is kept as a backup next to the new database.
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class LegacyH2DatabaseMigrator implements BeanFactoryPostProcessor, EnvironmentAware {

    private static final String H2_LEGACY_JAR_RESOURCE = "/migration/legacy-h2-1.4.199.jar";

    private Environment environment;

    @Override
    public void setEnvironment(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory)
        throws BeansException {
        if (environment == null) {
            return;
        }
        String url = environment.getProperty("spring.datasource.url");
        if (!StringUtils.hasText(url)) {
            return;
        }
        url = environment.resolvePlaceholders(url);
        if (!url.startsWith("jdbc:h2:file:")) {
            return;
        }
        String pathPart = url.substring("jdbc:h2:file:".length());
        int paramIndex = pathPart.indexOf(';');
        if (paramIndex >= 0) {
            pathPart = pathPart.substring(0, paramIndex);
        }
        if (pathPart.startsWith("~")) {
            pathPart = System.getProperty("user.home") + pathPart.substring(1);
        }
        Path basePath = Paths.get(pathPart).toAbsolutePath().normalize();
        Path mvFile = Paths.get(basePath.toString() + ".mv.db");
        Path pageStoreFile = Paths.get(basePath.toString() + ".h2.db");
        boolean hadMvFile = Files.exists(mvFile);
        boolean hadPageStoreFile = Files.exists(pageStoreFile);
        if (!hadMvFile && !hadPageStoreFile) {
            return;
        }
        String username = environment.getProperty("spring.datasource.username", "sa");
        String password = environment.getProperty("spring.datasource.password", "");
        String legacyUrl = "jdbc:h2:file:" + basePath.toString().replace('\\', '/')
            + ";IFEXISTS=TRUE";
        if (!isLegacyH2Database(legacyUrl, username, password)) {
            return;
        }

        log.info("Detected Halo v1.6.1 H2 1.4 database at [{}], migrating automatically to H2 2.x",
            basePath);
        Path scriptFile = null;
        Path mvBackup = null;
        Path pageStoreBackup = null;
        try {
            scriptFile = Files.createTempFile("halo-legacy-h2-", ".sql");
            exportLegacyDatabase(legacyUrl, username, password, scriptFile);
            if (Files.exists(mvFile)) {
                mvBackup = backup(mvFile);
            }
            if (Files.exists(pageStoreFile)) {
                pageStoreBackup = backup(pageStoreFile);
            }
            importIntoNewDatabase(basePath, username, password, scriptFile);
            log.info("H2 database automatic migration completed. Old database backup: {}",
                mvBackup != null ? mvBackup : pageStoreBackup);
        } catch (Exception e) {
            // Remove the partially imported new database before restoring the original file,
            // otherwise the restore could be followed by deleting the restored database.
            if (mvBackup != null || !hadMvFile) {
                deleteQuietly(mvFile);
            }
            if (pageStoreBackup != null || !hadPageStoreFile) {
                deleteQuietly(pageStoreFile);
            }
            deleteQuietly(Paths.get(basePath.toString() + ".trace.db"));
            restore(mvFile, mvBackup);
            restore(pageStoreFile, pageStoreBackup);
            throw new IllegalStateException(
                "Failed to automatically migrate legacy H2 1.4 database at " + basePath, e);
        } finally {
            if (scriptFile != null) {
                deleteQuietly(scriptFile);
            }
        }
    }

    private boolean isLegacyH2Database(String legacyUrl, String username, String password) {
        try (LegacyH2DriverHolder holder = new LegacyH2DriverHolder()) {
            try (Connection ignored = holder.connect(legacyUrl, username, password)) {
                return true;
            } catch (SQLException e) {
                log.debug("Database at [{}] is not a legacy H2 1.4 database: {}",
                    legacyUrl, e.getMessage());
                return false;
            }
        } catch (Exception e) {
            log.warn("Unable to inspect H2 database using bundled legacy driver", e);
            return false;
        }
    }

    private void exportLegacyDatabase(String legacyUrl, String username, String password,
        Path scriptFile) throws Exception {
        try (LegacyH2DriverHolder holder = new LegacyH2DriverHolder();
             Connection connection = holder.connect(legacyUrl, username, password);
             Statement statement = connection.createStatement()) {
            String scriptPath = scriptFile.toAbsolutePath().toString().replace('\\', '/')
                .replace("'", "''");
            statement.execute("SCRIPT TO '" + scriptPath + "' CHARSET 'UTF-8'");
        }
    }

    private void importIntoNewDatabase(Path basePath, String username, String password,
        Path scriptFile) throws Exception {
        Path normalizedScript = Files.createTempFile("halo-legacy-h2-normalized-", ".sql");
        try {
            try (Reader reader = new BufferedReader(new InputStreamReader(
                     Files.newInputStream(scriptFile), StandardCharsets.UTF_8));
                 Writer writer = new OutputStreamWriter(Files.newOutputStream(normalizedScript),
                     StandardCharsets.UTF_8)) {
                LegacyH2SqlPreprocessor.normalize(reader, writer);
            }
            String newUrl = "jdbc:h2:file:" + basePath.toString().replace('\\', '/');
            try (Connection connection = java.sql.DriverManager.getConnection(newUrl, username,
                password);
                 Reader reader = new InputStreamReader(Files.newInputStream(normalizedScript),
                     StandardCharsets.UTF_8)) {
                RunScript.execute(connection, reader);
            }
        } finally {
            deleteQuietly(normalizedScript);
        }
    }

    private Path backup(Path original) throws IOException {
        Path backup = Paths.get(original.toString() + ".halo161.bak");
        if (Files.exists(backup)) {
            backup = Paths.get(original.toString() + ".halo161."
                + System.currentTimeMillis() + ".bak");
        }
        return Files.move(original, backup, StandardCopyOption.REPLACE_EXISTING);
    }

    private void restore(Path original, Path backup) {
        if (backup == null || Files.notExists(backup)) {
            return;
        }
        try {
            Files.move(backup, original, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            log.error("Failed to restore legacy H2 database backup {}", backup, e);
        }
    }

    private void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // Ignore cleanup errors
        }
    }

    /**
     * Loads the bundled H2 1.4.199 driver in an isolated classloader so it does not conflict with
     * the H2 2.x driver used by the application.
     */
    private static final class LegacyH2DriverHolder implements AutoCloseable {

        private final Path jarFile;
        private final URLClassLoader classLoader;
        private final Driver driver;

        private LegacyH2DriverHolder() throws Exception {
            try (InputStream in = LegacyH2DatabaseMigrator.class
                .getResourceAsStream(H2_LEGACY_JAR_RESOURCE)) {
                if (in == null) {
                    throw new IllegalStateException(
                        "Bundled legacy H2 driver is missing: " + H2_LEGACY_JAR_RESOURCE);
                }
                this.jarFile = Files.createTempFile("halo-legacy-h2-", ".jar");
                Files.copy(in, jarFile, StandardCopyOption.REPLACE_EXISTING);
            }
            this.classLoader = new URLClassLoader(new URL[] {jarFile.toUri().toURL()},
                ClassLoader.getPlatformClassLoader());
            try {
                Class<?> driverClass = classLoader.loadClass("org.h2.Driver");
                Constructor<?> constructor = driverClass.getDeclaredConstructor();
                constructor.setAccessible(true);
                this.driver = (Driver) constructor.newInstance();
            } catch (InvocationTargetException e) {
                throw new IllegalStateException("Failed to initialize legacy H2 driver",
                    e.getCause());
            }
        }

        private Connection connect(String url, String username, String password)
            throws SQLException {
            Properties properties = new Properties();
            properties.setProperty("user", username == null ? "" : username);
            properties.setProperty("password", password == null ? "" : password);
            return driver.connect(url, properties);
        }

        @Override
        public void close() throws Exception {
            try {
                classLoader.close();
            } finally {
                Files.deleteIfExists(jarFile);
            }
        }
    }
}
