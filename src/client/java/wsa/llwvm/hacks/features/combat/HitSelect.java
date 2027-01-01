package wsa.llwvm.hacks.features.combat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.hacks.ModuleManager;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.value.ListValue;

import java.util.Locale;

/**
 * Port of Hydrogen's KillAura HitSelect infrastructure.
 * <p>
 * Normal: attacks are still paced by the aura, but every swing is sent while the
 * actual attack packet is skipped if the target is still hurt-immune.
 * Blatant: pressing attacks is synced to the window right after a target takes
 * damage; immune targets are skipped completely and a "due" target (hurt time
 * started, no longer immune) is attacked immediately even before the next CPS
 * slot.
 * <p>
 * In 26.4.1 the hurt invulnerability window lives in
 * {@code LivingEntity.damageCooldownTime} plus {@code Entity.invulnerableTime}.
 */
public class HitSelect extends Module {
    public static final int NORMAL_WINDOW = 12;
    public static final int BLATANT_WINDOW = 12;
    public static final double IGNORE_REACH = 5.0D;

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

    /** Tick estimate of one-way latency, matching Hydrogen's min((ping + 49) / 50, 9). */
    public static int pingTicks() {
        return pingTicks(true);
    }

    public static int pingTicks(boolean compensate) {
        if (!compensate)
            return 0;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.getConnection() == null)
            return 0;
        PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
        int ping = info != null ? Math.max(0, info.getLatency()) : 0;
        return Math.min((ping + 49) / 50, 9);
    }

    /** Eye-to-bounding-box reach used by Hydrogen to ignore far targets. */
    public static double reachTo(Entity target) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || target == null)
            return Double.MAX_VALUE;
        Vec3 eyes = mc.player.getEyePosition();
        AABB box = target.getBoundingBox();
        double cx = Math.max(box.minX, Math.min(box.maxX, eyes.x));
        double cy = Math.max(box.minY, Math.min(box.maxY, eyes.y));
        double cz = Math.max(box.minZ, Math.min(box.maxZ, eyes.z));
        double dx = eyes.x - cx;
        double dy = eyes.y - cy;
        double dz = eyes.z - cz;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    public static int windowFor(String modeName) {
        return modeName != null && modeName.equalsIgnoreCase("blatant")
                ? BLATANT_WINDOW
                : NORMAL_WINDOW;
    }

    /**
     * True while the target is still inside its hurt cooldown after accounting
     * for the time an attack packet needs to reach the server.
     */
    public static boolean isImmune(Entity target, String modeName, boolean compensatePing) {
        if (!(target instanceof LivingEntity living) || living.isDeadOrDying())
            return false;
        if (reachTo(target) > IGNORE_REACH)
            return false;
        int window = windowFor(modeName);
        int ping = pingTicks(compensatePing);
        return damageCooldown(living) - ping > window;
    }

    /** True when hurt cooldown has started and the target is about to become vulnerable. */
    public static boolean isDue(Entity target, String modeName, boolean compensatePing) {
        if (!(target instanceof LivingEntity living) || living.isDeadOrDying())
            return false;
        return damageCooldown(living) > 0 && !isImmune(target, modeName, compensatePing);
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
