package run.halo.app.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Locale;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import run.halo.app.config.properties.HaloProperties;

/**
 * Adds defensive security headers to responses, especially for files uploaded by users.
 *
 * @author Halo
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class SecurityHeadersFilter extends OncePerRequestFilter {

    private static final String UPLOAD_CSP =
        "sandbox; default-src 'none'; img-src 'self' data: blob:; media-src 'self' blob:; "
            + "style-src 'self' 'unsafe-inline'";

    private final String uploadPathPrefix;

    public SecurityHeadersFilter(HaloProperties haloProperties) {
        String prefix = haloProperties.getUploadUrlPrefix();
        if (prefix == null) {
            prefix = "upload";
        }
        prefix = prefix.trim();
        if (!prefix.startsWith("/")) {
            prefix = "/" + prefix;
        }
        if (!prefix.endsWith("/")) {
            prefix = prefix + "/";
        }
        this.uploadPathPrefix = prefix;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
        FilterChain filterChain) throws ServletException, IOException {
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Referrer-Policy", "strict-origin-when-cross-origin");
        String path = request.getRequestURI();
        if (path != null) {
            String contextPath = request.getContextPath();
            if (contextPath != null && !contextPath.isEmpty() && path.startsWith(contextPath)) {
                path = path.substring(contextPath.length());
            }
            if (path.toLowerCase(Locale.ROOT)
                .startsWith(uploadPathPrefix.toLowerCase(Locale.ROOT))) {
                response.setHeader("Content-Security-Policy", UPLOAD_CSP);
            }
        }
        filterChain.doFilter(request, response);
    }
}
