package run.halo.app.utils;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import run.halo.app.exception.BadRequestException;

class FileUploadSecurityUtilsTest {

    private static final byte[] PNG = new byte[] {
        (byte) 0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a, 0, 0
    };

    @Test
    void shouldAllowNormalFiles() {
        assertDoesNotThrow(() -> FileUploadSecurityUtils.validate("photo.png", PNG));
        assertDoesNotThrow(() -> FileUploadSecurityUtils.validate("document.pdf",
            "%PDF-1.4 content".getBytes(StandardCharsets.UTF_8)));
        assertDoesNotThrow(() -> FileUploadSecurityUtils.validate("notes.txt",
            "hello world".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void shouldRejectActiveWebExtensions() {
        byte[] plain = "hello".getBytes(StandardCharsets.UTF_8);
        assertThrows(BadRequestException.class,
            () -> FileUploadSecurityUtils.validate("evil.html", plain));
        assertThrows(BadRequestException.class,
            () -> FileUploadSecurityUtils.validate("evil.svg", plain));
        assertThrows(BadRequestException.class,
            () -> FileUploadSecurityUtils.validate("evil.js", plain));
        assertThrows(BadRequestException.class,
            () -> FileUploadSecurityUtils.validate("shell.jsp", plain));
        assertThrows(BadRequestException.class,
            () -> FileUploadSecurityUtils.validate("archive.html.zip", plain));
    }

    @Test
    void shouldRejectPolyglotOrMismatchedContent() {
        byte[] html = "<!DOCTYPE html><html><script>alert(1)</script></html>"
            .getBytes(StandardCharsets.UTF_8);
        assertThrows(BadRequestException.class,
            () -> FileUploadSecurityUtils.validate("fake.png", html));
        assertThrows(BadRequestException.class,
            () -> FileUploadSecurityUtils.validate("fake.txt", html));
        assertThrows(BadRequestException.class,
            () -> FileUploadSecurityUtils.validate("polyglot.md", html));
        byte[] notPng = "plain text".getBytes(StandardCharsets.UTF_8);
        assertThrows(BadRequestException.class,
            () -> FileUploadSecurityUtils.validate("image.png", notPng));
    }

    @Test
    void shouldRejectInvalidNames() {
        byte[] plain = "hello".getBytes(StandardCharsets.UTF_8);
        assertThrows(BadRequestException.class,
            () -> FileUploadSecurityUtils.validate("", plain));
        assertThrows(BadRequestException.class,
            () -> FileUploadSecurityUtils.validate("..", plain));
        assertThrows(BadRequestException.class,
            () -> FileUploadSecurityUtils.validate("bad\u0000name.txt", plain));
    }
}
