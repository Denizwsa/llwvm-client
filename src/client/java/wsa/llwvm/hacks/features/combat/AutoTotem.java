package wsa.llwvm.hacks.features.combat;

import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import wsa.llwvm.events.features.UpdateEvent;
import wsa.llwvm.events.features.WorldEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.math.MSTimer;
import wsa.llwvm.utils.value.IntValue;

/**
 * Keeps a Totem of Undying in the offhand by swapping the first totem found in
 * the player inventory into the offhand slot.
 */
public class AutoTotem extends Module {
    @Setting
    private final IntValue delay = new IntValue("Delay", 100, 0, 1000, "ms");

    private final MSTimer swapTimer = new MSTimer();

    public AutoTotem() {
        super("Auto Totem", ModuleCategory.Combat, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public String description() {
        return "Keeps a Totem of Undying in your offhand";
    }

    @Override
    public void onEnable() {
        swapTimer.reset();
    }

    @Override
    public void onDisable() {
        swapTimer.reset();
    }

    @Override
    public void onWorld(WorldEvent event) {
        swapTimer.reset();
    }

    @Override
    public void onUpdate(UpdateEvent event) {
        var player = mc.player;
        var gameMode = mc.gameMode;
        if (player == null || gameMode == null || gameMode.getPlayerMode() == GameType.SPECTATOR)
            return;

        // Let Auto Heal's built-in toggle own the action when it is already enabled.
        if (AutoHeal.isAutoTotemActive())
            return;

        if (mc.gui != null && mc.gui.screen() instanceof ContainerScreen)
            return;

        if (player.getOffhandItem().getItem() == Items.TOTEM_OF_UNDYING)
            return;

        int delayMs = delay.get();
        if (delayMs > 0 && !swapTimer.hasTimePassed(delayMs))
            return;

        int sourceSlot = findTotemSlot(player);
        if (sourceSlot == -1)
            return;

        gameMode.handleContainerInput(player.containerMenu.containerId, sourceSlot, 40,
                ContainerInput.SWAP, player);
        swapTimer.reset();
    }

    private int findTotemSlot(net.minecraft.client.player.LocalPlayer player) {
        int size = Math.min(36, player.getInventory().getContainerSize());
        for (int i = 0; i < size; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack != null && stack.getItem() == Items.TOTEM_OF_UNDYING)
                return i < 9 ? i + 36 : i;
        }
        return -1;
    }
}
