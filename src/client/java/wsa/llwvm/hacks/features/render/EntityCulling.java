package wsa.llwvm.hacks.features.render;

import dev.tr7zw.entityculling.EntityCullingModBase;
import dev.tr7zw.entityculling.versionless.Config;
import wsa.llwvm.events.features.TickEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.value.IntValue;

public class EntityCulling extends Module {

    @Setting
    public static final BooleanValue entities = new BooleanValue("Entities", true);

    @Setting
    public static final BooleanValue blockEntities = new BooleanValue("Block Entities", true);

    @Setting
    public static final BooleanValue blockEntityFrustum = new BooleanValue("Block Entity Frustum", true, () -> blockEntities.get());

    @Setting
    public static final BooleanValue tickCulling = new BooleanValue("Tick Culling", true, () -> entities.get());

    @Setting
    public static final IntValue tracingDistance = new IntValue("Tracing Distance", 128, 32, 256, " blocks");

    public EntityCulling() {
        super("Entity Culling", ModuleCategory.Render, Keys.KEY_UNKNOWN, true, true);
    }

    @Override
    public String description() {
        return "Controls bundled EntityCulling async path-tracing visibility checks";
    }

    @Override
    public void onEnable() {
        applyConfig();
    }

    @Override
    public void onDisable() {
        Config config = config();
        if (config == null) return;

        config.skipEntityCulling = true;
        config.skipBlockEntityCulling = true;
        config.tickCulling = false;
    }

    @Override
    public void onTick(TickEvent event) {
        applyConfig();
    }

    private static void applyConfig() {
        Config config = config();
        if (config == null) return;

        config.skipEntityCulling = !entities.get();
        config.skipBlockEntityCulling = !blockEntities.get();
        config.blockEntityFrustumCulling = blockEntityFrustum.get();
        config.tickCulling = tickCulling.get();
        config.tracingDistance = Math.max(16, tracingDistance.get());
    }

    private static Config config() {
        EntityCullingModBase instance = EntityCullingModBase.instance;
        return instance != null ? instance.config : null;
    }
}
