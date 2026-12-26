package wsa.llwvm.hacks.features.world;

import wsa.llwvm.events.features.Render3DEvent;
import wsa.llwvm.events.features.SendPacketEvent;
import wsa.llwvm.events.features.TickEvent;
import wsa.llwvm.events.features.WorldEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.world.PacketBreaker;
import wsa.llwvm.utils.world.QueuedMiner;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.render.BlockHighlight;
import wsa.llwvm.utils.render.RenderColors;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.value.FloatValue;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.world.level.block.state.BlockState;

public class PacketMine extends Module {
    private static final long DONE_FLASH_MILLIS = 350L;

    @Setting
    private final FloatValue range = new FloatValue("Range", 6f, 1f, 6f, "m");

    @Setting
    private final BooleanValue bestTool = new BooleanValue("Best Tool", true);

    @Setting
    private final BooleanValue showBlockHighlight = new BooleanValue("Block Highlight", false);

    private final PacketBreaker breaker = new PacketBreaker();
    private final BlockHighlight highlight = new BlockHighlight(0.3f, RenderColors.PACKET_MINE).visibleWhen(() -> showBlockHighlight.get());

    public PacketMine() {
        super("Packet Mine", ModuleCategory.World, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public String tag() {
        return breaker.isActive() ? Math.round(breaker.progress() * 100f) + "%" : null;
    }

    @Override
    public void onEnable() {
        breaker.reset();
    }

    @Override
    public void onDisable() {
        breaker.abort();
        highlight.release();
    }

    @Override
    public void onWorld(WorldEvent event) {
        breaker.reset();
        highlight.release();
    }

    @Override
    public void onSendPacket(SendPacketEvent event) {
        if (PacketBreaker.isSending() || QueuedMiner.isInternalMining() || !(event.packet instanceof ServerboundPlayerActionPacket packet))
            return;

        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null)
            return;

        BlockPos pos = packet.getPos();
        BlockPos target = breaker.target();
        switch (packet.getAction()) {
            case START_DESTROY_BLOCK -> {
                if (player.getAbilities().instabuild)
                    return;

                BlockState state = level.getBlockState(pos);
                if (!state.isAir() && state.getDestroySpeed(level, pos) >= 0.0F)
                    breaker.track(pos, packet.getDirection(), state.getBlock());
            }
            case ABORT_DESTROY_BLOCK -> {
                if (target != null && !breaker.isFinished() && pos.equals(target))
                    event.cancel();
            }
            case STOP_DESTROY_BLOCK -> {
                if (target != null && pos.equals(target))
                    breaker.markFinished();
            }
            default -> {
            }
        }
    }

    @Override
    public void onTick(TickEvent event) {
        PacketBreaker.State state = breaker.tick(bestTool.get(), range.get());
        if (state == PacketBreaker.State.BROKEN && breaker.lastTarget() != null)
            highlight.flash(breaker.lastTarget(), DONE_FLASH_MILLIS);
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        BlockPos target = breaker.target();
        if (target == null)
            highlight.release();
        else
            highlight.setTarget(target);
    }
}
