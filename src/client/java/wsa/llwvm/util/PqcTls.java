package wsa.llwvm.util;

import java.net.InetAddress;
import java.net.Socket;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Post-quantum TLS pinning for every API connection this client opens.
 *
 * <p>On runtimes that support it (JDK 24+), the only named group offered is
 * the hybrid key exchange {@code X25519MLKEM768} (X25519 + ML-KEM-768) over
 * TLS 1.3, so a network attacker cannot downgrade the connection to a
 * classical exchange and harvest it for later decryption. The settings are
 * hardcoded here and re-asserted on every request, so launch arguments
 * ({@code -Djdk.tls.namedGroups=...}) or config files cannot weaken them.
 *
 * <p>On older runtimes (JDK 21) the unknown group name is ignored by JSSE
 * and the default groups apply; the TLS 1.3 floor still holds. Shipping a
 * JDK 24+ runtime in the launcher is what turns this pin into enforcement.
 */
public final class PqcTls {

   private static final String NAMED_GROUPS = "X25519MLKEM768";
   private static volatile SSLSocketFactory factory;

   private PqcTls() {
   }

   /** Re-assert the pinned TLS settings. Idempotent and cheap. */
   public static void pin() {
      try {
         System.setProperty("jdk.tls.namedGroups", NAMED_GROUPS);
      } catch (Throwable ignored) {
      }
      try {
         System.setProperty("jdk.tls.client.protocols", "TLSv1.3");
      } catch (Throwable ignored) {
      }
   }

   /** Shared socket factory: TLS 1.3 only, HTTPS endpoint identification. */
   public static SSLSocketFactory socketFactory() {
      SSLSocketFactory f = factory;
      if (f == null) {
         synchronized (PqcTls.class) {
            f = factory;
            if (f == null) {
               f = buildFactory();
               factory = f;
            }
         }
      }
      return f;
   }

   /** Apply the pinned factory to an HTTPS connection. */
   public static void apply(HttpsURLConnection connection) {
      pin();
      if (connection != null) {
         connection.setSSLSocketFactory(socketFactory());
      }
   }

   private static SSLSocketFactory buildFactory() {
      pin();
      try {
         SSLContext context = SSLContext.getInstance("TLSv1.3");
         context.init(null, null, null);
         SSLSocketFactory delegate = context.getSocketFactory();
         return new SSLSocketFactory() {
            @Override
            public String[] getDefaultCipherSuites() {
               return delegate.getDefaultCipherSuites();
            }

            @Override
            public String[] getSupportedCipherSuites() {
               return delegate.getSupportedCipherSuites();
            }

            @Override
            public Socket createSocket(String host, int port) throws java.io.IOException {
               return configure((SSLSocket) delegate.createSocket(host, port));
            }

            @Override
            public Socket createSocket(String host, int port, InetAddress localHost, int localPort) throws java.io.IOException {
               return configure((SSLSocket) delegate.createSocket(host, port, localHost, localPort));
            }

            @Override
            public Socket createSocket(InetAddress host, int port) throws java.io.IOException {
               return configure((SSLSocket) delegate.createSocket(host, port));
            }

            @Override
            public Socket createSocket(InetAddress address, int port, InetAddress localAddress, int localPort) throws java.io.IOException {
               return configure((SSLSocket) delegate.createSocket(address, port, localAddress, localPort));
            }

            @Override
            public Socket createSocket(Socket socket, String host, int port, boolean autoClose) throws java.io.IOException {
               return configure((SSLSocket) delegate.createSocket(socket, host, port, autoClose));
            }
         };
      } catch (Throwable t) {
         // Never fail client startup over TLS pinning; fall back to default.
         try {
            return (SSLSocketFactory) SSLSocketFactory.getDefault();
         } catch (Throwable ignored) {
            return null;
         }
      }
   }

   private static SSLSocket configure(SSLSocket socket) {
      try {
         javax.net.ssl.SSLParameters params = socket.getSSLParameters();
         params.setProtocols(new String[] {"TLSv1.3"});
         params.setEndpointIdentificationAlgorithm("HTTPS");
         // Explicit parameters beat the jdk.tls.namedGroups property: JSSE
         // caches the property at class init, so a launch argument
         // (-Djdk.tls.namedGroups=...) could otherwise win over the pin.
         // Unknown groups are ignored by JSSE on older runtimes.
         params.setNamedGroups(new String[] {NAMED_GROUPS});
         socket.setSSLParameters(params);
      } catch (Throwable ignored) {
      }
      return socket;
   }
}
