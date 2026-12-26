package wsa.llwvm.feature.handler;

import wsa.llwvm.game.wrapper.WrapperMinecraft;
import net.minecraft.client.Minecraft;

public abstract class AbstractHandler {
   protected static final WrapperMinecraft MC = new WrapperMinecraft(Minecraft.getInstance());
}
