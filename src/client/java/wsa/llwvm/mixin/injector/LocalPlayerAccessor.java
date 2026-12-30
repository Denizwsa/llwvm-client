package wsa.llwvm.mixin.injector;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Input;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(LocalPlayer.class)
public interface LocalPlayerAccessor {
    @Accessor("lastSentInput")
    void krs$setLastSentInput(Input input);

    @Accessor("yRotLast")
    float krs$getYRotLast();

    @Accessor("xRotLast")
    float krs$getXRotLast();

    @Invoker("isSprintingPossible")
    boolean krs$invokeIsSprintingPossible(boolean isFlying);

    @Invoker("isSlowDueToUsingItem")
    boolean krs$invokeIsSlowDueToUsingItem();
}
