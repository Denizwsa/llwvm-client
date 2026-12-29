package gg.llwvm.mixin;

import gg.llwvm.feature.proxy.ProxyRouting;
import io.netty.channel.Channel;
import io.netty.channel.ChannelPipeline;
import io.netty.handler.proxy.ProxyHandler;
import net.minecraft.network.Connection;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds the resolved proxy tunnel to the vanilla client channel initializer.
 * Injecting here (instead of replacing {@code Connection.connect}) preserves
 * ViaFabricPlus / ViaVersion pipeline handlers that are injected at the tail
 * of this same initializer.
 */
@Mixin(targets = "net.minecraft.network.Connection$1")
public class ConnectionInitializerMixin {
    @Shadow
    @Final
    private Connection val$connection;

    @Inject(method = "initChannel", at = @At("HEAD"))
    private void llwvm$injectProxyHandler(Channel channel, CallbackInfo ci) {
        ProxyRouting.Route route = ProxyRouting.get(val$connection);
        if (route == null)
            return;
        ProxyHandler handler = route.currentHandler();
        if (handler == null)
            return;
        ChannelPipeline pipeline = channel.pipeline();
        if (pipeline.get("llwvm_proxy") == null)
            pipeline.addFirst("llwvm_proxy", handler);
    }
}
