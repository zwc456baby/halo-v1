package run.halo.app.utils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.lang.Nullable;

/**
 * Sanitizes HTML produced from user content before it is rendered. The sanitizer keeps normal
 * article markup (links, images, tables, code blocks, video iframes) while removing active content
 * such as scripts, event handlers and javascript/data URLs.
 *
 * @author Halo
 */
public final class HtmlSanitizer {

    private static final Set<String> FORBIDDEN_TAGS = new HashSet<>(Arrays.asList(
        "script", "object", "embed", "applet", "base", "meta", "link", "frame", "frameset",
        "svg", "math", "template", "noembed", "noframes", "plaintext", "xmp"));

    private static final Set<String> URL_ATTRIBUTES = new HashSet<>(Arrays.asList(
        "href", "src", "action", "formaction", "poster", "data", "background", "cite", "longdesc",
        "usemap", "xlink:href", "srcset", "ping", "manifest", "codebase", "classid"));

    private static final Pattern CONTROL_AND_SPACE = Pattern.compile("[\\x00-\\x20\\x7f]+");

    private static final Pattern DANGEROUS_STYLE =
        Pattern.compile("expression\\s*\\(|url\\s*\\(\\s*['\"]?\\s*(javascript|vbscript|data):",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern ALLOWED_DATA_IMAGE =
        Pattern.compile("^data:image/(png|jpeg|jpg|gif|webp|bmp|ico);base64,",
            Pattern.CASE_INSENSITIVE);

    private HtmlSanitizer() {
    }

    /**
     * Sanitizes an HTML fragment.
     *
     * @param html raw HTML, may be null
     * @return sanitized HTML
     */
    @Nullable
    public static String sanitize(@Nullable String html) {
        if (html == null || html.isEmpty() || html.indexOf('<') < 0) {
            return html;
        }
        Document document = Jsoup.parseBodyFragment(html);
        document.outputSettings().prettyPrint(false);
        boolean modified = false;
        List<Element> elements = new ArrayList<>(document.body().getAllElements());
        for (Element element : elements) {
            if (element == document.body()) {
                continue;
            }
            String tag = element.tagName().toLowerCase(Locale.ROOT);
            if (FORBIDDEN_TAGS.contains(tag)) {
                element.remove();
                modified = true;
                continue;
            }
            if ("form".equals(tag)) {
                element.unwrap();
                modified = true;
                continue;
            }
            if ("iframe".equals(tag)) {
                String src = sanitizeUrlAttribute(element.attr("src"), false);
                if (src == null || !(src.startsWith("http://") || src.startsWith("https://")
                    || src.startsWith("//"))) {
                    element.remove();
                    modified = true;
                    continue;
                }
                if (!src.equals(element.attr("src"))) {
                    element.attr("src", src);
                    modified = true;
                }
            }
            for (Attribute attribute : new ArrayList<>(element.attributes().asList())) {
                String name = attribute.getKey().toLowerCase(Locale.ROOT);
                String value = attribute.getValue();
                if (name.startsWith("on") || "srcdoc".equals(name)
                    || "formaction".equals(name) || "xmlns".equals(name)) {
                    element.removeAttr(attribute.getKey());
                    modified = true;
                    continue;
                }
                if ("style".equals(name)) {
                    if (value != null && DANGEROUS_STYLE.matcher(value).find()) {
                        element.removeAttr(attribute.getKey());
                        modified = true;
                    }
                    continue;
                }
                if ("srcset".equals(name) || "ping".equals(name)) {
                    if (value != null) {
                        String normalizedValue = CONTROL_AND_SPACE.matcher(value)
                            .replaceAll("").toLowerCase(Locale.ROOT);
                        if (normalizedValue.contains("javascript:")
                            || normalizedValue.contains("vbscript:")
                            || normalizedValue.contains("data:text/html")
                            || normalizedValue.contains("data:image/svg")) {
                            element.removeAttr(attribute.getKey());
                            modified = true;
                        }
                    }
                    continue;
                }
                if (URL_ATTRIBUTES.contains(name)) {
                    boolean allowDataImage = "src".equals(name)
                        && ("img".equals(tag) || "source".equals(tag));
                    String sanitized = sanitizeUrlAttribute(value, allowDataImage);
                    if (sanitized == null) {
                        element.removeAttr(attribute.getKey());
                        modified = true;
                    } else if (!sanitized.equals(value)) {
                        element.attr(attribute.getKey(), sanitized);
                        modified = true;
                    }
                }
            }
        }
        // Keep the original markup byte-for-byte when it is already safe; this avoids changing
        // formatting/whitespace of normal Markdown output.
        return modified ? document.body().html() : html;
    }

    @Nullable
    private static String sanitizeUrlAttribute(@Nullable String value, boolean allowDataImage) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        String normalized = CONTROL_AND_SPACE.matcher(trimmed).replaceAll("")
            .toLowerCase(Locale.ROOT);
        if (normalized.startsWith("javascript:") || normalized.startsWith("vbscript:")
            || normalized.startsWith("data:text/html") || normalized.startsWith("data:image/svg")) {
            return null;
        }
        if (normalized.startsWith("data:")) {
            if (allowDataImage && ALLOWED_DATA_IMAGE.matcher(normalized).find()) {
                return trimmed;
            }
            return null;
        }
        return trimmed;
    }
}
