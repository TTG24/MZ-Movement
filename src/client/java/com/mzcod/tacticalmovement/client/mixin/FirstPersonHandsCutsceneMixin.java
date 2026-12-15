package com.mzcod.tacticalmovement.client.mixin;

import com.mzcod.tacticalmovement.client.cutscene.GameOverCutscene;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// No first-person hand during the game-over cutscene, however it is drawn: shader packs (Iris) draw the hands
// themselves instead of through GameRenderer.renderItemInHand, but both end up here.
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class FirstPersonHandsCutsceneMixin {
	@Inject(method = "submitHandsWithItems", at = @At("HEAD"), cancellable = true)
	private void tacticalMovement$noHandsInCutscene(CallbackInfo ci) {
		if (GameOverCutscene.isActive() && !GameOverCutscene.showsHands()) {
			ci.cancel();
		}
	}

	// Held poses in first person: the own posed body is drawn (its arms hold the items), so the first-person hands sink
	// out of view as the pose blends in, and come back up as it blends out
	@Inject(method = "submitHandsWithItems", at = @At("HEAD"), cancellable = true)
	private void tacticalMovement$handsDownInPose(float partialTicks, com.mojang.blaze3d.vertex.PoseStack poseStack,
		net.minecraft.client.renderer.SubmitNodeCollector collector, net.minecraft.client.renderer.state.level.PlayerRenderState playerState,
		net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState state, CallbackInfo ci) {
		float w = com.mzcod.tacticalmovement.client.animation.FigurePoses.firstPersonWeight();
		if (w >= 0.95F) {
			ci.cancel();
		} else if (w > 0.0F) {
			poseStack.translate(0.0F, -0.9F * w, 0.0F);
		}
	}
}
