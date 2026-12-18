package com.mzcod.tacticalmovement.client.cutscene.body;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mzcod.tacticalmovement.client.cosmetics.Clothing;
import com.mzcod.tacticalmovement.client.cosmetics.physics.Figure;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.resources.model.EquipmentAssetManager;
import net.minecraft.client.resources.model.EquipmentClientInfo;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.equipment.EquipmentAsset;

/**
 * The female figure's arms in first person: the same rounded arm mesh (PartMesh) third person draws, with the skin's sleeve
 * overlay as the same mesh 0.25 px out and a cosmetic shirt's sleeve as a layer of it at the shirt's offset, so the arm you
 * see in your own view matches the body everyone else sees. Placed exactly where the vanilla arm box would be (the hand
 * renderer and every first-person animation pose it as before: AvatarRendererFpArmMixin calls this instead of the box).
 */
public final class FirstPersonFigureArm {
	/** The game's equipment assets (which texture a worn cosmetic shows), caught when the player renderer is built. */
	public static EquipmentAssetManager assets;
	/**
	 * The local player's render state while the hand renderer draws a first-person arm (FirstPersonHandsRendererMixin sets it
	 * around renderPlayerHand), else null: whose figure, skin and worn shirt the arm shows.
	 */
	public static AvatarRenderState state;

	private FirstPersonFigureArm() {
	}

	/**
	 * Whether the local player's first-person arms are drawn as the figure's mesh arms: the single place the rule lives
	 * (the player being drawn has a figure: Figure.of).
	 */
	public static boolean enabled() {
		return PlayerRig.enabled && Figure.active(state);
	}

	/** Submits one first-person arm (its joints worked out now: the model's parts change before the deferred draw). */
	public static void submit(PoseStack poseStack, SubmitNodeCollector collector, PlayerRig.ArmShape a, Identifier skin, int light,
		boolean sleeve) {
		boolean right = a.right();
		// the arm's profile as third person draws this player (the human one for a figure, unless forced either way)
		Figure.Shape figure = Figure.of(state);
		boolean human = Figure.human(figure);
		ResourceKey<EquipmentAsset> asset = state == null ? null : Clothing.asset(state.chestEquipment);
		// the sleeve layer in 3D as in third person (SkinAlpha), unless a cosmetic shirt's sleeve hugs the arm over it
		long[] mask = asset == null ? SkinAlpha.of(skin) : null;
		collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(skin), (pose, vc) -> {
			BodyRig.drawFirstPersonArm(pose, vc, a.shoulder(), a.elbow(), a.hand(), a.front(), a.width(), right, 0, right ? 40 : 32,
				right ? 16 : 48, a.width(), false, light, 64, human, figure);
			if (sleeve) {
				BodyRig.drawFirstPersonSleeve(pose, vc, a.shoulder(), a.elbow(), a.hand(), a.front(), a.width(), right,
					right ? 40 : 48, right ? 32 : 48, light, human, figure, mask);
			}
		});
		// A cosmetic shirt's sleeve over it: the arm mesh at the shirt's offset (as the figure's shirt torso), so it covers the
		// skin and its sleeve layer everywhere. The armour texture paints one 4-wide arm, the left one mirrored.
		if (asset == null || assets == null) {
			return;
		}
		for (EquipmentClientInfo.Layer layer : assets.get(asset).getLayers(EquipmentClientInfo.LayerType.HUMANOID)) {
			collector.order(1).submitCustomGeometry(poseStack, RenderTypes.armorCutoutNoCull(layer.getTextureLocation(EquipmentClientInfo.LayerType.HUMANOID)),
				(pose, vc) -> BodyRig.drawFirstPersonArm(pose, vc, a.shoulder(), a.elbow(), a.hand(), a.front(), a.width(), right,
					BodyRig.SHIRT_OFFSET, 40, 16, 4, !right, light, 32, human, figure));
		}
	}
}
