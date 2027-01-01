package wsa.llwvm.hacks.features.combat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.hacks.ModuleManager;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.value.ListValue;

import java.util.Locale;

/**
 * Delays attacks until the target can take full damage again.
 * In 26.4.1 the hurt invulnerability window lives in LivingEntity.damageCooldownTime
 * (the server rejects/reduces damage while it is above 10).
 */
public class HitSelect extends Module {
    public static final int NORMAL_WINDOW = 10;
    public static final int BLATANT_WINDOW = 12;

    public HitSelect() {
        super("Hit Select", ModuleCategory.Combat, Keys.KEY_UNKNOWN, false, true);
    }

    @Setting
    private final ListValue mode = new ListValue(
            "Mode",
            new String[]{"Normal", "Blatant"},
            "Normal"
    );

    @Setting
    private final BooleanValue pingCompensation = new BooleanValue("Ping Compensation", true);

    @Override
    public String description() {
        return "Times your attacks so they land when the target's hurt cooldown ends";
    }

    @Override
    public void onEnable() {
    }

    @Override
    public void onDisable() {
    }

    public static int damageCooldown(LivingEntity living) {
        if (living == null)
            return 0;
        return Math.max(living.damageCooldownTime, living.getInvulnerableTime());
    }

    public static int pingTicks() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.getConnection() == null)
            return 0;
        PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
        int ping = info != null ? Math.max(0, info.getLatency()) : 0;
        return Math.min((ping + 49) / 50, 9);
    }

    /**
     * True while the target is still inside its hurt cooldown after accounting
     * for the time an attack packet needs to reach the server.
     */
    public static boolean isImmune(Entity target, String modeName, boolean compensatePing) {
        if (!(target instanceof LivingEntity living) || living.isDeadOrDying())
            return false;
        int window = modeName != null && modeName.equalsIgnoreCase("blatant")
                ? BLATANT_WINDOW
                : NORMAL_WINDOW;
        int ping = compensatePing ? pingTicks() : 0;
        return damageCooldown(living) - ping > window;
    }

    /** True when the hurt cooldown has started but the target is about to become vulnerable. */
    public static boolean isDue(Entity target, String modeName, boolean compensatePing) {
        return target instanceof LivingEntity living
                && damageCooldown(living) > 0
                && !isImmune(target, modeName, compensatePing);
    }

    public static boolean shouldBlockManualAttack(HitResult hitResult) {
        HitSelect module = ModuleManager.getModule(HitSelect.class);
        if (module == null || !module.isFunctional())
            return false;
        if (!(hitResult instanceof EntityHitResult entityHit))
            return false;
        Entity target = entityHit.getEntity();
        Minecraft mc = Minecraft.getInstance();
        if (target == null || mc == null || mc.player == null || target == mc.player)
            return false;
        if (target instanceof ArmorStand)
            return false;
        if (mc.player.distanceTo(target) > 6.0F)
            return false;
        String currentMode = module.mode.get().toLowerCase(Locale.ROOT);
        return isImmune(target, currentMode, module.pingCompensation.get());
    }
}
