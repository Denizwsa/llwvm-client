package gg.llwvm.core.event;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.protocol.Packet;
import net.minecraft.world.entity.Entity;

/** Event types fired by Llwvm's mixins. */
public final class Events {
    private Events() {}

    public abstract static class CancellableEvent extends Event {}

    /** Fired at Minecraft.tick() HEAD, before player tick. */
    public static class PreTickEvent extends Event {}

    /** Fired at Minecraft.tick() TAIL, after player tick. */
    public static class PostTickEvent extends Event {}

    /** Fired at LocalPlayer.aiStep() HEAD (input state is from last tick). */
    public static class PlayerPreUpdateEvent extends Event {}

    /** Fired at LocalPlayer.aiStep() TAIL. */
    public static class PlayerPostUpdateEvent extends Event {}

    /** Fired at LocalPlayer.applyInput() TAIL, after travel computed the move vector. */
    public static class PostApplyInputEvent extends Event {}

    /** Fired at LocalPlayer.sendChanges() HEAD, right before input/move packets are built. */
    public static class PreSendChangesEvent extends Event {}

    /** Fired on Connection.send(). Runs on the client thread for gameplay packets. */
    public static class SendPacketEvent extends CancellableEvent {
        public final Packet<?> packet;
        private Packet<?> replacement;

        public SendPacketEvent(Packet<?> packet) {
            this.packet = packet;
        }

        public void replace(Packet<?> packet) {
            this.replacement = packet;
        }

        public Packet<?> replacement() {
            return replacement;
        }
    }

    /** Fired on Connection.channelRead0(). WARNING: runs on the Netty thread. */
    public static class ReceivePacketEvent extends CancellableEvent {
        public final Packet<?> packet;

        public ReceivePacketEvent(Packet<?> packet) {
            this.packet = packet;
        }
    }

    /** Fired right after an entity attack is sent. */
    public static class AttackEvent extends Event {
        public final Entity entity;

        public AttackEvent(Entity entity) {
            this.entity = entity;
        }
    }

    /** Fired at GameRenderer.render() HEAD, before world gizmos are finalized. */
    public static class RenderWorldEvent extends Event {
        public final float partialTicks;

        public RenderWorldEvent(float partialTicks) {
            this.partialTicks = partialTicks;
        }
    }

    /** Fired at Hud.extractRenderState() TAIL, using the vanilla GUI extractor. */
    public static class RenderOverlayEvent extends Event {
        public final GuiGraphicsExtractor extractor;

        public RenderOverlayEvent(GuiGraphicsExtractor extractor) {
            this.extractor = extractor;
        }
    }
}
