package gg.llwvm.feature.proxy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Detects which protocol a proxy endpoint speaks (SOCKS5, HTTP CONNECT or
 * SOCKS4) by probing its handshake. Used when importing proxy lists that do
 * not name the protocol.
 */
public final class ProxyDetector {
   private static final int CONNECT_TIMEOUT_MS = 1800;
   private static final int SOCKS5_READ_MS = 700;
   private static final int HTTP_READ_MS = 1400;
   private static final int SOCKS4_READ_MS = 900;

   private ProxyDetector() {
   }

   /** Returns ProxyEntry.SOCKS5/SOCKS4/HTTP, or null when the proxy does not answer. */
   public static String detectType(ProxyEntry entry) {
      if (entry == null || !entry.isValid())
         return null;
      try (Socket probe = connect(entry)) {
         probe.getOutputStream().flush();
      } catch (IOException unreachable) {
         return null;
      }
      if (trySocks5(entry))
         return ProxyEntry.SOCKS5;
      if (tryHttp(entry))
         return ProxyEntry.HTTP;
      if (trySocks4(entry))
         return ProxyEntry.SOCKS4;
      return null;
   }

   private static Socket connect(ProxyEntry entry) throws IOException {
      Socket socket = new Socket();
      try {
         String host = entry.host == null ? "" : entry.host.trim();
         InetSocketAddress address = new InetSocketAddress(host, entry.port);
         if (address.isUnresolved())
            throw new IOException("Unknown proxy host");
         socket.connect(address, CONNECT_TIMEOUT_MS);
         socket.setTcpNoDelay(true);
         socket.setSoTimeout(CONNECT_TIMEOUT_MS);
         return socket;
      } catch (IOException error) {
         try {
            socket.close();
         } catch (IOException ignored) {
         }
         throw error;
      }
   }

   private static boolean trySocks5(ProxyEntry entry) {
      try (Socket socket = connect(entry)) {
         socket.setSoTimeout(SOCKS5_READ_MS);
         OutputStream out = socket.getOutputStream();
         InputStream in = socket.getInputStream();
         if (entry.hasAuth()) {
            out.write(new byte[]{0x05, 0x02, 0x00, 0x02});
         } else {
            out.write(new byte[]{0x05, 0x01, 0x00});
         }
         out.flush();
         byte[] reply = readFully(in, 2);
         return reply != null && (reply[0] & 0xFF) == 0x05;
      } catch (IOException error) {
         return false;
      }
   }

   private static boolean tryHttp(ProxyEntry entry) {
      try (Socket socket = connect(entry)) {
         socket.setSoTimeout(HTTP_READ_MS);
         String target = LlwvmProxies.testTarget();
         StringBuilder request = new StringBuilder();
         request.append("CONNECT ").append(target).append(" HTTP/1.1\r\n");
         request.append("Host: ").append(target).append("\r\n");
         if (entry.hasAuth()) {
            String user = entry.username == null ? "" : entry.username;
            String pass = entry.password == null ? "" : entry.password;
            String token = Base64.getEncoder().encodeToString((user + ":" + pass).getBytes(StandardCharsets.UTF_8));
            request.append("Proxy-Authorization: Basic ").append(token).append("\r\n");
         }
         request.append("\r\n");
         OutputStream out = socket.getOutputStream();
         out.write(request.toString().getBytes(StandardCharsets.ISO_8859_1));
         out.flush();
         InputStream in = socket.getInputStream();
         StringBuilder line = new StringBuilder();
         int guard = 0;
         int b;
         while (guard++ < 256 && (b = in.read()) >= 0 && b != '\n') {
            if (b != '\r')
               line.append((char) b);
         }
         return line.length() >= 5 && line.substring(0, 5).equalsIgnoreCase("HTTP/");
      } catch (IOException error) {
         return false;
      }
   }

   private static boolean trySocks4(ProxyEntry entry) {
      try (Socket socket = connect(entry)) {
         socket.setSoTimeout(SOCKS4_READ_MS);
         String target = LlwvmProxies.testTarget();
         int colon = target.lastIndexOf(':');
         String host = colon > 0 ? target.substring(0, colon) : target;
         int port = 25565;
         if (colon > 0) {
            try {
               port = Integer.parseInt(target.substring(colon + 1));
            } catch (NumberFormatException ignored) {
            }
         }
         ByteArrayOutputStream request = new ByteArrayOutputStream();
         request.write(0x04);
         request.write(0x01);
         request.write((port >> 8) & 0xFF);
         request.write(port & 0xFF);
         request.write(0x00);
         request.write(0x00);
         request.write(0x00);
         request.write(0x01);
         String user = entry.username == null ? "" : entry.username;
         request.write(user.getBytes(StandardCharsets.UTF_8));
         request.write(0x00);
         request.write(host.getBytes(StandardCharsets.UTF_8));
         request.write(0x00);
         OutputStream out = socket.getOutputStream();
         out.write(request.toByteArray());
         out.flush();
         byte[] reply = readFully(socket.getInputStream(), 8);
         if (reply == null)
            return false;
         int vn = reply[0] & 0xFF;
         int cd = reply[1] & 0xFF;
         return (vn == 0x00 || vn == 0x04) && (cd == 0x5A || cd == 0x5B);
      } catch (IOException error) {
         return false;
      }
   }

   private static byte[] readFully(InputStream in, int length) throws IOException {
      byte[] buffer = new byte[length];
      int read = 0;
      while (read < length) {
         int n = in.read(buffer, read, length - read);
         if (n < 0)
            return null;
         read += n;
      }
      return buffer;
   }
}
