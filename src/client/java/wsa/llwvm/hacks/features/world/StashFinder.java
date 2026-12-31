package wsa.llwvm.hacks.features.world;

import wsa.llwvm.Client;
import wsa.llwvm.events.features.Render3DEvent;
import wsa.llwvm.events.features.RenderHudEvent;
import wsa.llwvm.events.features.TickEvent;
import wsa.llwvm.events.features.WorldEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.ChatUtil;
import wsa.llwvm.utils.FindReporter;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.nanovg.NanoVGManager;
import wsa.llwvm.utils.render.RenderColors;
import wsa.llwvm.utils.render.WorldFx;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.value.ColorValue;
import wsa.llwvm.utils.value.IntValue;
import wsa.llwvm.utils.value.ListValue;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;

import java.awt.Color;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.StringJoiner;

/**
 * Container cluster scanner with Deep Vault Hunter.
 */
public class StashFinder extends Module {
    private static final int CHUNKS_PER_TICK = 12;
    private static final double CLUSTER_DISTANCE = 8.01D;
    private static final int MAX_REPORTED_BLOCKS = 16384;

    @Setting
    private final BooleanValue storageClusters = new BooleanValue("Storage Clusters", true);
    @Setting
    private final IntValue minContainers = new IntValue("Min Containers", 5, 1, 30);
    @Setting
    private final IntValue intervalSec = new IntValue("Interval (sec)", 5, 1, 60);
    @Setting
    private final IntValue scanRadiusChunks = new IntValue("Scan Radius (chunks)", 6, 2, 16);
    @Setting
    private final BooleanValue deepVaultHunter = new BooleanValue("Deep Vault Hunter", false);
    @Setting
    private final IntValue vaultMaxY = new IntValue("Vault Max Y", 10, -60, 60,
            deepVaultHunter::get);
    @Setting
    private final BooleanValue notifications = new BooleanValue("Notifications", true);
    @Setting
    private final BooleanValue soundAlert = new BooleanValue("Sound Alert", true);
    @Setting
    private final BooleanValue logToStashesTxt = new BooleanValue("Log to stashes.txt", true);
    @Setting
    private final ListValue espMode = new ListValue("ESP Mode",
            new String[]{"Chunk Box", "Storage Outline", "Both"}, "Both");
    @Setting
    private final ListValue colorMode = new ListValue("Color mode",
            new String[]{"Theme", "Gold", "Custom"}, "Theme");
    @Setting
    private final ColorValue customColor = new ColorValue("Custom color",
            RenderColors.STASH_FINDER, () -> colorMode.get().equals("Custom"));

    private final ArrayDeque<ChunkPos> chunkQueue = new ArrayDeque<>();
    private final Map<Long, Map<BlockPos, Storage>> containersByChunk = new LinkedHashMap<>();
    private final Set<BlockPos> reportedBlocks = new LinkedHashSet<>();
    private final WorldFx fx = new WorldFx();
    private List<Stash> stashes = List.of();
    private long nextScanTime;
    private boolean scanning;
    private boolean projected;

    public StashFinder() {
        super("Stash Finder", ModuleCategory.World, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public String description() {
        return "Finds container stashes and deep vaults";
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

    @Override
    public void onTick(TickEvent event) {
        if (mc.player == null || mc.level == null)
            return;
        if (!scanning && System.currentTimeMillis() >= nextScanTime)
            startScan();
        if (!scanning)
            return;
        for (int i = 0; i < CHUNKS_PER_TICK && !chunkQueue.isEmpty(); i++) {
            ChunkPos pos = chunkQueue.removeFirst();
            LevelChunk chunk = mc.level.getChunkSource().getChunkNow(pos.x(), pos.z());
            if (chunk == null)
                continue;
            for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                Storage type = Storage.of(blockEntity);
                if (type == null)
                    continue;
                BlockPos immutable = blockEntity.getBlockPos().immutable();
                containersByChunk.computeIfAbsent(pos.pack(), ignored -> new LinkedHashMap<>())
                        .put(immutable, type);
            }
        }
        if (chunkQueue.isEmpty())
            finishScan();
    }

    private void startScan() {
        chunkQueue.clear();
        containersByChunk.clear();
        ChunkPos center = mc.player.chunkPosition();
        int radius = Math.min(scanRadiusChunks.get(), mc.options.getEffectiveRenderDistance());
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++)
                chunkQueue.addLast(new ChunkPos(center.x() + dx, center.z() + dz));
        }
        scanning = true;
    }

