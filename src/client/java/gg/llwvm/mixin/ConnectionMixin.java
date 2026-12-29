package gg.llwvm.mixin;

import gg.llwvm.feature.account.LlwvmAccounts;
import gg.llwvm.feature.proxy.LlwvmProxies;
import gg.llwvm.feature.proxy.ProxyEntry;
import gg.llwvm.feature.proxy.ProxyRouting;
import io.netty.channel.ChannelFuture;
import io.netty.channel.DefaultChannelPromise;
import java.net.InetSocketAddress;
import java.util.List;
import net.minecraft.network.Connection;
import net.minecraft.server.network.EventLoopGroupHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Routes outbound server connections (play + server-list pings) through the
 * resolved proxy. The proxy handler is injected from {@link ConnectionInitializerMixin}
 * into the vanilla channel initializer so other mods (ViaFabricPlus) keep their
 * pipeline injections intact.
 */
@Mixin(Connection.class)
public class ConnectionMixin {
   @Inject(method = "connect(Ljava/net/InetSocketAddress;Lnet/minecraft/server/network/EventLoopGroupHolder;Lnet/minecraft/network/Connection;)Lio/netty/channel/ChannelFuture;",
         at = @At("HEAD"))
   private static void llwvm$prepareProxy(InetSocketAddress address, EventLoopGroupHolder groupHolder,
                                          Connection connection, CallbackInfoReturnable<ChannelFuture> cir) {
      if (address == null || groupHolder == null || connection == null)
         return;
      ProxyRouting.Route active = ProxyRouting.get(connection);
      if (active != null && active.rawCall)
         return;

      String host = address.getHostString();
      if (address.getAddress() != null) {
         String hint = LlwvmProxies.connectHint();
         if (hint != null && !hint.isBlank())
            host = hint;
      }
      ProxyEntry primary = LlwvmProxies.resolve(host, LlwvmAccounts.activeProxyId());
      if (primary == null)
         return;

      List<ProxyEntry> candidates = LlwvmProxies.candidates(primary);
      if (candidates == null || candidates.isEmpty())
         return;

      ProxyRouting.begin(connection, address, groupHolder, candidates, LlwvmProxies.isFallback());
   }

   @Inject(method = "connect(Ljava/net/InetSocketAddress;Lnet/minecraft/server/network/EventLoopGroupHolder;Lnet/minecraft/network/Connection;)Lio/netty/channel/ChannelFuture;",
         at = @At("RETURN"), cancellable = true)
   private static void llwvm$wrapProxy(InetSocketAddress address, EventLoopGroupHolder groupHolder,
                                       Connection connection, CallbackInfoReturnable<ChannelFuture> cir) {
      ProxyRouting.Route route = ProxyRouting.get(connection);
      if (route == null)
         return;
      if (route.rawCall) {
         route.rawCall = false;
         return;
      }

      ChannelFuture first = cir.getReturnValue();
      if (first == null)
         return;

      boolean multi = route.candidates.size() > 1 || route.allowDirect;
      if (!multi) {
         first.addListener(future -> ProxyRouting.remove(connection));
         return;
      }

      DefaultChannelPromise wrapper = new DefaultChannelPromise(first.channel());
      route.wrapper = wrapper;
      llwvm$track(route, first, 0);
      cir.setReturnValue(wrapper);
   }

   @Unique
   private static void llwvm$track(ProxyRouting.Route route, ChannelFuture current, int index) {
      current.addListener(future -> {
         if (future.isSuccess()) {
            if (route.wrapper != null)
               route.wrapper.trySuccess(null);
            ProxyRouting.remove(route.connection());
            return;
         }
         int nextIndex = index + 1;
         if (nextIndex < route.candidates.size()) {
            llwvm$retry(route, nextIndex, false);
         } else if (route.allowDirect && index < route.candidates.size()) {
            llwvm$retry(route, route.candidates.size(), true);
         } else {
            Throwable cause = future.cause();
            if (route.wrapper != null)
               route.wrapper.tryFailure(cause == null ? new java.io.IOException("Connection failed") : cause);
            ProxyRouting.remove(route.connection());
         }
      });
   }

   @Unique
   private static void llwvm$retry(ProxyRouting.Route route, int nextIndex, boolean direct) {
      Connection connection = route.connection();
      if (connection == null) {
         if (route.wrapper != null)
            route.wrapper.tryFailure(new java.io.IOException("Connection closed"));
         return;
      }
      route.index = nextIndex;
      route.direct = direct;
      route.rawCall = true;
      ChannelFuture next;
      try {
         next = Connection.connect(route.address, route.groupHolder, connection);
      } catch (Throwable failure) {
         route.rawCall = false;
         if (route.wrapper != null)
            route.wrapper.tryFailure(failure);
         ProxyRouting.remove(connection);
         return;
      }
      llwvm$track(route, next, nextIndex);
   }
}
