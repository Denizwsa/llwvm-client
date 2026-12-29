package gg.llwvm.feature.proxy;

import io.netty.handler.proxy.HttpProxyHandler;
import io.netty.handler.proxy.ProxyHandler;
import io.netty.handler.proxy.Socks4ProxyHandler;
import io.netty.handler.proxy.Socks5ProxyHandler;
import java.net.InetSocketAddress;
import java.util.Locale;
import java.util.UUID;

/** A saved proxy endpoint (SOCKS5 / SOCKS4 / HTTP CONNECT). */
public final class ProxyEntry {
   public static final String SOCKS5 = "SOCKS5";
   public static final String SOCKS4 = "SOCKS4";
   public static final String HTTP = "HTTP";

   public String id = UUID.randomUUID().toString();
   public String type = SOCKS5;
   public String host = "";
   public int port = 1080;
   public String username = "";
   public String password = "";

   public ProxyEntry() {
   }

   public ProxyEntry(String type, String host, int port, String username, String password) {
      this.type = normalizeType(type);
      this.host = host == null ? "" : host.trim();
      this.port = port;
      this.username = username == null ? "" : username;
      this.password = password == null ? "" : password;
   }

   public ProxyEntry copy() {
      ProxyEntry copy = new ProxyEntry(type, host, port, username, password);
      copy.id = id;
      return copy;
   }

   public boolean hasAuth() {
      return (username != null && !username.isEmpty()) || (password != null && !password.isEmpty());
   }

   public String label() {
      String h = host == null ? "" : host;
      if (h.contains(":") && !h.startsWith("["))
         h = "[" + h + "]";
      return h + ":" + port;
   }

   public boolean isValid() {
      return host != null && !host.isBlank() && port >= 1 && port <= 65535 && type != null && !type.isBlank();
   }

   public static String normalizeType(String raw) {
      if (raw == null)
         return SOCKS5;
      String value = raw.trim().toUpperCase(Locale.ROOT);
      return switch (value) {
         case "SOCKS4", "SOCKS4A" -> SOCKS4;
         case "HTTP", "HTTPS", "CONNECT" -> HTTP;
         case "SOCKS5", "SOCKS5H", "SOCKS" -> SOCKS5;
         default -> SOCKS5;
      };
   }

   /** Creates a fresh Netty proxy handler for one connection. */
   public ProxyHandler createHandler() {
      InetSocketAddress address = new InetSocketAddress(host == null ? "" : host.trim(), port);
      String user = username == null ? "" : username;
      String pass = password == null ? "" : password;
      boolean auth = hasAuth();
      return switch (normalizeType(type)) {
         case SOCKS4 -> auth ? new Socks4ProxyHandler(address, user) : new Socks4ProxyHandler(address);
         case HTTP -> auth ? new HttpProxyHandler(address, user, pass) : new HttpProxyHandler(address);
         default -> auth ? new Socks5ProxyHandler(address, user, pass) : new Socks5ProxyHandler(address);
      };
   }
}
