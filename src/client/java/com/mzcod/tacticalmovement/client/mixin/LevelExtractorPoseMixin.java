package com.mzcod.tacticalmovement.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mzcod.tacticalmovement.client.animation.FigurePoses;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Held poses in first person (FigurePoses): the camera's own player is drawn too, as Minecraft does while sleeping, so the
// player can look down at their posed body (its head is hidden: the camera is in it). The flag tells the render state
// extraction that this is the world's draw (the inventory's picture of the player keeps its head).
@Mixin(LevelExtractor.class)
public abstract class LevelExtractorPoseMixin {
	@Inject(method = "extractVisibleEntities", at = @At("HEAD"))
	private void tacticalMovement$worldStart(CallbackInfo ci) {
		FigurePoses.extractingWorld = true;
	}

	@Inject(method = "extractVisibleEntities", at = @At("RETURN"))
	private void tacticalMovement$worldEnd(CallbackInfo ci) {
		FigurePoses.extractingWorld = false;
	}

	@ModifyExpressionValue(method = "extractVisibleEntities",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;isDetached()Z"))
	private boolean tacticalMovement$drawPosedSelf(boolean detached) {
		return detached || FigurePoses.showsOwnBody();
	}
}
