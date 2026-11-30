package com.mzcod.tacticalmovement.client.cosmetics;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.util.Mth;

/**
 * The dressing room figure's stance: ready with a pistol. Feet apart with the left one leading, knees bent, leaning in a
 * little, both hands on the gun held low and ahead (so it doesn't hide what is worn on the chest), head up. The arms come
 * from the gun's own pose (GunAnim, aiming down the figure's look); this sets the rest, on top of every other animation.
 */
public final class FigurePose {
	/** The figure's entity id: no real entity has it, so nothing happening to anyone plays on it. */
	public static final int ID = -2_000_000;
	/** How far down the figure aims (degrees): the gun's low ready. */
	public static final float AIM = 34.0F;

	private static final float LEAN = 0.15F;

	private FigurePose() {
	}

	public static void apply(PlayerModel m, ModelPart foreR, ModelPart foreL, ModelPart shinR, ModelPart shinL) {
		// legs: the left forward, the right back and out, both knees soft (a positive shin turn lifts the foot behind)
		leg(m.leftLeg, shinL, -0.46F, -0.09F, 0.58F);
		leg(m.rightLeg, shinR, 0.22F, 0.11F, 0.2F);
		// the hips come down by what the bent knees take off the legs
		float drop = 0.9F;
		// the torso leans in from the hips: it turns about the neck, so it moves forward and down to stay on the legs
		float was = m.body.xRot;
		float back = -12.0F * (Mth.sin(LEAN) - Mth.sin(was)), down = 12.0F * (Mth.cos(was) - Mth.cos(LEAN)) + drop;
		m.body.xRot = LEAN;
		m.body.yRot = 0.0F;
		m.body.zRot = 0.0F;
		for (ModelPart part : new ModelPart[] {m.body, m.head, m.rightArm, m.leftArm}) {
			part.z += back;
			part.y += down;
		}
		m.rightLeg.y += drop;
		m.leftLeg.y += drop;
		// chin up: the eyes ahead, over the gun
		m.head.xRot = 0.08F;
		m.head.yRot = 0.0F;
		// both hands on the grip: the arms brought in towards each other, the supporting one further round
		m.rightArm.yRot = -0.45F;
		m.leftArm.yRot = 0.82F;
		m.leftArm.xRot = m.rightArm.xRot - 0.04F;
		// elbows nearly straight
		foreR.xRot = foreL.xRot = -0.12F;
		foreR.yRot = foreR.zRot = 0.0F;
		foreL.yRot = foreL.zRot = 0.0F;
	}

	private static void leg(ModelPart thigh, ModelPart shin, float forward, float out, float knee) {
		thigh.xRot = forward;
		thigh.yRot = 0.0F;
		thigh.zRot = out;
		shin.xRot = knee;
		shin.yRot = shin.zRot = 0.0F;
	}
}