    private void finishScan() {
        scanning = false;
        nextScanTime = System.currentTimeMillis() + intervalSec.get() * 1000L;
        List<Stash> spots = new ArrayList<>();
        for (Iterator<Map<BlockPos, Storage>> chunkIterator = containersByChunk.values().iterator(); chunkIterator.hasNext(); ) {
            Map<BlockPos, Storage> map = chunkIterator.next();
            if (map.isEmpty())
                chunkIterator.remove();
        }
        for (Map<BlockPos, Storage> map : containersByChunk.values()) {
            while (!map.isEmpty()) {
                Entry<BlockPos, Storage> entry = map.entrySet().iterator().next();
                BlockPos pos = entry.getKey();
                Storage type = entry.getValue();
                map.remove(pos);
                Stash spot = group(pos, type);
                if ((storageClusters.get() && spot.commonStorage >= minContainers.get()) || spot.vault)
                    spots.add(spot);
            }
        }
        containersByChunk.clear();
        stashes = List.copyOf(spots);

        int announced = 0;
        for (Stash stash : stashes) {
            boolean alreadyReported = stash.blocks.stream().anyMatch(reportedBlocks::contains);
            reportedBlocks.addAll(stash.blocks);
            if (alreadyReported)
                continue;
            String text = stash.details + " at " + FindReporter.coordinates(stash.pos);
            if (announced++ < 3)
                FindReporter.announce("Stash Finder", text, notifications.get());
            if (logToStashesTxt.get())
                FindReporter.log("stashes.txt", text);
        }
        while (reportedBlocks.size() > MAX_REPORTED_BLOCKS)
            reportedBlocks.remove(reportedBlocks.iterator().next());
        if (announced > 3)
            ChatUtil.printChat("[Stash Finder] " + (announced - 3) + " additional groups marked.");
        if (announced > 0 && soundAlert.get() && mc.player != null)
            mc.player.playSound(SoundEvents.NOTE_BLOCK_PLING.value(), 0.8f, 1.4f);
    }

    private Stash group(BlockPos startPos, Storage startType) {
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        EnumMap<Storage, Integer> counts = new EnumMap<>(Storage.class);
        List<BlockPos> blocks = new ArrayList<>();
        double minX = startPos.getX(), minY = startPos.getY(), minZ = startPos.getZ();
        double maxX = minX + 1.0D, maxY = minY + 1.0D, maxZ = minZ + 1.0D;
        queue.add(startPos);
        blocks.add(startPos);
        counts.put(startType, 1);

        while (!queue.isEmpty()) {
            BlockPos current = queue.removeFirst();
            for (int chunkX = (current.getX() - 8) >> 4; chunkX <= (current.getX() + 8) >> 4; chunkX++) {
                for (int chunkZ = (current.getZ() - 8) >> 4; chunkZ <= (current.getZ() + 8) >> 4; chunkZ++) {
                    Map<BlockPos, Storage> map = containersByChunk.get(ChunkPos.pack(chunkX, chunkZ));
                    if (map == null)
                        continue;
                    Iterator<Entry<BlockPos, Storage>> iterator = map.entrySet().iterator();
                    while (iterator.hasNext()) {
                        Entry<BlockPos, Storage> entry = iterator.next();
                        BlockPos pos = entry.getKey();
                        if (!withinDistance(pos, current, CLUSTER_DISTANCE))
                            continue;
                        counts.merge(entry.getValue(), 1, Integer::sum);
                        minX = Math.min(minX, pos.getX());
                        minY = Math.min(minY, pos.getY());
                        minZ = Math.min(minZ, pos.getZ());
                        maxX = Math.max(maxX, pos.getX() + 1.0D);
                        maxY = Math.max(maxY, pos.getY() + 1.0D);
                        maxZ = Math.max(maxZ, pos.getZ() + 1.0D);
                        blocks.add(pos);
                        queue.addLast(pos);
                        iterator.remove();
                    }
                }
            }
        }

        int commonStorage = blocks.size() - counts.getOrDefault(Storage.ENDER_CHEST, 0);
        boolean vault = deepVaultHunter.get() && blocks.stream().anyMatch(pos -> {
            if (pos.getY() > vaultMaxY.get() || mc.level == null)
                return false;
            BlockEntity blockEntity = mc.level.getBlockEntity(pos);
            return blockEntity instanceof ShulkerBoxBlockEntity || blockEntity instanceof EnderChestBlockEntity;
        });
        StringJoiner details = new StringJoiner(", ", vault ? "Deep vault (" : "Storage cluster (", ")");
        counts.forEach((type, count) ->
                details.add(count + " " + (count == 1 ? type.singular : type.plural)));
        double centerX = (minX + maxX) * 0.5D;
        double centerY = (minY + maxY) * 0.5D;
        double centerZ = (minZ + maxZ) * 0.5D;
        BlockPos centerPos = blocks.stream()
                .min(Comparator.comparingDouble(pos -> squaredDistanceToCenter(pos, centerX, centerY, centerZ)))
                .orElse(startPos);
        AABB bounds = new AABB(minX - 0.06D, minY - 0.06D, minZ - 0.06D,
                maxX + 0.06D, maxY + 0.06D, maxZ + 0.06D);
        return new Stash(centerPos, bounds, List.copyOf(blocks), commonStorage, vault, details.toString());
    }

