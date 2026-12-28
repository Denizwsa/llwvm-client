package gg.llwvm.feature.proxy;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Verifies that a proxy completes its handshake and can reach the test target. */
public final class ProxyChecker {
   public enum State {
      IDLE, CHECKING, OK, FAIL
   }

   public static final class Result {
      public final State state;
      public final long latencyMs;
      public final String message;
      public final long timestamp;

      private Result(State state, long latencyMs, String message) {
         this.state = state;
         this.latencyMs = latencyMs;
         this.message = message;
         this.timestamp = System.currentTimeMillis();
      }
   }

   /** Result of a Minecraft server-list ping routed through the proxy. */
   public static final class PingResult {
      public final State state;
      public final long latencyMs;
      public final String motd;
      public final String version;
      public final int players;
      public final int maxPlayers;
      public final String message;
      public final long timestamp;

      private PingResult(State state, long latencyMs, String motd, String version,
                         int players, int maxPlayers, String message) {
         this.state = state;
         this.latencyMs = latencyMs;
         this.motd = motd == null ? "" : motd;
         this.version = version == null ? "" : version;
         this.players = players;
         this.maxPlayers = maxPlayers;
         this.message = message == null ? "" : message;
         this.timestamp = System.currentTimeMillis();
      }
   }

   private static final Result IDLE = new Result(State.IDLE, 0L, "");
   private static final Result CHECKING = new Result(State.CHECKING, 0L, "");
   private static final PingResult PING_IDLE = new PingResult(State.IDLE, 0L, "", "", 0, 0, "");
   private static final PingResult PING_CHECKING = new PingResult(State.CHECKING, 0L, "", "", 0, 0, "");
   private static final int TIMEOUT_MS = 8000;

   private static final Map<String, Result> RESULTS = new ConcurrentHashMap<>();
   private static final Map<String, PingResult> PINGS = new ConcurrentHashMap<>();
   private static final ExecutorService POOL = Executors.newCachedThreadPool(runnable -> {
      Thread thread = new Thread(runnable, "llwvm-proxy-check");
      thread.setDaemon(true);
      return thread;
   });

   private ProxyChecker() {
   }

   public static Result result(String id) {
      if (id == null)
         return IDLE;
      return RESULTS.getOrDefault(id, IDLE);
   }

   public static PingResult pingResult(String id) {
      if (id == null)
         return PING_IDLE;
      return PINGS.getOrDefault(id, PING_IDLE);
   }

   public static void clear(String id) {
      if (id != null) {
         RESULTS.remove(id);
         PINGS.remove(id);
      }
   }

   /** Runs a TCP probe and a server-list ping through the proxy on the shared pool. */
   public static void ping(ProxyEntry entry, String target) {
      if (entry == null || !entry.isValid())
         return;
      String id = entry.id;
      PingResult previous = PINGS.get(id);
      if (previous != null && previous.state == State.CHECKING
            && System.currentTimeMillis() - previous.timestamp < TIMEOUT_MS * 2L)
         return;
      ProxyEntry snapshot = entry.copy();
      String targetText = target;
      PINGS.put(id, PING_CHECKING);
      POOL.submit(() -> {
         try {
            long latency = probe(snapshot, targetText);
            RESULTS.put(id, new Result(State.OK, latency, ""));
         } catch (Throwable error) {
            RESULTS.put(id, new Result(State.FAIL, 0L, shortMessage(error)));
            PINGS.put(id, new PingResult(State.FAIL, 0L, "", "", 0, 0, shortMessage(error)));
            return;
         }
         try {
            Pings info = pingServer(snapshot, targetText);
            PINGS.put(id, new PingResult(State.OK, info.latencyMs, info.motd, info.version,
                  info.players, info.maxPlayers, ""));
         } catch (Throwable error) {
            PINGS.put(id, new PingResult(State.FAIL, 0L, "", "", 0, 0, shortMessage(error)));
         }
      });
   }

   public static void pingAll(List<ProxyEntry> entries, String target) {
      if (entries == null)
         return;
      for (ProxyEntry entry : entries)
         ping(entry, target);
   }

