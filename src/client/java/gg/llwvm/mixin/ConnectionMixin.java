package gg.llwvm.mixin;

import gg.llwvm.feature.account.LlwvmAccounts;
import gg.llwvm.feature.proxy.LlwvmProxies;
import gg.llwvm.feature.proxy.ProxyEntry;
import gg.llwvm.mixin.accessor.ConnectionAccessor;
import io.netty.bootstrap.Bootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelException;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOption;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.DefaultChannelPromise;
import io.netty.handler.proxy.ProxyHandler;
import io.netty.handler.timeout.ReadTimeoutHandler;
import java.net.InetSocketAddress;
import java.util.List;
import net.minecraft.network.BandwidthDebugMonitor;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.network.EventLoopGroupHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Routes outbound server connections (play + server-list pings) through the
 * resolved proxy by prepending a Netty SOCKS4 / SOCKS5 / HTTP proxy handler.
 * Supports host rules, per-account binding, auto-select and fallback retry.
 */
@Mixin(Connection.class)
public class ConnectionMixin {
   @Inject(method = "connect(Ljava/net/InetSocketAddress;Lnet/minecraft/server/network/EventLoopGroupHolder;Lnet/minecraft/network/Connection;)Lio/netty/channel/ChannelFuture;",
         at = @At("HEAD"), cancellable = true)
   private static void llwvm$connectThroughProxy(InetSocketAddress address, EventLoopGroupHolder groupHolder,
                                                  Connection connection, CallbackInfoReturnable<ChannelFuture> cir) {
      if (address == null || groupHolder == null || connection == null)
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
      boolean allowDirect = LlwvmProxies.isFallback();
      if (candidates.isEmpty())
         return;

      ChannelFuture first = llwvm$attempt(candidates.get(0), address, groupHolder, connection);
      boolean multi = candidates.size() > 1 || allowDirect;
      if (!multi) {
         cir.setReturnValue(first);
         return;
      }

      DefaultChannelPromise wrapper = new DefaultChannelPromise(first.channel());
      llwvm$track(first, wrapper, candidates, 0, allowDirect, address, groupHolder, connection);
      cir.setReturnValue(wrapper);
   }

   @Unique
   private static void llwvm$track(ChannelFuture current, DefaultChannelPromise wrapper,
                                   List<ProxyEntry> candidates, int index, boolean allowDirect,
                                   InetSocketAddress address, EventLoopGroupHolder groupHolder,
                                   Connection connection) {
      current.addListener(future -> {
         if (future.isSuccess()) {
            wrapper.trySuccess(null);
            return;
         }
         int nextIndex = index + 1;
         if (nextIndex < candidates.size()) {
            ChannelFuture next = llwvm$attempt(candidates.get(nextIndex), address, groupHolder, connection);
            llwvm$track(next, wrapper, candidates, nextIndex, allowDirect, address, groupHolder, connection);
         } else if (allowDirect && index < candidates.size()) {
            ChannelFuture next = llwvm$attempt(null, address, groupHolder, connection);
            llwvm$track(next, wrapper, candidates, candidates.size(), allowDirect, address, groupHolder, connection);
         } else {
            Throwable cause = future.cause();
            wrapper.tryFailure(cause == null ? new java.io.IOException("Connection failed") : cause);
         }
      });
   }

   @Unique
   private static ChannelFuture llwvm$attempt(ProxyEntry proxy, InetSocketAddress address,
                                              EventLoopGroupHolder groupHolder, Connection connection) {
      ProxyHandler proxyHandler = proxy == null ? null : proxy.createHandler();
      BandwidthDebugMonitor monitor = ((ConnectionAccessor) connection).getBandwidthDebugMonitor();
      Bootstrap bootstrap = new Bootstrap();
      bootstrap.group(groupHolder.eventLoopGroup());
      bootstrap.channel(groupHolder.channelCls());
      bootstrap.handler(new ChannelInitializer<Channel>() {
         @Override
         protected void initChannel(Channel channel) {
            try {
               channel.config().setOption(ChannelOption.TCP_NODELAY, true);
            } catch (ChannelException ignored) {
            }
            ChannelPipeline pipeline = channel.pipeline();
            if (proxyHandler != null)
               pipeline.addFirst("llwvm_proxy", proxyHandler);
            pipeline.addLast("timeout", new ReadTimeoutHandler(30));
            Connection.configureSerialization(pipeline, PacketFlow.CLIENTBOUND, false, monitor);
            connection.configurePacketHandler(pipeline);
         }
      });
      return bootstrap.connect(address);
   }
}
