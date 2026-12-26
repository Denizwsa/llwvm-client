package gg.llwvm.module;

import gg.llwvm.LlwvmClient;
import gg.llwvm.core.Module;
import gg.llwvm.core.RotationManager;
import gg.llwvm.core.Setting;
import gg.llwvm.core.event.Events;
import gg.llwvm.core.event.Subscribe;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Target selection, silent rotation, POST-timed attack and 1.21-style
 * auto-blocking through the vanilla use-item packet pipeline.
 */
public final class KillAura extends Module {
    private final Setting.Number range = num("Range", 3.2, 1.0, 6.0, 0.1);
    private final Setting.Number cps = num("CPS", 10.0, 1.0, 20.0, 1.0);
    private final Setting.Bool walls = bool("Through walls", false);
    private final Setting.Bool respectCooldown = bool("Respect cooldown", true);
    private final Setting.Bool movementFix = bool("Movement fix", true);
    private final Setting.Number aimError = num("Max aim error", 15.0, 1.0, 90.0, 1.0);
    private final Setting.Bool attack = bool("Attack", true);
    private final Setting.Mode priority = mode("Priority", "Distance", "Distance", "Health");

    // 1.21.11 Auto Block family
    private final Setting.Bool autoBlock = bool("Auto block", false);
    private final Setting.Mode blockMode = mode("Auto block mode", "Vanilla",
            "Vanilla", "Legit", "Basic", "Spoof", "Interact", "Delayed",
            "Post Attack", "1.8", "1.8 Full", "Swap");
    private final Setting.Number blockReleaseTicks = num("Block release ticks", 1.0, 1.0, 8.0, 1.0);

    private static long lastHitTime;
    private long nextAttackTime;
    private Entity target;
    private boolean blocking;
    private int blockTicks;
    private boolean attackedSinceBlock;

    public KillAura() {
        super("KillAura", Category.COMBAT, 82); // R
    }

    public static long lastHitTime() { return lastHitTime; }

    @Override protected void onEnable() {
        target = null;
        nextAttackTime = 0L;
        resetBlockState();
    }

    @Override protected void onDisable() {
        target = null;
        releaseBlock();
    }

    @Subscribe(priority = 100)
    public void onPreTick(Events.PreTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gui.screen() != null) {
            target = null;
            releaseBlock();
            return;
        }

        target = findTarget(player);
        if (target == null) {
            releaseBlock();
            attackedSinceBlock = false;
            return;
        }
        Vec3 eyes = new Vec3(target.getX(), target.getEyeY(), target.getZ());
        float[] rot = rotationTo(player, eyes);
        RotationManager.request(this, rot[0], rot[1], 0, movementFix.get());

