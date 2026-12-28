package wsa.llwvm.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import net.minecraft.util.HttpUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import wsa.llwvm.hacks.features.player.OpSec;
import wsa.llwvm.opsec.OpSecAlerts;
import wsa.llwvm.opsec.OpSecLocalAddress;

import java.io.IOException;
import java.io.InputStream;
import java.net.Authenticator;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.MalformedURLException;
import java.net.ProtocolException;
import java.net.Proxy;
import java.net.URL;
import java.util.Map;

@Mixin(HttpUtil.class)
public class OpSecHttpUtilMixin {
    @SuppressWarnings("deprecation")
    @WrapOperation(
            method = "downloadFile",
            at = @At(value = "INVOKE", target = "Ljava/net/HttpURLConnection;getInputStream()Ljava/io/InputStream;"),
            require = 0)
    private static InputStream opsec$downloadFile(
            HttpURLConnection instance,
            Operation<InputStream> original,
            @Local(argsOnly = true) Proxy proxy,
            @Local(argsOnly = true) Map<String, String> requestProperties,
            @Local LocalRef<HttpURLConnection> httpURLConnection) throws IOException {
        if (!OpSec.blockLocalPackUrls()) return original.call(instance);

        if (OpSecLocalAddress.shouldBlockPackUrl(instance.getURL().toString())) {
            OpSecAlerts.alert("local-url:" + instance.getURL().getHost(),
                    "Blocked connection to local address: " + instance.getURL());
            throw new IllegalStateException("Tried to connect to local address!");
        }

        instance.setInstanceFollowRedirects(false);
        int redirects = 0;
        int maxRedirects = 20;
        try {
            maxRedirects = Math.max(Integer.parseInt(System.getProperty("http.maxRedirects", "20")), 1);
        } catch (NumberFormatException ignored) {
        }
        int status = instance.getResponseCode();

        while (instance.getHeaderField("Location") != null
                && (status == 300 || status == 301 || status == 302 || status == 303 || status == 305 || status == 307)) {
            if (redirects >= maxRedirects - 1) {
                throw new ProtocolException("Server redirected too many times (" + maxRedirects + ")");
            }

            if (status == 305) {
                URL proxyUrl;
                try {
                    proxyUrl = new URL(instance.getHeaderField("Location"));
                } catch (MalformedURLException exception) {
                    try {
                        proxyUrl = new URL(instance.getURL(), instance.getHeaderField("Location"));
                    } catch (MalformedURLException ignored) {
                        break;
                    }
                }
                if (!proxyUrl.getProtocol().equalsIgnoreCase("http")
                        && !proxyUrl.getProtocol().equalsIgnoreCase("https")) break;
                if (OpSecLocalAddress.shouldBlockPackUrl(proxyUrl.toString())) {
                    OpSecAlerts.alert("local-url:" + proxyUrl.getHost(),
                            "Blocked connection to local address: " + proxyUrl);
                    throw new IllegalStateException("Tried to connect to local address!");
                }
                int proxyPort = proxyUrl.getPort() == -1 ? proxyUrl.getDefaultPort() : proxyUrl.getPort();
                Proxy hopProxy = new Proxy(Proxy.Type.HTTP,
                        InetSocketAddress.createUnresolved(proxyUrl.getHost(), proxyPort));
                URL originalUrl = instance.getURL();
                instance = (HttpURLConnection) originalUrl.openConnection(hopProxy);
                instance.setAuthenticator(new Authenticator() {});
            } else {
                URL url;
                try {
                    url = new URL(instance.getHeaderField("Location"));
                    if (!instance.getURL().getProtocol().equalsIgnoreCase(url.getProtocol())) break;
                } catch (MalformedURLException exception) {
                    url = new URL(instance.getURL(), instance.getHeaderField("Location"));
                }
                instance = (HttpURLConnection) url.openConnection(proxy);
                instance.setAuthenticator(new Authenticator() {});
                if (OpSecLocalAddress.shouldBlockPackUrl(instance.getURL().toString())) {
                    OpSecAlerts.alert("local-url:" + instance.getURL().getHost(),
                            "Blocked connection to local address: " + instance.getURL());
                    throw new IllegalStateException("Tried to connect to local address!");
                }
            }

            instance.setInstanceFollowRedirects(false);
            if (requestProperties != null) requestProperties.forEach(instance::setRequestProperty);
            status = instance.getResponseCode();
            redirects++;
        }

        if (httpURLConnection != null) httpURLConnection.set(instance);
        return original.call(instance);
    }
}
