package run.halo.app.legacy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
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
import java.sql.SQLException;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import run.halo.app.model.entity.Category;
import run.halo.app.model.entity.User;
import run.halo.app.model.enums.PostStatus;
import run.halo.app.model.support.HaloConst;
import run.halo.app.service.CategoryService;
import run.halo.app.service.OptionService;
import run.halo.app.service.PostService;
import run.halo.app.service.UserService;

/**
 * Ensures that a real Halo 1.6.1 H2 database file can be opened and used by the hardened build
 * without any manual migration.
 */
@SpringBootTest(properties = {
    "spring.jpa.hibernate.ddl-auto=update",
    "spring.flyway.enabled=false"
})
@ActiveProfiles("test")
class LegacyH2DatabaseCompatibilityTest {

    private static final String LARGE_CONTENT = buildLargeContent();

    private static final Path LEGACY_DB_DIR = prepareLegacyDatabase();

    private static String buildLargeContent() {
        StringBuilder builder = new StringBuilder(30000);
        builder.append("<h2>Large migrated content</h2>\n");
        for (int i = 0; i < 1200; i++) {
            builder.append("<p>第 ").append(i).append(" 段：Spring Boot 3 迁移测试 -> ")
                .append("quoted \"text\" & special chars</p>\n");
        }
        return builder.toString();
    }

    private static Path prepareLegacyDatabase() {
        try {
            Path dir = Files.createTempDirectory("halo-legacy-h2-");
            Path target = dir.resolve("halo.mv.db");
            try (InputStream in = LegacyH2DatabaseCompatibilityTest.class
                .getResourceAsStream("/legacy-h2/halo.mv.db")) {
                assertNotNull(in, "Legacy H2 fixture is missing");
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
            injectLargeLobContent(dir);
            return dir;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to prepare legacy H2 database", e);
        }
    }

    private static void injectLargeLobContent(Path dir) throws Exception {
        Path legacyJar = Files.createTempFile("halo-test-legacy-h2-", ".jar");
        try {
            try (InputStream in = LegacyH2DatabaseCompatibilityTest.class
                .getResourceAsStream("/migration/legacy-h2-1.4.199.jar")) {
                assertNotNull(in, "Bundled legacy H2 jar is missing");
                Files.copy(in, legacyJar, StandardCopyOption.REPLACE_EXISTING);
            }
            try (URLClassLoader loader = new URLClassLoader(
                new URL[] {legacyJar.toUri().toURL()}, ClassLoader.getPlatformClassLoader())) {
                Class<?> driverClass = loader.loadClass("org.h2.Driver");
                Constructor<?> constructor = driverClass.getDeclaredConstructor();
                constructor.setAccessible(true);
                Driver driver = (Driver) constructor.newInstance();
                Properties properties = new Properties();
                properties.setProperty("user", "admin");
                properties.setProperty("password", "123456");
                String dbPath = dir.resolve("halo").toAbsolutePath().toString()
                    .replace('\\', '/');
                try (Connection connection = driver.connect(
                    "jdbc:h2:file:" + dbPath + ";IFEXISTS=TRUE", properties);
                     PreparedStatement statement = connection.prepareStatement(
                         "UPDATE contents SET content = ?, original_content = ? "
                             + "WHERE post_id = 1")) {
                    statement.setString(1, LARGE_CONTENT);
                    statement.setString(2, LARGE_CONTENT);
                    assertEquals(1, statement.executeUpdate());
                }
            }
        } finally {
            Files.deleteIfExists(legacyJar);
        }
    }

    @DynamicPropertySource
    static void legacyDatabaseProperties(DynamicPropertyRegistry registry) {
        String dbPath = LEGACY_DB_DIR.resolve("halo").toAbsolutePath().toString()
            .replace('\\', '/');
        String workDir = LEGACY_DB_DIR.resolve("work").toAbsolutePath().toString()
            .replace('\\', '/') + "/";
        registry.add("spring.datasource.url", () -> "jdbc:h2:file:" + dbPath);
        registry.add("spring.datasource.username", () -> "admin");
        registry.add("spring.datasource.password", () -> "123456");
        registry.add("halo.work-dir", () -> workDir);
    }

    @Autowired
    OptionService optionService;

    @Autowired
    UserService userService;

    @Autowired
    PostService postService;

    @Autowired
    CategoryService categoryService;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    void shouldKeepWorkingWithHalo161H2Database() throws SQLException {
        Boolean installed = optionService
            .getByPropertyOrDefault(run.halo.app.model.properties.PrimaryProperties.IS_INSTALLED,
                Boolean.class, false);
        assertTrue(installed);

        User user = userService.getCurrentUser().orElse(null);
        assertNotNull(user);
        assertEquals("admin", user.getUsername());
        assertEquals("admin@example.com", user.getEmail());

        assertTrue(postService.countByStatus(PostStatus.PUBLISHED) > 0);
        assertNotNull(postService.getBySlug("hello-halo"));
        assertTrue(HaloConst.DATABASE_PRODUCT_NAME.contains("H2 2."),
            "Unexpected database product: " + HaloConst.DATABASE_PRODUCT_NAME);
        assertTrue(Files.exists(LEGACY_DB_DIR.resolve("halo.mv.db")),
            "Migrated H2 2.x database file should exist");
        assertTrue(Files.exists(LEGACY_DB_DIR.resolve("halo.mv.db.halo161.bak")),
            "Original H2 1.4 database backup should be kept");

        String migratedContent = jdbcTemplate.queryForObject(
            "SELECT content FROM contents WHERE post_id = 1", String.class);
        assertEquals(LARGE_CONTENT, migratedContent,
            "Large CLOB content must be migrated without corruption");

        Category category = new Category();
        category.setName("Migration Test Category");
        category.setSlug("migration-test-category");
        category.setThumbnail("");
        Category created = categoryService.create(category);
        assertNotNull(created.getId());
        assertTrue(created.getId() > 0,
            "Inserting new rows after migration must not reuse existing identifiers");
    }
}
