package run.halo.app.utils;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import run.halo.app.exception.BadRequestException;

class HttpSecurityUtilsTest {

    @ParameterizedTest
    @ValueSource(strings = {
        "http://127.0.0.1/theme.zip",
        "http://localhost/theme.zip",
        "http://10.0.0.1/theme.zip",
        "http://172.16.0.1/theme.zip",
        "http://192.168.1.1/theme.zip",
        "http://169.254.169.254/latest/meta-data/",
        "http://100.64.0.1/theme.zip",
        "http://198.18.0.1/theme.zip",
        "http://[::1]/theme.zip",
        "http://[fc00::1]/theme.zip",
        "http://[::ffff:127.0.0.1]/theme.zip",
        "http://[::ffff:169.254.169.254]/theme.zip",
        "file:///etc/passwd",
        "ftp://8.8.8.8/theme.zip",
        "gopher://8.8.8.8/theme.zip",
        "http:///missing-host"
    })
    void shouldRejectUnsafeUrls(String url) {
        assertThrows(BadRequestException.class, () -> HttpSecurityUtils.validateRemoteUrl(url));
    }

    @Test
    void shouldAllowPublicHttpUrls() {
        assertDoesNotThrow(() -> HttpSecurityUtils.validateRemoteUrl("https://8.8.8.8/theme.zip"));
        assertDoesNotThrow(() -> HttpSecurityUtils.validateRemoteUrl("http://1.1.1.1/theme.zip"));
        assertEquals("https://8.8.8.8/theme.zip",
            HttpSecurityUtils.validateRemoteUrl("https://8.8.8.8/theme.zip").toString());
    }

    @Test
    void shouldBlockEmbeddedIpv4Ipv6Addresses() throws UnknownHostException {
        assertTrue(HttpSecurityUtils.isBlocked(inet6(
            0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0xff, 0xff, 127, 0, 0, 1)));
        assertTrue(HttpSecurityUtils.isBlocked(inet6(
            0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 10, 0, 0, 1)));
        assertTrue(HttpSecurityUtils.isBlocked(inet6(
            0x00, 0x64, 0xff, 0x9b, 0, 0, 0, 0, 0, 0, 0, 0, 192, 168, 0, 1)));
        assertTrue(HttpSecurityUtils.isBlocked(inet6(
            0x20, 0x02, 169, 254, 169, 254, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)));
        // A public IPv6 address that merely ends with private IPv4 bytes must not be blocked.
        assertEquals(false, HttpSecurityUtils.isBlocked(inet6(
            0x20, 0x01, 0x48, 0x60, 0x48, 0x60, 0, 0, 0, 0, 0, 0, 127, 0, 0, 1)));
        assertEquals(true, HttpSecurityUtils.isBlocked(InetAddress.getByName("127.0.0.1")));
        assertEquals(false, HttpSecurityUtils.isBlocked(InetAddress.getByName("8.8.8.8")));
    }

    private static Inet6Address inet6(int... octets) throws UnknownHostException {
        byte[] bytes = new byte[16];
        for (int i = 0; i < octets.length; i++) {
            bytes[i] = (byte) octets[i];
        }
        return Inet6Address.getByAddress(null, bytes, -1);
    }
}
