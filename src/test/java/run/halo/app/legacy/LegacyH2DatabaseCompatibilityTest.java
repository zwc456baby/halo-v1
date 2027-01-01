package run.halo.app.legacy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import run.halo.app.model.entity.User;
import run.halo.app.model.enums.PostStatus;
import run.halo.app.model.support.HaloConst;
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

    private static final Path LEGACY_DB_DIR = prepareLegacyDatabase();

    private static Path prepareLegacyDatabase() {
        try {
            Path dir = Files.createTempDirectory("halo-legacy-h2-");
            Path target = dir.resolve("halo.mv.db");
            try (InputStream in = LegacyH2DatabaseCompatibilityTest.class
                .getResourceAsStream("/legacy-h2/halo.mv.db")) {
                assertNotNull(in, "Legacy H2 fixture is missing");
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
            return dir;
        } catch (IOException e) {
            throw new IllegalStateException("Failed to prepare legacy H2 database", e);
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

    @Test
    void shouldKeepWorkingWithHalo161H2Database() {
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
    }
}
