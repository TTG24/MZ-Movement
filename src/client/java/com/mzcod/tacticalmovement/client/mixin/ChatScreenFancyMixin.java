package com.mzcod.tacticalmovement.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mzcod.tacticalmovement.client.ChatFeed;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// The open chat in a zombies game: ChatFeed's floating cards instead of the vanilla lines, its input band instead of the
// grey bar, and the wheel and clicks going to the cards. Outside a game everything is vanilla.
@Mixin(ChatScreen.class)
public abstract class ChatScreenFancyMixin {
	// (26.4: ChatComponent.extractRenderState takes no mouse coordinates anymore; it reads them from the graphics)
	@WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/components/ChatComponent;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;ILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;Z)V"))
	private void tacticalMovement$cards(ChatComponent chat, GuiGraphicsExtractor graphics, Font font, int ticks,
		ChatComponent.DisplayMode mode, boolean insertions, Operation<Void> original) {
		if (ChatFeed.active()) {
			ChatFeed.renderOpen(graphics, font, graphics.mouseX(), graphics.mouseY());
		} else {
			original.call(chat, graphics, font, ticks, mode, insertions);
		}
	}

	@WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;fill(IIIII)V"))
	private void tacticalMovement$inputBar(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1, int colour, Operation<Void> original) {
		if (ChatFeed.active()) {
			ChatFeed.inputBar(graphics, x0, y0, x1, y1);
		} else {
			original.call(graphics, x0, y0, x1, y1, colour);
		}
	}

	@WrapOperation(method = "mouseScrolled", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/components/ChatComponent;scrollChat(I)V"))
	private void tacticalMovement$scroll(ChatComponent chat, int amount, Operation<Void> original) {
		if (ChatFeed.active()) {
			ChatFeed.scroll(amount);
		} else {
			original.call(chat, amount);
		}
	}

	@WrapOperation(method = "mouseClicked", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/components/ChatComponent;captureClickableText(Lnet/minecraft/client/gui/ActiveTextCollector;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V"))
	private void tacticalMovement$click(ChatComponent chat, ActiveTextCollector finder, int screenHeight, int ticks, ChatComponent.DisplayMode mode,
		Operation<Void> original) {
		if (ChatFeed.active()) {
			ChatFeed.findClicked(finder);
		} else {
			original.call(chat, finder, screenHeight, ticks, mode);
		}
	}
}