   public static void check(ProxyEntry entry, String target) {
      if (entry == null || !entry.isValid())
         return;
      String id = entry.id;
      Result previous = RESULTS.get(id);
      if (previous != null && previous.state == State.CHECKING
            && System.currentTimeMillis() - previous.timestamp < TIMEOUT_MS * 2L)
         return;

      ProxyEntry snapshot = entry.copy();
      String targetText = target;
      RESULTS.put(id, new Result(State.CHECKING, 0L, ""));
      POOL.submit(() -> {
         try {
            long latency = probe(snapshot, targetText);
            RESULTS.put(id, new Result(State.OK, latency, ""));
         } catch (Throwable error) {
            RESULTS.put(id, new Result(State.FAIL, 0L, shortMessage(error)));
         }
      });
   }

   public static void checkAll(List<ProxyEntry> entries, String target) {
      if (entries == null)
         return;
      for (ProxyEntry entry : entries)
         check(entry, target);
   }

   private static long probe(ProxyEntry entry, String targetText) throws IOException {
      Target target = parseTarget(targetText);
      long start = System.nanoTime();
      try (Socket ignored = connectTunnel(entry, target)) {
      }
      long elapsed = (System.nanoTime() - start) / 1_000_000L;
      return Math.max(1L, elapsed);
   }

   private static Socket connectTunnel(ProxyEntry entry, Target target) throws IOException {
      Socket socket = new Socket();
      try {
         InetSocketAddress proxyAddress = new InetSocketAddress(entry.host, entry.port);
         if (proxyAddress.isUnresolved())
            throw new IOException("Unknown proxy host");
         try {
            socket.connect(proxyAddress, TIMEOUT_MS);
         } catch (SocketTimeoutException timeout) {
            throw new IOException("Proxy timeout");
         } catch (ConnectException refused) {
            throw new IOException("Proxy unreachable");
         }
         socket.setSoTimeout(TIMEOUT_MS);
         socket.setTcpNoDelay(true);
         switch (ProxyEntry.normalizeType(entry.type)) {
            case ProxyEntry.SOCKS4 -> socks4(socket, entry, target);
            case ProxyEntry.HTTP -> httpConnect(socket, entry, target);
            default -> socks5(socket, entry, target);
         }
         return socket;
      } catch (IOException error) {
         try {
            socket.close();
         } catch (IOException ignored) {
         }
         throw error;
      }
   }

   private record Pings(long latencyMs, String motd, String version, int players, int maxPlayers) {}

   private static Pings pingServer(ProxyEntry entry, String targetText) throws IOException {
      Target target = parseTarget(targetText);
      long start = System.nanoTime();
      try (Socket socket = connectTunnel(entry, target)) {
         DataInputStream in = new DataInputStream(socket.getInputStream());
         OutputStream out = socket.getOutputStream();

         ByteArrayOutputStream handshake = new ByteArrayOutputStream();
         writeVarInt(handshake, 0x00);
         writeVarInt(handshake, 769);
         byte[] hostBytes = target.host.getBytes(StandardCharsets.UTF_8);
         writeVarInt(handshake, hostBytes.length);
         handshake.write(hostBytes);
         handshake.write((target.port >> 8) & 0xFF);
         handshake.write(target.port & 0xFF);
         writeVarInt(handshake, 1);
         writeVarInt(out, handshake.size());
         out.write(handshake.toByteArray());
         out.write(new byte[]{0x01, 0x00});
         out.flush();

         int length = readVarInt(in);
         if (length <= 0 || length > 1_048_576)
            throw new IOException("Bad status packet");
         int packetId = readVarInt(in);
         if (packetId != 0x00)
            throw new IOException("Unexpected packet");
         String json = readString(in, 1_048_576);
         long latency = Math.max(1L, (System.nanoTime() - start) / 1_000_000L);
         return parseStatus(json, latency);
      }
   }

