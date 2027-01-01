package run.halo.app.theme;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.zip.ZipInputStream;
import lombok.extern.slf4j.Slf4j;
import run.halo.app.exception.BadRequestException;
import run.halo.app.exception.ServiceException;
import run.halo.app.exception.ThemePropertyMissingException;
import run.halo.app.handler.theme.config.support.ThemeProperty;
import run.halo.app.model.support.HaloConst;
import run.halo.app.utils.FileUtils;
import run.halo.app.utils.HttpSecurityUtils;

/**
 * Zip theme fetcher.
 *
 * @author johnniang
 */
@Slf4j
public class ZipThemeFetcher implements ThemeFetcher {

    private static final int MAX_REDIRECTS = 5;

    private static final long MAX_ZIP_BYTES = 200L * 1024 * 1024;

    private final HttpClient httpClient;

    public ZipThemeFetcher() {
        this.httpClient = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(Duration.ofSeconds(30))
            .build();
    }

    @Override
    public boolean support(Object source) {
        if (source instanceof String) {
            return ((String) source).endsWith(".zip");
        }
        return false;
    }

    @Override
    public ThemeProperty fetch(Object source) {
        final var themeZipLink = source.toString();
        URI currentUri = HttpSecurityUtils.validateRemoteUrl(themeZipLink);

        try {
            HttpResponse<InputStream> response = null;
            for (int redirectCount = 0; redirectCount <= MAX_REDIRECTS; redirectCount++) {
                final var request = HttpRequest.newBuilder()
                    .uri(currentUri)
                    .timeout(Duration.ofMinutes(2))
                    .header("User-Agent", "Halo/" + HaloConst.HALO_VERSION)
                    .GET()
                    .build();
                response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
                int status = response.statusCode();
                if (status >= 300 && status < 400) {
                    String location = response.headers().firstValue("Location").orElse(null);
                    closeQuietly(response.body());
                    if (location == null || location.trim().isEmpty()) {
                        throw new BadRequestException(
                            "Redirect response is missing Location header");
                    }
                    if (redirectCount == MAX_REDIRECTS) {
                        throw new BadRequestException("Too many redirects while fetching theme");
                    }
                    currentUri = HttpSecurityUtils.validateRemoteUrl(
                        currentUri.resolve(location.trim()).toString());
                    continue;
                }
                break;
            }
            if (response == null) {
                throw new ServiceException("Failed to fetch theme: " + themeZipLink);
            }
            int status = response.statusCode();
            if (status < 200 || status >= 300) {
                closeQuietly(response.body());
                throw new ServiceException("Failed to fetch theme: " + themeZipLink
                    + ", status: " + status);
            }

            // request from remote
            log.info("Fetching theme from {}", themeZipLink);
            try (InputStream inputStream = response.body();
                 var zipInputStream = new ZipInputStream(
                     new BoundedInputStream(inputStream, MAX_ZIP_BYTES))) {
                var tempDirectory = FileUtils.createTempDirectory();
                log.info("Unzipping theme {} to {}", themeZipLink, tempDirectory);
                FileUtils.unzip(zipInputStream, tempDirectory);

                // resolve theme property
                return ThemePropertyScanner.INSTANCE.fetchThemeProperty(tempDirectory)
                    .orElseThrow(() -> new ThemePropertyMissingException(
                        "主题配置文件缺失，请确认后重试。"));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ServiceException("主题获取被中断，请重试。", e);
        } catch (IOException e) {
            throw new ServiceException("主题获取失败，请重试。", e);
        }
    }

    private static void closeQuietly(InputStream inputStream) {
        if (inputStream != null) {
            try {
                inputStream.close();
            } catch (IOException ignored) {
                // Ignore close errors
            }
        }
    }

    /**
     * Limits the number of bytes read from the response stream.
     */
    private static final class BoundedInputStream extends FilterInputStream {

        private final long maxBytes;

        private long count;

        private BoundedInputStream(InputStream in, long maxBytes) {
            super(in);
            this.maxBytes = maxBytes;
        }

        @Override
        public int read() throws IOException {
            int result = super.read();
            if (result != -1) {
                increment(1);
            }
            return result;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            int result = super.read(b, off, len);
            if (result > 0) {
                increment(result);
            }
            return result;
        }

        private void increment(long bytes) throws IOException {
            count += bytes;
            if (count > maxBytes) {
                throw new IOException("Downloaded theme archive exceeds maximum allowed size");
            }
        }
    }
}