    private static boolean withinDistance(BlockPos a, BlockPos b, double distance) {
        double dx = a.getX() - b.getX();
        double dy = a.getY() - b.getY();
        double dz = a.getZ() - b.getZ();
        return dx * dx + dy * dy + dz * dz <= distance * distance;
    }

    private static double squaredDistanceToCenter(BlockPos pos, double cx, double cy, double cz) {
        double dx = pos.getX() + 0.5D - cx;
        double dy = pos.getY() + 0.5D - cy;
        double dz = pos.getZ() + 0.5D - cz;
        return dx * dx + dy * dy + dz * dz;
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        fx.reset();
        projected = false;
        if (mc.player == null || mc.level == null || stashes.isEmpty())
            return;
        float sw = NanoVGManager.getScaledScreenWidth();
        float sh = NanoVGManager.getScaledScreenHeight();
        Color color = markerColor();
        boolean chunkBoxes = !espMode.get().equals("Storage Outline");
        boolean outlines = !espMode.get().equals("Chunk Box");
        double playerX = mc.player.getX(), playerY = mc.player.getY(), playerZ = mc.player.getZ();

        for (Stash stash : stashes) {
            if (chunkBoxes) {
                double dx = stash.pos.getX() + 0.5D - playerX;
                double dy = stash.pos.getY() + 0.5D - playerY;
                double dz = stash.pos.getZ() + 0.5D - playerZ;
                if (dx * dx + dy * dy + dz * dz <= 192.0D * 192.0D) {
                    fx.box3D(stash.bounds.minX, stash.bounds.minY, stash.bounds.minZ,
                            stash.bounds.maxX, stash.bounds.maxY, stash.bounds.maxZ,
                            1.6f, color, 0.85f, sw, sh);
                }
            }
            if (outlines) {
                for (BlockPos block : stash.blocks) {
                    double dx = block.getX() + 0.5D - playerX;
                    double dy = block.getY() + 0.5D - playerY;
                    double dz = block.getZ() + 0.5D - playerZ;
                    if (dx * dx + dy * dy + dz * dz > 96.0D * 96.0D)
                        continue;
                    fx.box3D(block.getX() - 0.015D, block.getY() - 0.015D, block.getZ() - 0.015D,
                            block.getX() + 1.015D, block.getY() + 1.015D, block.getZ() + 1.015D,
                            1.0f, color, 0.6f, sw, sh);
                }
            }
        }
        projected = fx.hasPrimitives();
    }

    @Override
    public void onRenderHud(RenderHudEvent event) {
        if (projected && fx.hasPrimitives())
            Client.nanoVgManager.loadWorldAnchored(fx::draw);
    }

    private Color markerColor() {
        return switch (colorMode.get()) {
            case "Gold" -> RenderColors.STASH_FINDER;
            case "Custom" -> customColor.get();
            default -> RenderColors.LINE;
        };
    }

    private void reset() {
        chunkQueue.clear();
        containersByChunk.clear();
        reportedBlocks.clear();
        stashes = List.of();
        nextScanTime = 0L;
        scanning = false;
        fx.reset();
        projected = false;
    }

    private record Stash(BlockPos pos, AABB bounds, List<BlockPos> blocks,
                         int commonStorage, boolean vault, String details) {
    }

    private enum Storage {
        CHEST("chest", "chests"),
        BARREL("barrel", "barrels"),
        SHULKER("shulker", "shulkers"),
        HOPPER("hopper", "hoppers"),
        FURNACE("furnace", "furnaces"),
        ENDER_CHEST("ender chest", "ender chests");

        private final String singular;
        private final String plural;

        Storage(String singular, String plural) {
            this.singular = singular;
            this.plural = plural;
        }

        static Storage of(BlockEntity blockEntity) {
            return switch (blockEntity) {
                case ChestBlockEntity ignored -> CHEST;
                case BarrelBlockEntity ignored -> BARREL;
                case ShulkerBoxBlockEntity ignored -> SHULKER;
                case HopperBlockEntity ignored -> HOPPER;
                case AbstractFurnaceBlockEntity ignored -> FURNACE;
                case EnderChestBlockEntity ignored -> ENDER_CHEST;
                default -> null;
            };
        }
    }
}