   private static Pings parseStatus(String json, long latency) {
      try {
         JsonObject root = JsonParser.parseString(json).getAsJsonObject();
         String version = root.has("version") && root.get("version").isJsonObject()
               ? stringOr(root.getAsJsonObject("version"), "name", "") : "";
         int players = 0;
         int max = 0;
         if (root.has("players") && root.get("players").isJsonObject()) {
            JsonObject p = root.getAsJsonObject("players");
            if (p.has("online")) players = p.get("online").getAsInt();
            if (p.has("max")) max = p.get("max").getAsInt();
         }
         String motd = "";
         if (root.has("description")) {
            motd = flattenText(root.get("description"));
         }
         return new Pings(latency, motd, version, players, max);
      } catch (Exception ignored) {
         return new Pings(latency, "", "", 0, 0);
      }
   }

   private static String stringOr(JsonObject obj, String key, String fallback) {
      return obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsString() : fallback;
   }

   private static String flattenText(JsonElement element) {
      if (element == null || element.isJsonNull())
         return "";
      if (element.isJsonPrimitive())
         return element.getAsString();
      StringBuilder sb = new StringBuilder();
      if (element.isJsonObject()) {
         JsonObject obj = element.getAsJsonObject();
         if (obj.has("text")) sb.append(obj.get("text").getAsString());
         if (obj.has("extra") && obj.get("extra").isJsonArray()) {
            JsonArray extra = obj.getAsJsonArray("extra");
            for (JsonElement child : extra) sb.append(flattenText(child));
         }
      } else if (element.isJsonArray()) {
         for (JsonElement child : element.getAsJsonArray()) sb.append(flattenText(child));
      }
      return sb.toString().replaceAll("§.", "").trim();
   }

   private static void writeVarInt(OutputStream out, int value) throws IOException {
      while ((value & ~0x7F) != 0) {
         out.write((value & 0x7F) | 0x80);
         value >>>= 7;
      }
      out.write(value & 0x7F);
   }

   private static void writeVarInt(ByteArrayOutputStream out, int value) {
      while ((value & ~0x7F) != 0) {
         out.write((value & 0x7F) | 0x80);
         value >>>= 7;
      }
      out.write(value & 0x7F);
   }

   private static int readVarInt(InputStream in) throws IOException {
      int value = 0;
      int position = 0;
      while (true) {
         int current = in.read();
         if (current < 0)
            throw new EOFException("Connection closed");
         value |= (current & 0x7F) << position;
         if ((current & 0x80) == 0)
            return value;
         position += 7;
         if (position >= 35)
            throw new IOException("VarInt too big");
      }
   }

   private static String readString(InputStream in, int maxBytes) throws IOException {
      int length = readVarInt(in);
      if (length < 0 || length > maxBytes)
         throw new IOException("Bad status length");
      byte[] data = readFully(in, length);
      return new String(data, StandardCharsets.UTF_8);
   }

