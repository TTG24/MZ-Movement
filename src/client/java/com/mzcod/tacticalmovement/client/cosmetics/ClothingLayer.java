package com.mzcod.tacticalmovement.client.cosmetics;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mzcod.tacticalmovement.client.cosmetics.physics.ClothCloaks;
import com.mzcod.tacticalmovement.client.cosmetics.physics.ClothGarments;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.EquipmentAssetManager;
import net.minecraft.client.resources.model.EquipmentClientInfo;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.EquipmentAsset;

/**
 * Draws a player's cosmetic clothing on the bending body, and the cloak on the torso. Which textures a worn item shows
 * comes from its equipment asset in the server's resource pack, so new cosmetics need nothing here.
 */
public final class ClothingLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	private final EquipmentAssetManager assets;
	private final ClothingModel[][] models = new ClothingModel[ClothingModel.Piece.values().length][2];
	private final CloakModel cloak;

	public ClothingLayer(RenderLayerParent<AvatarRenderState, PlayerModel> renderer, EntityRendererProvider.Context context) {
		super(renderer);
		assets = context.getEquipmentAssets();
		for (ClothingModel.Piece piece : ClothingModel.Piece.values()) {
			models[piece.ordinal()][0] = new ClothingModel(piece, false);
			models[piece.ordinal()][1] = new ClothingModel(piece, true);
		}
		cloak = new CloakModel(context.bakeLayer(ModelLayers.ELYTRA));
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
		if (state.isSpectator) {
			return;
		}
		// shoes over pants, a shirt over the belt
		piece(poseStack, collector, light, state, state.legsEquipment, EquipmentClientInfo.LayerType.HUMANOID_LEGGINGS, ClothingModel.Piece.PANTS, 1);
		piece(poseStack, collector, light, state, state.feetEquipment, EquipmentClientInfo.LayerType.HUMANOID, ClothingModel.Piece.SHOES, 2);
		piece(poseStack, collector, light, state, state.chestEquipment, EquipmentClientInfo.LayerType.HUMANOID, ClothingModel.Piece.SHIRT, 3);
		cloak(poseStack, collector, light, state);
	}

	private void piece(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, ItemStack worn,
		EquipmentClientInfo.LayerType type, ClothingModel.Piece piece, int order) {
		ResourceKey<EquipmentAsset> asset = Clothing.asset(worn);
		if (asset == null) {
			return;
		}
		ClothingModel model = models[piece.ordinal()][state.skin.model() == PlayerModelType.SLIM ? 1 : 0];
		for (EquipmentClientInfo.Layer layer : assets.get(asset).getLayers(type)) {
			collector.order(order).submitModel(model, state, poseStack, RenderTypes.armorCutoutNoCull(layer.getTextureLocation(type)), light,
				OverlayTexture.NO_OVERLAY, state.outlineColor);
		}
		// Its loose parts (a shirt's hem, pants' cuffs) as cloth, in the world (cosmetics.physics)
		if (piece != ClothingModel.Piece.SHOES) {
			for (EquipmentClientInfo.Layer layer : assets.get(asset).getLayers(type)) {
				ClothGarments.submit(poseStack, collector, light, state, getParentModel(), asset, layer.getTextureLocation(type), piece.inflate);
				break;
			}
		}
	}

	private void cloak(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state) {
		ResourceKey<EquipmentAsset> asset = Clothing.asset(state.chestEquipment);
		if (asset == null) {
			return;
		}
		for (EquipmentClientInfo.Layer layer : assets.get(asset).getLayers(EquipmentClientInfo.LayerType.WINGS)) {
			// In the world it is cloth (cosmetics.physics); in a menu, and with the cloth off, the rigid cloak below
			if (ClothCloaks.submit(poseStack, collector, light, state, getParentModel(),
				layer.getTextureLocation(EquipmentClientInfo.LayerType.WINGS))) {
				continue;
			}
			poseStack.pushPose();
			PlayerModel body = getParentModel(); // (posed for this player already: the held items rely on it too)
			body.root().translateAndRotate(poseStack);
			body.body.translateAndRotate(poseStack);
			poseStack.translate(0.0F, 0.0F, 0.125F);
			collector.order(4).submitModel(cloak, state, poseStack,
				RenderTypes.armorCutoutNoCull(layer.getTextureLocation(EquipmentClientInfo.LayerType.WINGS)), light, OverlayTexture.NO_OVERLAY,
				state.outlineColor);
			poseStack.popPose();
		}
	}
}
