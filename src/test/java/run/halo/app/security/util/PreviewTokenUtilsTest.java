package run.halo.app.security.util;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import run.halo.app.cache.InMemoryCacheStore;
import run.halo.app.exception.ForbiddenException;

class PreviewTokenUtilsTest {

    @Test
    void previewTokenShouldOnlyBeValidForItsOwnResource() {
        InMemoryCacheStore cacheStore = new InMemoryCacheStore();
        String token = "abc123";
        PreviewTokenUtils.store(cacheStore, PreviewTokenUtils.TYPE_POST, 1, token);

        assertDoesNotThrow(() -> PreviewTokenUtils.validate(cacheStore,
            PreviewTokenUtils.TYPE_POST, 1, token));
        assertThrows(ForbiddenException.class, () -> PreviewTokenUtils.validate(cacheStore,
            PreviewTokenUtils.TYPE_POST, 2, token));
        assertThrows(ForbiddenException.class, () -> PreviewTokenUtils.validate(cacheStore,
            PreviewTokenUtils.TYPE_SHEET, 1, token));
        assertThrows(ForbiddenException.class, () -> PreviewTokenUtils.validate(cacheStore,
            PreviewTokenUtils.TYPE_POST, 1, "wrong"));
    }
}
