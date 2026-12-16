package com.mzcod.tacticalmovement.client.cosmetics;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.object.equipment.ElytraModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;

/**
 * The cloak: the game's folded wings, but hanging from the torso, which carries every pose (so none of the wings' own
 * crouching or flying). It lifts a little the faster the wearer moves.
 */
final class CloakModel extends ElytraModel {
	private static final float REST = 0.2617994F;
	private final ModelPart left, right;

	CloakModel(ModelPart root) {
		super(root);
		left = root.getChild("left_wing");
		right = root.getChild("right_wing");
	}

	@Override
	public void setupAnim(HumanoidRenderState state) {
		super.setupAnim(state);
		float lift = REST + 0.35F * Math.clamp(state.walkAnimationSpeed, 0.0F, 1.0F);
		left.y = 0.0F;
		right.y = 0.0F;
		left.xRot = lift;
		right.xRot = lift;
		left.yRot = 0.0F;
		right.yRot = 0.0F;
		left.zRot = -REST;
		right.zRot = REST;
	}
}
