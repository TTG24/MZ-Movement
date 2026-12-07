package com.mzcod.tacticalmovement.client.mixin;

import com.mzcod.tacticalmovement.client.BusPlatform;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Each frame, before anything is drawn: a player on a MinecraftZombies bus that's turning turns with it (BusPlatform).
@Mixin(GameRenderer.class)
public abstract class GameRendererBusViewMixin {
	@Inject(method = "render", at = @At("HEAD"))
	private void tacticalMovement$busView(CallbackInfo ci) {
		BusPlatform.frame(Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true));
	}
}
