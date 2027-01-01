package run.halo.app.utils;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class HtmlSanitizerTest {

    @Test
    void shouldRemoveScriptsAndEventHandlers() {
        String html = "<p onclick=\"alert(1)\">hello</p><script>alert(2)</script>"
            + "<img src=\"https://example.com/a.png\" onerror=\"alert(3)\">"
            + "<a href=\"javascript:alert(4)\">link</a>"
            + "<a href=\"java&#x09;script:alert(5)\">link2</a>";
        String sanitized = HtmlSanitizer.sanitize(html);
        assertFalse(sanitized.toLowerCase().contains("<script"));
        assertFalse(sanitized.toLowerCase().contains("onclick"));
        assertFalse(sanitized.toLowerCase().contains("onerror"));
        assertFalse(sanitized.toLowerCase().contains("javascript:"));
        assertTrue(sanitized.contains("hello"));
        assertTrue(sanitized.contains("src=\"https://example.com/a.png\""));
    }

    @Test
    void shouldRemoveDangerousTagsAndAttributes() {
        String html = "<svg onload=\"alert(1)\"></svg><object data=\"x\"></object>"
            + "<iframe src=\"javascript:alert(2)\"></iframe>"
            + "<p style=\"background:url(javascript:alert(3))\">x</p>"
            + "<form action=\"https://evil.example\"><input name=\"x\"></form>";
        String sanitized = HtmlSanitizer.sanitize(html);
        assertFalse(sanitized.toLowerCase().contains("<svg"));
        assertFalse(sanitized.toLowerCase().contains("<object"));
        assertFalse(sanitized.toLowerCase().contains("<iframe"));
        assertFalse(sanitized.toLowerCase().contains("<form"));
        assertFalse(sanitized.toLowerCase().contains("javascript:"));
        assertTrue(sanitized.contains("x"));
    }

    @Test
    void shouldKeepSafeArticleMarkupAndVideoIframes() {
        String html = "<h2>Title</h2><p><a href=\"https://halo.run\">Halo</a></p>"
            + "<img src=\"https://example.com/a.png\" srcset=\"https://example.com/a-2x.png 2x\">"
            + "<iframe src=\"https://www.youtube.com/embed/abc\" allowfullscreen></iframe>"
            + "<iframe src=\"//player.bilibili.com/player.html?aid=1\"></iframe>"
            + "<img src=\"data:image/png;base64,AAAA\">";
        String sanitized = HtmlSanitizer.sanitize(html);
        assertTrue(sanitized.contains("<h2>Title</h2>"));
        assertTrue(sanitized.contains("href=\"https://halo.run\""));
        assertTrue(sanitized.contains("https://www.youtube.com/embed/abc"));
        assertTrue(sanitized.contains("//player.bilibili.com/player.html?aid=1"));
        assertTrue(sanitized.contains("data:image/png;base64,AAAA"));
        assertTrue(sanitized.contains("srcset=\"https://example.com/a-2x.png 2x\""));
    }

    @Test
    void shouldNotModifyPlainText() {
        String text = "plain text without tags";
        assertTrue(text.equals(HtmlSanitizer.sanitize(text)));
    }
}
