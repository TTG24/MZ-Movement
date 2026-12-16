package com.mzcod.tacticalmovement.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mzcod.tacticalmovement.client.cosmetics.Clothing;
import com.mzcod.tacticalmovement.client.cosmetics.ClothingModel;
import com.mzcod.tacticalmovement.client.cosmetics.physics.Figure;
import com.mzcod.tacticalmovement.client.cutscene.body.PlayerRig;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.resources.model.EquipmentClientInfo;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// A player's cosmetic clothing is not drawn as straight armour: ClothingLayer draws it on the bending limbs. A female figure
// player's real armour is not drawn as the game's boxes either (the figure's bust, seat and rounded, joined limbs poke
// through them): the same layers (dye, trims, glint) go onto a ClothingModel, drawn as layers of the figure's meshes.
@Mixin(HumanoidArmorLayer.class)
public abstract class CosmeticArmorMixin {
	@Shadow
	@Final
	private EquipmentLayerRenderer equipmentRenderer;

	@Inject(method = "renderArmorPiece", at = @At("HEAD"), cancellable = true)
	private void tacticalMovement$cosmetic(PoseStack poseStack, SubmitNodeCollector collector, ItemStack stack, EquipmentSlot slot, int light,
		HumanoidRenderState state, CallbackInfo ci) {
		if (!(state instanceof AvatarRenderState avatar) || com.mzcod.tacticalmovement.client.npc.FakePlayers.is(avatar)) {
			return;
		}
		if (Clothing.asset(stack) != null) {
			ci.cancel();
			return;
		}
		Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
		if (!PlayerRig.enabled || equippable == null || equippable.slot() != slot || equippable.assetId().isEmpty() || avatar.isBaby
			|| Figure.of(avatar) == null) {
			return;
		}
		ClothingModel.Piece piece = switch (slot) {
			case HEAD -> ClothingModel.Piece.HELMET;
			case CHEST -> ClothingModel.Piece.CHESTPLATE;
			case LEGS -> ClothingModel.Piece.LEGGINGS;
			case FEET -> ClothingModel.Piece.BOOTS;
			default -> null;
		};
		if (piece == null) {
			return;
		}
		ci.cancel();
		ClothingModel model = ClothingModel.armour(piece, avatar.skin != null && avatar.skin.model() == PlayerModelType.SLIM);
		equipmentRenderer.renderLayers(slot == EquipmentSlot.LEGS ? EquipmentClientInfo.LayerType.HUMANOID_LEGGINGS
			: EquipmentClientInfo.LayerType.HUMANOID, equippable.assetId().get(), model, avatar, stack, poseStack, collector, light,
			avatar.outlineColor);
	}
}