        updateAutoBlock(player);
    }

    @Subscribe(priority = 100)
    public void onPostTick(Events.PostTickEvent event) {
        // POST timing: rotation packet has already been sent this tick.
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (!attack.get() || player == null || mc.level == null || mc.gui.screen() != null) return;
        if (target == null || !target.isAlive() || target.distanceTo(player) > range.get()) return;
        if (RotationManager.hasActive()) {
            float yawErr = Math.abs(Mth.wrapDegrees(
                    RotationManager.active().yaw() - RotationManager.activeYaw()));
            float pitchErr = Math.abs(RotationManager.active().pitch() - RotationManager.activePitch());
            if (Math.max(yawErr, pitchErr) > aimError.get()) return;
        }

        long now = System.currentTimeMillis();
        if (now < nextAttackTime) return;
        if (respectCooldown.get() && player.getAttackStrengthScale(0.5F) < 0.9F) return;
        if (!walls.get() && !hasLineOfSight(player, target)) return;

        // Release the shield before attacking so use/attack sequences stay consistent.
        if (blocking && readyToRelease()) releaseBlock();

        mc.gameMode.attack(player, target);
        LlwvmClient.BUS.post(new Events.AttackEvent(target));
        lastHitTime = now;
        nextAttackTime = now + (long) (1000.0 / Math.max(1.0, cps.get()));
        attackedSinceBlock = true;
    }

    /** Rewrite use-item yaw/pitch and hand (offhand shield for 1.8 modes) silently. */
    @Subscribe(priority = 0)
    public void onSendPacket(Events.SendPacketEvent event) {
        if (!blocking || !(event.packet instanceof ServerboundUseItemPacket use)) return;
        String mode = blockMode.get();
        InteractionHand hand = use.hand();
        if (mode.equals("1.8") || mode.equals("1.8 Full") || mode.equals("Spoof")) {
            hand = InteractionHand.OFF_HAND;
        }
        float yaw = RotationManager.hasActive() ? RotationManager.activeYaw() : use.yRot();
        float pitch = RotationManager.hasActive() ? RotationManager.activePitch() : use.xRot();
        event.replace(new ServerboundUseItemPacket(hand, use.sequence(), yaw, pitch));
    }

    private void updateAutoBlock(LocalPlayer player) {
        if (!autoBlock.get()) {
            releaseBlock();
            return;
        }
        String mode = blockMode.get();
        if (mode.equals("Post Attack") && !attackedSinceBlock) return;
        if (!blocking) {
            startBlock(player, mode);
        } else {
            blockTicks++;
        }
    }

    private void startBlock(LocalPlayer player, String mode) {
        if (player.isUsingItem()) return;
        Minecraft mc = Minecraft.getInstance();
        InteractionHand hand = InteractionHand.MAIN_HAND;

        if (mode.equals("Swap")) {
            int shieldSlot = findShieldSlot(player);
            if (shieldSlot >= 0 && shieldSlot != player.getInventory().getSelectedSlot()) {
                player.getInventory().setSelectedSlot(shieldSlot);
                mc.getConnection().send(new ServerboundSetCarriedItemPacket(shieldSlot));
            }
        }

        boolean offhandShield = player.getOffhandItem().getItem() instanceof ShieldItem;
        if (offhandShield || mode.equals("1.8") || mode.equals("1.8 Full") || mode.equals("Spoof")) {
            hand = InteractionHand.OFF_HAND;
        }
        // Vanilla sequence tracking stays intact: use gameMode.useItem, never forge seq=0.
        mc.gameMode.useItem(player, hand);
        blocking = true;
        blockTicks = 0;
    }

    private boolean readyToRelease() {
        String mode = blockMode.get();
        int minTicks = blockReleaseTicks.getInt();
        if (mode.equals("Delayed")) minTicks = Math.max(2, minTicks);
        if (mode.equals("1.8 Full")) minTicks = Math.max(2, minTicks);
        return blockTicks >= minTicks;
    }

    private void releaseBlock() {
        if (!blocking) return;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && player.isUsingItem()) {
            Minecraft.getInstance().gameMode.releaseUsingItem(player);
        }
        resetBlockState();
    }

    private void resetBlockState() {
        blocking = false;
        blockTicks = 0;
    }

    private static int findShieldSlot(LocalPlayer player) {
        for (int i = 0; i < 9; i++) {
            if (player.getInventory().getItem(i).getItem() instanceof ShieldItem) return i;
        }
        return -1;
    }

    private Entity findTarget(LocalPlayer player) {
        Entity best = null;
        double bestScore = Double.MAX_VALUE;
        for (Entity entity : Minecraft.getInstance().level.players()) {
            if (entity == player || !entity.isAlive() || entity.isSpectator()) continue;
            double dist = player.distanceTo(entity);
            if (dist > range.get()) continue;
            if (!walls.get() && !hasLineOfSight(player, entity)) continue;
            double score = priority.get().equals("Health")
                    ? (entity instanceof Player p ? p.getHealth() : 20.0F) + dist * 0.01
                    : dist;
            if (score < bestScore) {
                bestScore = score;
                best = entity;
            }
        }
        return best;
    }

    private static boolean hasLineOfSight(LocalPlayer player, Entity target) {
        Vec3 from = new Vec3(player.getX(), player.getEyeY(), player.getZ());
        Vec3 to = new Vec3(target.getX(), target.getEyeY(), target.getZ());
        BlockHitResult hit = Minecraft.getInstance().level.clip(new ClipContext(
                from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.MISS;
    }

    private static float[] rotationTo(LocalPlayer player, Vec3 target) {
        double dx = target.x - player.getX();
        double dy = target.y - player.getEyeY();
        double dz = target.z - player.getZ();
        float yaw = (float) Mth.wrapDegrees(Math.toDegrees(Math.atan2(-dx, dz)));
        float pitch = (float) Mth.wrapDegrees(-Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
        return new float[]{yaw, pitch};
    }
}
