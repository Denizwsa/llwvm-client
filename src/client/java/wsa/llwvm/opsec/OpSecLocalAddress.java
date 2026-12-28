package wsa.llwvm.opsec;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;

/** Tracks current server address and detects local/private URL hosts. */
public final class OpSecLocalAddress {
    private OpSecLocalAddress() {}

    public static volatile String serverAddress;

    public static boolean isLocalAddress(String host) throws UnknownHostException {
        if (host == null || host.isEmpty()) return false;
        String bare = host;
        if (bare.startsWith("[") && bare.endsWith("]")) {
            bare = bare.substring(1, bare.length() - 1);
        }
        for (InetAddress address : InetAddress.getAllByName(bare)) {
            if (address.isAnyLocalAddress()
                    || address.isLoopbackAddress()
                    || address.isSiteLocalAddress()
                    || address.isLinkLocalAddress()) {
                return true;
            }
        }
        return false;
    }

    public static boolean shouldBlockPackUrl(String url) {
        if (url == null || url.isBlank()) return false;
        try {
            URI uri = URI.create(url);
            String scheme = uri.getScheme();
            if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
                return false; // vanilla rejects non-http URLs itself
            }
            String host = uri.getHost();
            if (host == null) return false;
            boolean serverLocal;
            try {
                serverLocal = isLocalAddress(serverAddress);
            } catch (UnknownHostException e) {
                serverLocal = false;
            }
            if (serverLocal) return false;
            try {
                return isLocalAddress(host);
            } catch (UnknownHostException e) {
                return false;
            }
        } catch (Exception e) {
            return false;
        }
    }
}
