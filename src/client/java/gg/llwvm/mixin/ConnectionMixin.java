package gg.llwvm.mixin;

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
import io.netty.handler.proxy.ProxyHandler;
import io.netty.handler.timeout.ReadTimeoutHandler;
import java.net.InetSocketAddress;
import net.minecraft.network.BandwidthDebugMonitor;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.network.EventLoopGroupHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Routes outbound server connections (play + server-list pings) through the
 * active proxy by prepending a Netty SOCKS4 / SOCKS5 / HTTP proxy handler.
 */
@Mixin(Connection.class)
public class ConnectionMixin {
   @Inject(method = "connect(Ljava/net/InetSocketAddress;Lnet/minecraft/server/network/EventLoopGroupHolder;Lnet/minecraft/network/Connection;)Lio/netty/channel/ChannelFuture;",
         at = @At("HEAD"), cancellable = true)
   private static void llwvm$connectThroughProxy(InetSocketAddress address, EventLoopGroupHolder groupHolder,
                                                  Connection connection, CallbackInfoReturnable<ChannelFuture> cir) {
      ProxyEntry proxy = LlwvmProxies.active();
      if (proxy == null)
         return;

      ProxyHandler proxyHandler = proxy.createHandler();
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
            pipeline.addFirst("llwvm_proxy", proxyHandler);
            pipeline.addLast("timeout", new ReadTimeoutHandler(30));
            Connection.configureSerialization(pipeline, PacketFlow.CLIENTBOUND, false, monitor);
            connection.configurePacketHandler(pipeline);
         }
      });
      cir.setReturnValue(bootstrap.connect(address));
   }
}
