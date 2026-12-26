package wsa.llwvm.util;

import wsa.llwvm.game.wrapper.WrapperMinecraft;
import net.minecraft.client.Minecraft;

public interface IMinecraft {
   WrapperMinecraft MC = new WrapperMinecraft(Minecraft.getInstance());
}