   private static void socks5(Socket socket, ProxyEntry entry, Target target) throws IOException {
      InputStream in = socket.getInputStream();
      OutputStream out = socket.getOutputStream();
      boolean hasAuth = entry.hasAuth();

      if (hasAuth)
         out.write(new byte[]{5, 2, 0, 2});
      else
         out.write(new byte[]{5, 1, 0});
      out.flush();

      byte[] greeting = readFully(in, 2);
      if ((greeting[0] & 0xFF) != 5)
         throw new IOException("Not a SOCKS5 proxy");
      int method = greeting[1] & 0xFF;
      if (method == 0xFF)
         throw new IOException(hasAuth ? "Auth method rejected" : "Proxy requires authentication");
      if (method == 2) {
         if (!hasAuth)
            throw new IOException("Proxy requires authentication");
         byte[] user = entry.username.getBytes(StandardCharsets.UTF_8);
         byte[] pass = entry.password == null ? new byte[0] : entry.password.getBytes(StandardCharsets.UTF_8);
         if (user.length > 255 || pass.length > 255)
            throw new IOException("Credentials too long");
         ByteArrayOutputStream auth = new ByteArrayOutputStream();
         auth.write(1);
         auth.write(user.length);
         auth.write(user);
         auth.write(pass.length);
         auth.write(pass);
         out.write(auth.toByteArray());
         out.flush();
         byte[] authReply = readFully(in, 2);
         if ((authReply[1] & 0xFF) != 0)
            throw new IOException("Authentication failed");
      } else if (method != 0) {
         throw new IOException("Unsupported auth method");
      }

      ByteArrayOutputStream request = new ByteArrayOutputStream();
      request.write(5);
      request.write(1);
      request.write(0);
      byte[] hostBytes = target.host.getBytes(StandardCharsets.UTF_8);
      byte[] ipv4 = parseIPv4(target.host);
      if (ipv4 != null) {
         request.write(1);
         request.write(ipv4);
      } else if (target.host.contains(":")) {
         InetAddress address = InetAddress.getByName(target.host);
         request.write(4);
         request.write(address.getAddress());
      } else {
         if (hostBytes.length > 255)
            throw new IOException("Target host too long");
         request.write(3);
         request.write(hostBytes.length);
         request.write(hostBytes);
      }
      request.write((target.port >> 8) & 0xFF);
      request.write(target.port & 0xFF);
      out.write(request.toByteArray());
      out.flush();

      byte[] reply = readFully(in, 4);
      if ((reply[0] & 0xFF) != 5)
         throw new IOException("Bad SOCKS5 reply");
      int status = reply[1] & 0xFF;
      if (status != 0)
         throw new IOException(socks5Error(status));
      int addressType = reply[3] & 0xFF;
      int skip;
      if (addressType == 1) {
         skip = 4;
      } else if (addressType == 4) {
         skip = 16;
      } else if (addressType == 3) {
         skip = readFully(in, 1)[0] & 0xFF;
      } else {
         throw new IOException("Bad SOCKS5 address type");
      }
      readFully(in, skip + 2);
   }

   private static void socks4(Socket socket, ProxyEntry entry, Target target) throws IOException {
      InetAddress chosen = null;
      if (!target.host.contains(":")) {
         try {
            InetAddress[] addresses = InetAddress.getAllByName(target.host);
            for (InetAddress address : addresses) {
               if (address instanceof Inet4Address) {
                  chosen = address;
                  break;
               }
            }
         } catch (UnknownHostException ignored) {
         }
      }
      boolean use4a = chosen == null;
      byte[] ip = new byte[4];
      if (use4a) {
         ip[3] = 1;
      } else {
         System.arraycopy(chosen.getAddress(), 0, ip, 0, 4);
      }

      ByteArrayOutputStream request = new ByteArrayOutputStream();
      request.write(4);
      request.write(1);
      request.write((target.port >> 8) & 0xFF);
      request.write(target.port & 0xFF);
      request.write(ip);
      String user = entry.username == null ? "" : entry.username;
      request.write(user.getBytes(StandardCharsets.UTF_8));
      request.write(0);
      if (use4a) {
         request.write(target.host.getBytes(StandardCharsets.UTF_8));
         request.write(0);
      }
      OutputStream out = socket.getOutputStream();
      out.write(request.toByteArray());
      out.flush();

      byte[] reply = readFully(socket.getInputStream(), 8);
      int status = reply[1] & 0xFF;
      if (status != 90)
         throw new IOException(socks4Error(status));
   }

   private static void httpConnect(Socket socket, ProxyEntry entry, Target target) throws IOException {
      String authority = (target.host.contains(":") ? "[" + target.host + "]" : target.host) + ":" + target.port;
      StringBuilder request = new StringBuilder();
      request.append("CONNECT ").append(authority).append(" HTTP/1.1\r\n");
      request.append("Host: ").append(authority).append("\r\n");
      if (entry.hasAuth()) {
         String token = Base64.getEncoder().encodeToString(
               (entry.username + ":" + entry.password).getBytes(StandardCharsets.UTF_8));
         request.append("Proxy-Authorization: Basic ").append(token).append("\r\n");
      }
      request.append("Proxy-Connection: Keep-Alive\r\n\r\n");
      OutputStream out = socket.getOutputStream();
      out.write(request.toString().getBytes(StandardCharsets.ISO_8859_1));
      out.flush();

      BufferedReader reader = new BufferedReader(
            new InputStreamReader(socket.getInputStream(), StandardCharsets.ISO_8859_1));
      String statusLine = reader.readLine();
      if (statusLine == null || statusLine.isBlank())
         throw new IOException("Empty proxy response");
      String[] parts = statusLine.trim().split("\\s+", 3);
      if (parts.length < 2 || !parts[0].toUpperCase(Locale.ROOT).startsWith("HTTP/"))
         throw new IOException("Bad HTTP proxy response");
      int code;
      try {
         code = Integer.parseInt(parts[1]);
      } catch (NumberFormatException error) {
         throw new IOException("Bad HTTP status");
      }
      if (code == 407)
         throw new IOException("Authentication failed");
      if (code < 200 || code >= 300)
         throw new IOException("HTTP " + code);
      for (int i = 0; i < 64; i++) {
         String line = reader.readLine();
         if (line == null || line.isEmpty())
            break;
      }
   }

