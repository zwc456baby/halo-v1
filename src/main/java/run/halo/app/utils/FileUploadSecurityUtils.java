package run.halo.app.utils;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import run.halo.app.exception.BadRequestException;

/**
 * Validates uploaded attachment files to prevent stored XSS and dangerous file uploads.
 *
 * @author Halo
 */
public final class FileUploadSecurityUtils {

    private static final Set<String> BLOCKED_EXTENSIONS = new HashSet<>(Arrays.asList(
        // Active web content that could be rendered by a browser from the upload directory.
        "html", "htm", "xhtml", "xht", "shtml", "shtm", "mhtml", "mht", "svg", "svgz",
        "xml", "xsl", "xslt", "js", "mjs", "cjs", "jsp", "jspx", "jspf", "php", "phtml",
        "asp", "aspx", "cer", "htc", "swf",
        // Executables and server-side scripts.
        "exe", "dll", "com", "bat", "cmd", "msi", "scr", "ps1", "sh", "bash", "zsh",
        "jar", "class", "war", "ear"));

    private static final Set<String> IMAGE_EXTENSIONS = new HashSet<>(Arrays.asList(
        "jpg", "jpeg", "png", "gif", "bmp", "webp", "ico"));

    private FileUploadSecurityUtils() {
    }

    /**
     * Validates original filename and content of an uploaded file.
     *
     * @param originalFilename original filename
     * @param bytes file bytes
     */
    public static void validate(String originalFilename, byte[] bytes) {
        if (originalFilename == null || originalFilename.trim().isEmpty()) {
            throw new BadRequestException("File name must not be blank");
        }
        if (containsControlChar(originalFilename)) {
            throw new BadRequestException("File name contains invalid characters");
        }
        String basename = FilenameUtils.getBasename(originalFilename);
        if (basename.trim().isEmpty() || ".".equals(basename) || "..".equals(basename)) {
            throw new BadRequestException("File name is invalid: " + originalFilename);
        }
        String extension = FilenameUtils.getExtension(originalFilename).toLowerCase(Locale.ROOT);
        if (!extension.isEmpty() && !extension.matches("[a-z0-9]+(\\.[a-z0-9]+)*")) {
            throw new BadRequestException("File extension is invalid: " + extension);
        }
        String nameToCheck = (basename + "." + extension).toLowerCase(Locale.ROOT);
        for (String part : nameToCheck.split("\\.")) {
            if (!part.isEmpty() && BLOCKED_EXTENSIONS.contains(part)) {
                throw new BadRequestException("File type is not allowed: " + part);
            }
        }
        if (isBlockedExtension(extension)) {
            throw new BadRequestException("File type is not allowed: " + extension);
        }
        if (bytes == null) {
            throw new BadRequestException("File content must not be null");
        }
        if (looksLikeActiveWebContent(bytes)) {
            throw new BadRequestException(
                "File content contains active web content and is not allowed");
        }
        if (IMAGE_EXTENSIONS.contains(extension) && !matchesImageMagic(extension, bytes)) {
            throw new BadRequestException(
                "File content does not match its extension: " + extension);
        }
    }

    private static boolean isBlockedExtension(String extension) {
        if (extension.isEmpty()) {
            return false;
        }
        if (BLOCKED_EXTENSIONS.contains(extension)) {
            return true;
        }
        // Compound extensions such as foo.html.txt.gz: check every dot separated segment.
        for (String part : extension.split("\\.")) {
            if (BLOCKED_EXTENSIONS.contains(part)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsControlChar(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < 0x20 || c == 0x7f) {
                return true;
            }
        }
        return false;
    }

    private static boolean looksLikeActiveWebContent(byte[] bytes) {
        int length = Math.min(bytes.length, 4096);
        String head = new String(bytes, 0, length, StandardCharsets.UTF_8)
            .replace("\uFEFF", "")
            .trim()
            .toLowerCase(Locale.ROOT);
        return head.startsWith("<!doctype html")
            || head.startsWith("<html")
            || head.startsWith("<head")
            || head.startsWith("<body")
            || head.startsWith("<script")
            || head.startsWith("<svg")
            || head.startsWith("<iframe")
            || head.startsWith("<?xml")
            || head.startsWith("<!--");
    }

    private static boolean matchesImageMagic(String extension, byte[] bytes) {
        if (bytes.length < 4) {
            return false;
        }
        if (bytes.length < 6) {
            return false;
        }
        switch (extension) {
            case "jpg":
            case "jpeg":
                return (bytes[0] & 0xff) == 0xff && (bytes[1] & 0xff) == 0xd8
                    && (bytes[2] & 0xff) == 0xff;
            case "png":
                return bytes.length >= 8
                    && (bytes[0] & 0xff) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N'
                    && bytes[3] == 'G' && bytes[4] == 0x0d && bytes[5] == 0x0a
                    && bytes[6] == 0x1a && bytes[7] == 0x0a;
            case "gif":
                return bytes[0] == 'G' && bytes[1] == 'I' && bytes[2] == 'F'
                    && bytes[3] == '8' && (bytes[4] == '7' || bytes[4] == '9') && bytes[5] == 'a';
            case "bmp":
                return bytes[0] == 'B' && bytes[1] == 'M';
            case "webp":
                return bytes.length >= 12 && bytes[0] == 'R' && bytes[1] == 'I'
                    && bytes[2] == 'F' && bytes[3] == 'F'
                    && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P';
            case "ico":
                return (bytes[0] & 0xff) == 0 && (bytes[1] & 0xff) == 0
                    && (bytes[2] & 0xff) == 1 && (bytes[3] & 0xff) == 0;
            default:
                return true;
        }
    }
}
