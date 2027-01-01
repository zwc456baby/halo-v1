package run.halo.app.utils;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.Locale;
import run.halo.app.exception.BadRequestException;

/**
 * Utilities for validating URLs that are fetched by the server, preventing SSRF.
 *
 * @author Halo
 */
public final class HttpSecurityUtils {

    private HttpSecurityUtils() {
    }

    /**
     * Validates a remote HTTP(S) URL. The URL must use http or https and must not resolve to a
     * loopback, private, link-local, multicast, unspecified or otherwise special-use address.
     *
     * @param rawUrl raw URL string
     * @return parsed URI
     */
    public static URI validateRemoteUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) {
            throw new BadRequestException("URL must not be blank");
        }
        final URI uri;
        try {
            uri = new URI(rawUrl.trim());
        } catch (URISyntaxException e) {
            throw new BadRequestException("Invalid URL: " + rawUrl, e);
        }
        String scheme = uri.getScheme();
        if (scheme == null) {
            throw new BadRequestException("URL scheme is missing: " + rawUrl);
        }
        scheme = scheme.toLowerCase(Locale.ROOT);
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw new BadRequestException("Only http and https URLs are allowed");
        }
        String host = uri.getHost();
        if (host == null || host.trim().isEmpty()) {
            throw new BadRequestException("URL host is missing: " + rawUrl);
        }
        if (uri.getPort() == 0 || uri.getPort() > 65535) {
            throw new BadRequestException("Invalid URL port: " + uri.getPort());
        }
        validateHost(host);
        return uri;
    }

    /**
     * Validates a remote Git repository URL before cloning.
     *
     * @param rawUrl raw git URL
     * @return parsed URI
     */
    public static URI validateGitUrl(String rawUrl) {
        return validateRemoteUrl(rawUrl);
    }

    /**
     * Validates that every resolved address of the given host is public.
     *
     * @param host host name or IP literal
     */
    public static void validateHost(String host) {
        String normalizedHost = host;
        if (normalizedHost.startsWith("[") && normalizedHost.endsWith("]")) {
            normalizedHost = normalizedHost.substring(1, normalizedHost.length() - 1);
        }
        final InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(normalizedHost);
        } catch (UnknownHostException e) {
            throw new BadRequestException("Unable to resolve URL host: " + host, e);
        }
        if (addresses.length == 0) {
            throw new BadRequestException("Unable to resolve URL host: " + host);
        }
        for (InetAddress address : addresses) {
            if (isBlocked(address)) {
                throw new BadRequestException(
                    "Access to internal or special-use address is denied: " + host);
            }
        }
    }

    /**
     * Whether the given address must not be reached by server-side requests.
     *
     * @param address address to check
     * @return true if blocked
     */
    public static boolean isBlocked(InetAddress address) {
        if (address == null) {
            return true;
        }
        if (address.isAnyLocalAddress()
            || address.isLoopbackAddress()
            || address.isLinkLocalAddress()
            || address.isSiteLocalAddress()
            || address.isMulticastAddress()
            || isSpecialUseIpv4(address)
            || isUniqueLocalIpv6(address)
            || isDocumentationIpv6(address)) {
            return true;
        }
        if (address instanceof Inet6Address) {
            InetAddress embeddedIpv4 = extractEmbeddedIpv4((Inet6Address) address);
            return embeddedIpv4 != null && isBlocked(embeddedIpv4);
        }
        return false;
    }

    private static InetAddress extractEmbeddedIpv4(Inet6Address address) {
        byte[] bytes = address.getAddress();
        // IPv4-mapped IPv6 address: ::ffff:0:0/96
        if (isZero(bytes, 0, 10) && bytes[10] == (byte) 0xff && bytes[11] == (byte) 0xff) {
            return toIpv4Address(bytes, 12);
        }
        // IPv4-compatible IPv6 address: ::/96
        if (isZero(bytes, 0, 12)) {
            return toIpv4Address(bytes, 12);
        }
        // NAT64 well-known prefix: 64:ff9b::/96
        if (bytes[0] == 0x00 && bytes[1] == 0x64 && bytes[2] == (byte) 0xff
            && bytes[3] == (byte) 0x9b && isZero(bytes, 4, 8)) {
            return toIpv4Address(bytes, 12);
        }
        // 6to4 address: 2002::/16, with the IPv4 address in bits 16-47
        if (bytes[0] == 0x20 && bytes[1] == 0x02) {
            return toIpv4Address(bytes, 2);
        }
        return null;
    }

    private static Inet4Address toIpv4Address(byte[] bytes, int offset) {
        byte[] ipv4 = new byte[4];
        System.arraycopy(bytes, offset, ipv4, 0, ipv4.length);
        try {
            return (Inet4Address) InetAddress.getByAddress(ipv4);
        } catch (UnknownHostException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean isZero(byte[] bytes, int offset, int length) {
        for (int i = offset; i < offset + length; i++) {
            if (bytes[i] != 0) {
                return false;
            }
        }
        return true;
    }

    private static boolean isSpecialUseIpv4(InetAddress address) {
        if (!(address instanceof Inet4Address)) {
            return false;
        }
        byte[] bytes = address.getAddress();
        int first = Byte.toUnsignedInt(bytes[0]);
        int second = Byte.toUnsignedInt(bytes[1]);
        // 0.0.0.0/8, 100.64.0.0/10 (CGNAT), 192.0.0.0/24, 192.0.2.0/24,
        // 198.18.0.0/15, 198.51.100.0/24, 203.0.113.0/24 and 240.0.0.0/4.
        return first == 0
            || (first == 100 && second >= 64 && second <= 127)
            || (first == 192 && second == 0
                && (Byte.toUnsignedInt(bytes[2]) == 0 || Byte.toUnsignedInt(bytes[2]) == 2))
            || (first == 198 && (second == 18 || second == 19))
            || (first == 198 && second == 51 && Byte.toUnsignedInt(bytes[2]) == 100)
            || (first == 203 && second == 0 && Byte.toUnsignedInt(bytes[2]) == 113)
            || first >= 240;
    }

    private static boolean isUniqueLocalIpv6(InetAddress address) {
        if (!(address instanceof Inet6Address)) {
            return false;
        }
        return (address.getAddress()[0] & 0xfe) == 0xfc;
    }

    private static boolean isDocumentationIpv6(InetAddress address) {
        if (!(address instanceof Inet6Address)) {
            return false;
        }
        byte[] bytes = address.getAddress();
        // 2001:db8::/32
        return bytes[0] == 0x20 && bytes[1] == 0x01 && bytes[2] == 0x0d && bytes[3] == (byte) 0xb8;
    }
}
