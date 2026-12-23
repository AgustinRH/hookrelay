package me.agustinrh.hookrelay.security;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Locale;
import me.agustinrh.hookrelay.api.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import me.agustinrh.hookrelay.config.HookRelayProperties;

@Component
public class SsrfGuard {

    private final HookRelayProperties properties;

    public SsrfGuard(HookRelayProperties properties) {
        this.properties = properties;
    }

    public URI validate(String rawUrl) {
        URI uri;
        try {
            uri = URI.create(rawUrl);
        } catch (IllegalArgumentException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_url", "Endpoint URL is not a valid URI");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_url", "Endpoint URL must use http or https");
        }
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_url", "Endpoint URL must include a host");
        }
        if (uri.getUserInfo() != null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_url", "Endpoint URL must not include credentials");
        }
        if (!properties.getSsrf().isAllowPrivate()) {
            assertPublicHost(uri.getHost());
        }
        return uri;
    }

    public void assertPublicHost(String host) {
        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(host);
        } catch (UnknownHostException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "unresolvable_host", "Endpoint host could not be resolved");
        }
        for (InetAddress address : addresses) {
            if (isBlocked(address)) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "ssrf_blocked",
                        "Endpoint host resolves to a private, loopback, or link-local address");
            }
        }
    }

    static boolean isBlocked(InetAddress address) {
        return address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()
                || isUniqueLocalIpv6(address)
                || isMetadata(address);
    }

    private static boolean isUniqueLocalIpv6(InetAddress address) {
        byte[] bytes = address.getAddress();
        return bytes.length == 16 && (bytes[0] & 0xfe) == 0xfc;
    }

    private static boolean isMetadata(InetAddress address) {
        return "169.254.169.254".equals(address.getHostAddress());
    }
}
