package wsa.llwvm.hacks.features.movement;

import wsa.llwvm.hacks.ModuleManager;
import wsa.llwvm.hacks.features.movement.fly.FlyModule;
import wsa.llwvm.Client;
import wsa.llwvm.events.features.ReceivedPacketEvent;
import wsa.llwvm.events.features.UpdateEvent;
import wsa.llwvm.events.features.WorldEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.entity.EntityExtension;
import wsa.llwvm.utils.move.MovementUtil;
import wsa.llwvm.utils.packet.BlinkUtil;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.value.IntValue;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import wsa.llwvm.utils.input.Keys;

public class AntiVoid extends Module {
    @Setting
    private final BooleanValue stopXZ = new BooleanValue("StopXZ", true);

    @Setting
    private final IntValue distance = new IntValue("Distance", 6, 0, 10, "m");

    private int canTick = 0;
    private Integer unSafeY = null;

    public AntiVoid() {
        super("Anti Void", ModuleCategory.Movement, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public void onDisable() {
        if (mc.player == null) return;
        BlinkUtil.INSTANCE.sync(true, false);
        BlinkUtil.INSTANCE.stopBlink();
        canTick = 0;
        unSafeY = null;
    }

    @Override
    public void onEnable() {
    }

    @Override
    public void onWorld(WorldEvent event) {
        canTick = 0;
        if (unSafeY != null) {
            BlinkUtil.INSTANCE.sync(true, false);
            BlinkUtil.INSTANCE.stopBlink();
            unSafeY = null;
        }
    }

    @Override
    public void onUpdate(UpdateEvent event) {
        var player = mc.player;
        if (player == null || canTick > 0 || !EntityExtension.isFallingToVoid(player) || player.tickCount <= 50 || player.getAbilities().flying || player.isShiftKeyDown() || player.isSpectator() || player.isInWater() || ModuleManager.getModuleState(FlyModule.class)) {
            if (unSafeY != null) {
                BlinkUtil.INSTANCE.sync(true, false);
                BlinkUtil.INSTANCE.stopBlink();
                unSafeY = null;
            }
            if (canTick > 0)
                canTick--;
            return;
        }

        if (unSafeY == null)
            unSafeY = player.blockPosition().getY() - distance.get();

        BlinkUtil.INSTANCE.doBlink();
        if (player.blockPosition().getY() <= unSafeY) {
            BlinkUtil.INSTANCE.sync(false, true);
            if (stopXZ.get())
                MovementUtil.stopMoving();
        }
    }

    @Override
    public void onReceivedPacket(ReceivedPacketEvent event) {
        var player = mc.player;
        if (player == null || player.tickCount <= 50) return;

        if (event.packet instanceof ClientboundPlayerPositionPacket && BlinkUtil.INSTANCE.getBlinking() && unSafeY != null) {
            canTick = 30;
            BlinkUtil.INSTANCE.sync(true);
            BlinkUtil.INSTANCE.stopBlink();
            if (stopXZ.get())
                MovementUtil.stopMoving();
            unSafeY = null;
        }
    }
}
