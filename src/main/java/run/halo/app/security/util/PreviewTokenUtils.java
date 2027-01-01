package run.halo.app.security.util;

import java.util.concurrent.TimeUnit;
import org.springframework.util.Assert;
import run.halo.app.cache.AbstractStringCacheStore;
import run.halo.app.exception.ForbiddenException;

/**
 * Bind content preview tokens to the exact resource type and id they were issued for.
 *
 * @author Halo
 */
public final class PreviewTokenUtils {

    private static final String CACHE_PREFIX = "halo.preview.token.";

    public static final String TYPE_POST = "post";
    public static final String TYPE_SHEET = "sheet";

    private static final long EXPIRATION_MINUTES = 10;

    private PreviewTokenUtils() {
    }

    public static String cacheKey(String type, Integer resourceId, String token) {
        Assert.hasText(type, "Token type must not be blank");
        Assert.notNull(resourceId, "Resource id must not be null");
        Assert.hasText(token, "Token must not be blank");
        return CACHE_PREFIX + type + "." + resourceId + "." + token;
    }

    public static void store(AbstractStringCacheStore cacheStore, String type, Integer resourceId,
        String token) {
        cacheStore.putAny(cacheKey(type, resourceId, token), token,
            EXPIRATION_MINUTES, TimeUnit.MINUTES);
    }

    public static void validate(AbstractStringCacheStore cacheStore, String type,
        Integer resourceId, String token) {
        if (token == null || token.trim().isEmpty()) {
            throw new ForbiddenException("Invalid preview token");
        }
        boolean matched = cacheStore.getAny(cacheKey(type, resourceId, token), String.class)
            .filter(cached -> token.equals(cached))
            .isPresent();
        if (!matched) {
            throw new ForbiddenException("Invalid or expired preview token");
        }
    }
}
