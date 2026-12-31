package wsa.llwvm.hacks.features.world;

import wsa.llwvm.events.features.TickEvent;
import wsa.llwvm.events.features.WorldEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.FindReporter;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.render.BlockHighlight;
import wsa.llwvm.utils.render.RenderColors;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.value.IntValue;
import wsa.llwvm.utils.world.ChunkUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * DonutSMP-oriented spawner scanner.
 */
public class SpawnerRadar extends Module {
    @Setting
    private final IntValue rangeChunks = new IntValue("Radar Range (chunks)", 8, 2, 16);
    @Setting
    private final BooleanValue soundAlert = new BooleanValue("Spawner Sound Alert", true);
    @Setting
    private final BooleanValue notifications = new BooleanValue("Notifications", true);
    @Setting
    private final BooleanValue logToFile = new BooleanValue("Log to File", true);
    @Setting
    private final BooleanValue esp = new BooleanValue("ESP", true);

    private final Set<BlockPos> foundSpawners = new LinkedHashSet<>();
    private final BlockHighlight highlight = new BlockHighlight(0.35f, RenderColors.SPAWNER_RADAR)
            .visibleWhen(esp::get);
    private long nextScanMillis;
    private long lastAnnounceMillis;

    public SpawnerRadar() {
        super("Spawner Radar", ModuleCategory.World, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public String description() {
        return "Marks loaded spawners and logs their coordinates";
    }

    @Override
    public void onEnable() {
        reset();
    }

    @Override
    public void onDisable() {
        reset();
    }

    @Override
    public void onWorld(WorldEvent event) {
        reset();
    }

    private void reset() {
        foundSpawners.clear();
        highlight.clear();
        nextScanMillis = 0L;
        lastAnnounceMillis = 0L;
    }

    @Override
    public void onTick(TickEvent event) {
        if (mc.player == null || mc.level == null)
            return;
        long now = System.currentTimeMillis();
        if (now < nextScanMillis)
            return;
        nextScanMillis = now + 1000L;

        int range = Math.min(rangeChunks.get(), Math.max(2, mc.options.getEffectiveRenderDistance()));
        int playerChunkX = mc.player.chunkPosition().x();
        int playerChunkZ = mc.player.chunkPosition().z();
        boolean changed = false;
        for (BlockEntity blockEntity : ChunkUtil.getLoadedBlockEntities().toList()) {
            if (!(blockEntity instanceof SpawnerBlockEntity))
                continue;
            BlockPos pos = blockEntity.getBlockPos();
            int dx = (pos.getX() >> 4) - playerChunkX;
            int dz = (pos.getZ() >> 4) - playerChunkZ;
            if (Math.abs(dx) > range || Math.abs(dz) > range)
                continue;
            BlockPos immutable = pos.immutable();
            if (!foundSpawners.add(immutable))
                continue;
            changed = true;
            handleFound(immutable);
        }
        if (changed)
            highlight.setTargets(new ArrayList<>(foundSpawners));
    }

    private void handleFound(BlockPos pos) {
        String name = spawnerName(pos);
        String text = name + " at " + FindReporter.coordinates(pos);
        long now = System.currentTimeMillis();
        if (now - lastAnnounceMillis >= 650L) {
            lastAnnounceMillis = now;
            FindReporter.announce("Spawner Radar", text, notifications.get());
            if (soundAlert.get())
                mc.player.playSound(SoundEvents.NOTE_BLOCK_PLING.value(), 0.7f, 0.85f);
        }
        if (logToFile.get())
            FindReporter.log("spawners.txt", text);
    }

    private String spawnerName(BlockPos pos) {
        try {
            if (mc.level != null && mc.level.getBlockEntity(pos) instanceof SpawnerBlockEntity spawner) {
                Entity rendered = spawner.getSpawner().getOrCreateDisplayEntity(mc.level, pos);
                if (rendered != null) {
                    String display = rendered.getName().getString();
                    if (!display.isBlank())
                        return display + " spawner";
                }
            }
        } catch (RuntimeException ignored) {
        }
        return "Spawner";
    }
}
