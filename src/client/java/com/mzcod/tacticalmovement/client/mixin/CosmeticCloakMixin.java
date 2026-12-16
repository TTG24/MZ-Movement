package com.mzcod.tacticalmovement.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mzcod.tacticalmovement.client.cosmetics.Clothing;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.WingsLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// A player's cosmetic cloak is not drawn as the game's wings: ClothingLayer hangs it from the torso, through every pose.
@Mixin(WingsLayer.class)
public abstract class CosmeticCloakMixin {
	@Inject(method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/HumanoidRenderState;FF)V",
		at = @At("HEAD"), cancellable = true)
	private void tacticalMovement$cloak(PoseStack poseStack, SubmitNodeCollector collector, int light, HumanoidRenderState state, float yRot,
		float xRot, CallbackInfo ci) {
		if (state instanceof AvatarRenderState avatar && !com.mzcod.tacticalmovement.client.npc.FakePlayers.is(avatar)
			&& Clothing.asset(state.chestEquipment) != null) {
			ci.cancel();
		}
	}
}
