package wsa.llwvm.util.microsoft.deviceauth;

import java.io.IOException;
import org.apache.http.client.HttpClient;
import org.apache.http.impl.client.HttpClients;

public final class MinecraftDeviceAuth {
   private static final String JAVA_TITLE_ID = "00000000402b5328";
   private static final HttpClient HTTP_CLIENT = HttpClients.createDefault();

   public static MsaDeviceFlow generateMinecraftDeviceFlow() throws IOException {
      return MsaDeviceFlow.builder().clientId("00000000402b5328").httpClient(HTTP_CLIENT).build();
   }
}