   private static Target parseTarget(String value) throws IOException {
      String raw = value == null ? "" : value.trim();
      if (raw.isEmpty())
         raw = LlwvmProxies.DEFAULT_TEST_TARGET;
      String host;
      int port = 25565;
      if (raw.startsWith("[")) {
         int end = raw.indexOf(']');
         if (end < 0)
            throw new IOException("Invalid test target");
         host = raw.substring(1, end);
         if (raw.length() > end + 1 && raw.charAt(end + 1) == ':') {
            try {
               port = Integer.parseInt(raw.substring(end + 2));
            } catch (NumberFormatException error) {
               throw new IOException("Invalid test port");
            }
         }
      } else {
         int first = raw.indexOf(':');
         int last = raw.lastIndexOf(':');
         if (first == last && first > 0) {
            host = raw.substring(0, first);
            try {
               port = Integer.parseInt(raw.substring(first + 1));
            } catch (NumberFormatException error) {
               throw new IOException("Invalid test port");
            }
         } else if (first == -1) {
            host = raw;
         } else {
            host = raw;
         }
      }
      host = host.trim();
      if (host.isEmpty() || port < 1 || port > 65535)
         throw new IOException("Invalid test target");
      return new Target(host, port);
   }

   private static byte[] parseIPv4(String host) {
      String[] parts = host.split("\\.", -1);
      if (parts.length != 4)
         return null;
      byte[] out = new byte[4];
      for (int i = 0; i < 4; i++) {
         try {
            int value = Integer.parseInt(parts[i]);
            if (value < 0 || value > 255)
               return null;
            out[i] = (byte) value;
         } catch (NumberFormatException error) {
            return null;
         }
      }
      return out;
   }

   private static byte[] readFully(InputStream in, int length) throws IOException {
      byte[] buffer = new byte[length];
      int offset = 0;
      while (offset < length) {
         int read = in.read(buffer, offset, length - offset);
         if (read < 0)
            throw new EOFException("Connection closed");
         offset += read;
      }
      return buffer;
   }

   private static String socks5Error(int code) {
      return switch (code) {
         case 1 -> "Proxy failure";
         case 2 -> "Connection not allowed";
         case 3 -> "Network unreachable";
         case 4 -> "Host unreachable";
         case 5 -> "Connection refused";
         case 6 -> "TTL expired";
         case 7 -> "Command not supported";
         case 8 -> "Address type not supported";
         default -> "SOCKS5 error " + code;
      };
   }

   private static String socks4Error(int code) {
      return switch (code) {
         case 91 -> "Request rejected";
         case 92 -> "Identd required";
         case 93 -> "Identd mismatch";
         default -> "SOCKS4 error " + code;
      };
   }

   private static String shortMessage(Throwable error) {
      if (error instanceof SocketTimeoutException)
         return "Timeout";
      if (error instanceof ConnectException)
         return "Connection refused";
      if (error instanceof UnknownHostException)
         return "Unknown host";
      if (error instanceof SocketException)
         return "Network error";
      String message = error.getMessage();
      if (message == null || message.isBlank())
         return error.getClass().getSimpleName();
      message = message.replace('\n', ' ').trim();
      return message.length() > 34 ? message.substring(0, 33) + "…" : message;
   }

   private record Target(String host, int port) {
   }
}
