package com.mzcod.tacticalmovement.client.mixin;

import com.mzcod.tacticalmovement.client.KnifeEditor;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Applies the knife editor's runtime offset (move/rotate/flip/scale) to the held first-person item, on top of the
// resource-pack display transform, so the item can be dialled in-game.
@Mixin(ItemStackRenderState.LayerRenderState.class)
public abstract class KnifeEditItemMixin {
	@Inject(method = "applyTransform", at = @At("HEAD"))
	private void tacticalMovement$knifeOffset(PoseStack.Pose localPose, CallbackInfo ci) {
		KnifeEditor.applyPose(localPose);
	}
}