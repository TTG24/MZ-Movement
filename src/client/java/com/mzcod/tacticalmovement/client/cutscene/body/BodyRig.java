package com.mzcod.tacticalmovement.client.cutscene.body;

import com.mzcod.tacticalmovement.client.cosmetics.physics.PartMesh;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

/**
 * A player body for cutscenes that bends like a real one: a skeleton (hips, a spine that bends, chest, neck, head; shoulders,
 * elbows, hands; hips, knees, feet) posed by the scene every frame, arms and legs reaching for targets with two-bone IK
 * (the elbow or knee bends to get the hand or foot exactly there), drawn with the player's skin on limbs that bend smoothly
 * at the joint instead of being one stiff box each.
 *
 * <p>The body rides on an ordinary entity (a {@code CutsceneClone}, for the skin, light and culling); its normal model is
 * swapped for this one (see {@code BodyRigRenderMixin}).
 */
public final class BodyRig {
	/** Gives the body's pose for a frame (partialTicks between the last tick and this one). */
	public interface Animator {
		Pose pose(float partialTicks);
	}

	/**
	 * Where the body is and how it is held. Pelvis = the bottom middle of the torso; up = along the spine; front = the way the
	 * chest faces (right = front x up). Hands and feet are where they should end up (world); the poles say which way an elbow or
	 * knee points (world directions; null = the natural way).
	 */
	public static final class Pose {
		public Vec3 pelvis = Vec3.ZERO;
		public Vec3 up = new Vec3(0, 1, 0), front = new Vec3(0, 0, 1);
		/** Spine: bent forward (radians, + = chest toward the front), twisted (about the spine), leaning to the right. */
		public float bend, twist, lean;
		/** Head, from the chest: turned (+ = to the right... about the spine) and pitched (+ = chin down). */
		public float headYaw, headPitch;
		public Vec3 handR, handL, footR, footL;
		public Vec3 elbowR, elbowL, kneeR, kneeL;
		public boolean hideHead, hideArmR, hideArmL, hideBody, hideLegR, hideLegL;

		/** The body's right, from its up and front. */
		public Vec3 right() {
			return front.cross(up).normalize();
		}
	}

	/** Every joint of a posed body (world), and the frames of the pelvis, chest and head. */
	public static final class Joints {
		public Vec3 pelvis, mid, neck, headCenter, eyes;
		public Vec3 pR, pU, pF, mR, mU, mF, cR, cU, cF, hR, hU, hF;
		public Vec3 shoulderR, shoulderL, elbowR, elbowL, handR, handL;
		public Vec3 hipR, hipL, kneeR, kneeL, footR, footL;
		public Vec3 elbowPoleR, elbowPoleL, kneePoleR, kneePoleL;
		public float armWidth;
		/** Where the torso's top is drawn, when not at the neck (a posed player model: the head can sit apart from it). */
		public Vec3 torsoTop;
	}

	public static final double SEG = 0.375; // upper/lower arm and leg (6 px each)
	private static final Map<Integer, Animator> RIGS = new HashMap<>();
	private static final Map<Integer, Boolean> SLIM = new HashMap<>();

	private BodyRig() {
	}

	public static void attach(int entityId, Animator animator) {
		RIGS.put(entityId, animator);
	}

	public static void detach(int entityId) {
		RIGS.remove(entityId);
		SLIM.remove(entityId);
	}

	public static boolean has(int entityId) {
		return RIGS.containsKey(entityId);
	}

	/** The body's joints this frame (null if it has no rig). */
	public static Joints joints(int entityId, float partialTicks) {
		Animator a = RIGS.get(entityId);
		return a == null ? null : solve(a.pose(partialTicks), SLIM.getOrDefault(entityId, false));
	}

	// ------------------------------------------------------------------------------------------------------ the skeleton

	/** Turns v about the axis k (unit) by a radians. */
	public static Vec3 rot(Vec3 v, Vec3 k, double a) {
		double c = Math.cos(a), s = Math.sin(a);
		return v.scale(c).add(k.cross(v).scale(s)).add(k.scale(k.dot(v) * (1 - c)));
	}

	private static Vec3 avg(Vec3 a, Vec3 b) {
		Vec3 m = a.add(b);
		return m.lengthSqr() < 1.0E-8 ? a : m.normalize();
	}

	public static Joints solve(Pose p, boolean slim) {
		Joints j = new Joints();
		j.armWidth = slim ? 3 : 4;
		Vec3 u = p.up.normalize();
		Vec3 f = p.front.subtract(u.scale(p.front.dot(u))).normalize();
		Vec3 r = f.cross(u).normalize();
		j.pelvis = p.pelvis;
		j.pR = r;
		j.pU = u;
		j.pF = f;
		// The chest: bent forward (about the right axis), twisted, leaned
		Vec3 cU = rot(u, r, -p.bend), cF = rot(f, r, -p.bend), cR = r;
		cF = rot(cF, cU, p.twist);
		cR = rot(cR, cU, p.twist);
		cU = rot(cU, cF, p.lean);
		cR = rot(cR, cF, p.lean);
		j.cR = cR;
		j.cU = cU;
		j.cF = cF;
		// The spine bends in the middle: the lower half goes up the pelvis, the upper half up the chest
		j.mid = p.pelvis.add(u.scale(0.375));
		j.neck = j.mid.add(cU.scale(0.375));
		j.mU = avg(u, cU);
		j.mF = avg(f, cF);
		j.mR = j.mF.cross(j.mU).normalize();
		// The head: turned, then pitched
		Vec3 hF = rot(cF, cU, -p.headYaw), hR = rot(cR, cU, -p.headYaw), hU = cU;
		hU = rot(hU, hR, -p.headPitch);
		hF = rot(hF, hR, -p.headPitch);
		j.hR = hR;
		j.hU = hU;
		j.hF = hF;
		j.headCenter = j.neck.add(hU.scale(0.25));
		j.eyes = j.neck.add(hU.scale(0.25)).add(hF.scale(0.05));
		// Arms from the shoulders (the top of the arm, at the side of the chest)
		double armOff = (4 + j.armWidth / 2.0) / 16.0;
		j.shoulderR = j.neck.add(cR.scale(armOff)).subtract(cU.scale(0.06));
		j.shoulderL = j.neck.subtract(cR.scale(armOff)).subtract(cU.scale(0.06));
		j.elbowPoleR = p.elbowR != null ? p.elbowR : cF.scale(-1).add(cR.scale(0.3));
		j.elbowPoleL = p.elbowL != null ? p.elbowL : cF.scale(-1).subtract(cR.scale(0.3));
		Vec3 handR = p.handR != null ? p.handR : j.shoulderR.subtract(cU.scale(0.74));
		Vec3 handL = p.handL != null ? p.handL : j.shoulderL.subtract(cU.scale(0.74));
		Vec3[] ar = ik(j.shoulderR, handR, j.elbowPoleR), al = ik(j.shoulderL, handL, j.elbowPoleL);
		j.elbowR = ar[0];
		j.handR = ar[1];
		j.elbowL = al[0];
		j.handL = al[1];
		// Legs from the hips
		j.hipR = p.pelvis.add(r.scale(0.125));
		j.hipL = p.pelvis.subtract(r.scale(0.125));
		j.kneePoleR = p.kneeR != null ? p.kneeR : f;
		j.kneePoleL = p.kneeL != null ? p.kneeL : f;
		Vec3 footR = p.footR != null ? p.footR : j.hipR.subtract(u.scale(0.74));
		Vec3 footL = p.footL != null ? p.footL : j.hipL.subtract(u.scale(0.74));
		Vec3[] lr = ik(j.hipR, footR, j.kneePoleR), ll = ik(j.hipL, footL, j.kneePoleL);
		j.kneeR = lr[0];
		j.footR = lr[1];
		j.kneeL = ll[0];
		j.footL = ll[1];
		return j;
	}

	/** Two bones of SEG each from a to the target t, the middle joint bending toward the pole: {middle joint, end}. */
	public static Vec3[] ik(Vec3 a, Vec3 t, Vec3 pole) {
		Vec3 d = t.subtract(a);
		double len = d.length();
		Vec3 n = len < 1.0E-5 ? new Vec3(0, -1, 0) : d.scale(1 / len);
		double reach = Math.min(Math.max(len, 0.02), SEG * 2 - 1.0E-4);
		double along = reach / 2;
		double h = Math.sqrt(Math.max(0, SEG * SEG - along * along));
		Vec3 side = pole.subtract(n.scale(pole.dot(n)));
		if (side.lengthSqr() < 1.0E-8) {
			side = Math.abs(n.y) < 0.9 ? new Vec3(0, 1, 0).subtract(n.scale(n.y)) : new Vec3(1, 0, 0).subtract(n.scale(n.x));
		}
		side = side.normalize();
		Vec3 mid = a.add(n.scale(along)).add(side.scale(h));
		return new Vec3[] {mid, a.add(n.scale(reach))};
	}

	// ------------------------------------------------------------------------------------------------------ drawing

	/** Draws the rigged body instead of the normal player model. */
	public static void submit(AvatarRenderState state, PoseStack poseStack, SubmitNodeCollector collector) {
		Animator a = RIGS.get(state.id);
		if (a == null) {
			return;
		}
		boolean slim = state.skin.model() == PlayerModelType.SLIM;
		SLIM.put(state.id, slim);
		float pt = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Pose p = a.pose(pt);
		Joints j = solve(p, slim);
		Vec3 origin = new Vec3(state.x, state.y, state.z);
		int light = state.lightCoords;
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(state.skin.body().texturePath()),
			(pose, vc) -> draw(new Out(pose, vc, origin, light), j, p, new Look(state.showHat, state.showJacket, state.showRightSleeve,
				state.showLeftSleeve, state.showRightPants, state.showLeftPants, false)));
	}

	/** Which layers to draw: the outer ones (player skins), whether left limbs reuse the right ones mirrored (mobs). */
	private record Look(boolean hat, boolean jacket, boolean sleeveR, boolean sleeveL, boolean pantsR, boolean pantsL, boolean mirrorLeft) {
	}

	private static final net.minecraft.resources.Identifier MOB_EYES = com.mzcod.tacticalmovement.TacticalMovement.id(
		"textures/entity/zombie_eyes.png");

	/**
	 * Draws a player body from joints already worked out (in whatever space `pose` maps from), into the model's own
	 * buffer: show = {head, body, right arm, left arm, right leg, left leg, hat, jacket, right sleeve, left sleeve,
	 * right pants, left pants}.
	 */
	public static void drawPlayer(PoseStack.Pose pose, VertexConsumer vc, Joints j, boolean[] show, int light, int overlay, int color) {
		Pose p = new Pose();
		p.hideHead = !show[0];
		p.hideBody = !show[1];
		p.hideArmR = !show[2];
		p.hideArmL = !show[3];
		p.hideLegR = !show[4];
		p.hideLegL = !show[5];
		// a figure player's own skin gets the soft skin shading (Out.vertex)
		softSkin = meshShape != null;
		maleSkin = softSkin && male() != null;
		uprightNormals = true;
		try {
			draw(new Out(pose, vc, Vec3.ZERO, light, overlay, color), j, p,
				new Look(show[6], show[7], show[8], show[9], show[10], show[11], false));
		} finally {
			softSkin = false;
			maleSkin = false;
			uprightNormals = false;
		}
	}

	/**
	 * One piece of clothing (a cosmetic, or a figure player's armour) over a body with these joints, from a 64x32 texture in
	 * the game's armour layout (the left arm and leg are the right ones mirrored); show as for {@link #drawPlayer}. Arms are
	 * drawn as wide as the body's own. On the female figure (meshShape set) every part is a layer of that part's mesh, the
	 * piece's own distance out (Piece.torso / limbs), so nothing of the rounded body, its bust or seat can poke through.
	 */
	public static void drawClothing(PoseStack.Pose pose, VertexConsumer vc, Joints j, boolean[] show,
		com.mzcod.tacticalmovement.client.cosmetics.ClothingModel.Piece piece, int light, int overlay, int color) {
		uprightNormals = true;
		try {
			drawPiece(pose, vc, j, show, piece, light, overlay, color);
		} finally {
			uprightNormals = false;
		}
	}

	private static void drawPiece(PoseStack.Pose pose, VertexConsumer vc, Joints j, boolean[] show,
		com.mzcod.tacticalmovement.client.cosmetics.ClothingModel.Piece piece, int light, int overlay, int color) {
		Out o = new Out(pose, vc, Vec3.ZERO, light, overlay, color, 32);
		float inf = piece.inflate;
		boolean mesh = meshShape != null;
		if (piece == com.mzcod.tacticalmovement.client.cosmetics.ClothingModel.Piece.HELMET) {
			// the head and the hat layer over it, as the game's helmet (1 px out, its hat layer 0.5 px further)
			if (show[0]) {
				Section[] head = {new Section(j.neck.add(j.hU.scale(0.5)), j.hR, j.hU, j.hF, 0), new Section(j.neck, j.hR, j.hU, j.hF, 8)};
				if (mesh) {
					emitMapped(o, head, HEAD[detail].get(null), piece.limbs, true, true, 0, 0, 8, false);
					emitMapped(o, head, HEAD[detail].get(null), piece.limbs + HAT_OFFSET, true, true, 32, 0, 8, false);
				} else {
					box(o, head, 8, 8, 8, 0, 0, inf, true, true);
					box(o, head, 8, 8, 8, 32, 0, inf + HAT_OFFSET, true, true);
				}
			}
			return;
		}
		// (the leggings texture paints the waist on the body part; shoes and boots have none)
		boolean torso = piece != com.mzcod.tacticalmovement.client.cosmetics.ClothingModel.Piece.SHOES
			&& piece != com.mzcod.tacticalmovement.client.cosmetics.ClothingModel.Piece.BOOTS;
		if (show[1] && torso) {
			if (mesh) {
				// a shirt or chestplate open at the bottom (it hangs over the pants), pants and leggings closed under the torso
				meshTorso(o, j, piece.torso, !piece.arms(), 16);
			} else {
				box(o, torso(j), 8, 8, 4, 16, 16, inf, true, !joinLimbs);
			}
		}
		if (piece.arms()) {
			Section[] armR = armSections(j, true);
			Section[] armL = armSections(j, false);
			if (mesh) {
				// sleeves as layers of the arms' meshes (the left one wearing the right one's texture mirrored), 4 px of
				// texture across even on a slim arm, as the box sleeve
				if (show[2]) {
					meshArm(o, j, armR, true, j.armWidth, piece.limbs, 40, 16, 4, false);
				}
				if (show[3]) {
					meshArm(o, j, armL, false, j.armWidth, piece.limbs, 40, 16, 4, true);
				}
				return;
			}
			if (show[2]) {
				box(o, armR, j.armWidth, 4, 4, 40, 16, inf, true, true);
			}
			if (show[3]) {
				box(o, mirror(armL), j.armWidth, 4, 4, 40, 16, inf, true, true);
			}
			return;
		}
		if (mesh) {
			// the figure's pants legs, shoes, leggings and boots: layers of the legs' meshes, as the torso's
			if (show[4]) {
				meshLeg(o, j, true, piece.limbs, !joinLimbs, 0, 16, false);
			}
			if (show[5]) {
				meshLeg(o, j, false, piece.limbs, !joinLimbs, 0, 16, true);
			}
			return;
		}
		if (show[4]) {
			box(o, legSections(j, true), 4, 4, 0, 16, inf);
		}
		if (show[5]) {
			box(o, mirror(legSections(j, false)), 4, 4, 0, 16, inf);
		}
	}

	/** The garment parts {@link #garmentSections} can give: the torso, each arm, each leg. */
	public enum GarmentPart { TORSO, ARM_R, ARM_L, LEG_R, LEG_L }

	/**
	 * A garment part's sections as drawClothing builds them (left limbs mirrored the same way), as plain floats for the cloth
	 * physics: 13 a section (centre, right, up and front axes, texture row), in the joints' space.
	 */
	public static float[] garmentSections(Joints j, GarmentPart part) {
		Section[] s = switch (part) {
			case TORSO -> torso(j);
			case ARM_R -> armSections(j, true);
			case ARM_L -> mirror(armSections(j, false));
			case LEG_R -> legSections(j, true);
			case LEG_L -> mirror(legSections(j, false));
		};
		float[] out = new float[s.length * 13];
		for (int i = 0; i < s.length; i++) {
			Section x = s[i];
			int k = i * 13;
			out[k] = (float) x.c.x; out[k + 1] = (float) x.c.y; out[k + 2] = (float) x.c.z;
			out[k + 3] = (float) x.r.x; out[k + 4] = (float) x.r.y; out[k + 5] = (float) x.r.z;
			out[k + 6] = (float) x.u.x; out[k + 7] = (float) x.u.y; out[k + 8] = (float) x.u.z;
			out[k + 9] = (float) x.f.x; out[k + 10] = (float) x.f.y; out[k + 11] = (float) x.f.z;
			out[k + 12] = x.row;
		}
		return out;
	}

	/** Torso: neck, the middle of the spine, the pelvis; in human mode a section every pixel, narrowed at the waist. */
	private static Section[] torso(Joints j) {
		Vec3 top = j.torsoTop != null ? j.torsoTop : j.neck;
		Vec3[] pf = pelvisFrame(j);
		Vec3 pR = pf[0], pU = pf[1], pF = pf[2];
		if (!humanBody) {
			return new Section[] {new Section(top, j.cR, j.cU, j.cF, 0), new Section(j.mid, j.mR, j.mU, j.mF, 6),
				new Section(j.pelvis, pR, pU, pF, 12)};
		}
		Section[] s = new Section[13];
		for (int row = 0; row <= 12; row++) {
			boolean upper = row <= 6;
			double t = upper ? row / 6.0 : (row - 6) / 6.0;
			Vec3 c = upper ? top.lerp(j.mid, t) : j.mid.lerp(j.pelvis, t);
			Vec3 r = (upper ? j.cR.lerp(j.mR, t) : j.mR.lerp(pR, t)).normalize();
			Vec3 u = (upper ? j.cU.lerp(j.mU, t) : j.mU.lerp(pU, t)).normalize();
			Vec3 f = (upper ? j.cF.lerp(j.mF, t) : j.mF.lerp(pF, t)).normalize();
			// the right and front axes are scaled: box() and the cloth draw a section r * half-width across, f * half-depth deep
			s[row] = new Section(c, r.scale(waistWidth(row)), u, f.scale(waistDepth(row)), row);
		}
		return s;
	}

	/**
	 * Debug (/tacticaledbg human): a human body's proportions on the skin's boxes, the skin's pixels where they were: the
	 * torso an hourglass (shoulders, a narrower waist, wider hips), the legs widening at the top to meet the hips and shaped
	 * thigh, knee, calf and ankle, the arms tapering from the shoulder to the wrist. Every part is the same sections drawn
	 * with their right and front axes scaled, so clothing (rigid and cloth) follows the same shape.
	 */
	public static boolean humanBody;

	/** The torso's width at row (share of its 8 pixels): BodyProfile's, in human mode. */
	public static float waistWidth(float row) {
		com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.Male m = male();
		return m != null ? m.width(row) : com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.width(row, humanBody);
	}

	/**
	 * The male body's proportions for this draw, or null: set while a male player's body is drawn (meshShape is their
	 * Figure.Shape) or their first-person arm (fpMale), and only with the human profile on (/tacticaledbg human off gives
	 * every body the plain box proportions).
	 */
	static com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.Male male() {
		if (!humanBody) {
			return null;
		}
		if (meshShape instanceof com.mzcod.tacticalmovement.client.cosmetics.physics.Figure.Shape f && f.male()) {
			return f.maleBody();
		}
		return fpMale;
	}

	/** The male body's arm heights (biceps, triceps) for this draw, or null (see male()). */
	private static PartMesh.Heights maleArm() {
		if (!humanBody) {
			return null;
		}
		if (meshShape instanceof com.mzcod.tacticalmovement.client.cosmetics.physics.Figure.Shape f && f.male()) {
			return f.arm;
		}
		return fpMale != null ? fpArm : null;
	}

	/** The local male player's body and arm heights while their first-person arm is drawn (drawFirstPersonArm). */
	private static com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.Male fpMale;
	private static PartMesh.Heights fpArm;

	/** The torso's depth at row (share of its 4 pixels). */
	public static float waistDepth(float row) {
		com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.Male m = male();
		return m != null ? m.depth(row) : com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.depth(row, humanBody);
	}

	/** How much wider the hips are than the box, which the legs' tops match. */
	public static float hipWidth() {
		com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.Male m = male();
		return m != null ? m.hipWidth() : com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.hipWidth(humanBody);
	}

	private static float legWidth(float row) {
		com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.Male m = male();
		return m != null ? m.legWidth(row) : com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.legWidth(row, humanBody);
	}

	private static float legDepth(float row) {
		com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.Male m = male();
		return m != null ? m.legDepth(row) : com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.legDepth(row, humanBody);
	}

	private static float armWidth(float row) {
		com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.Male m = male();
		return m != null ? m.armWidth(row) : com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.armWidth(row, humanBody);
	}

	/**
	 * When set, the body is drawn from smooth meshes (PartMesh): the torso with these heights (the debug figure's shape: the
	 * local figure player; PlayerRig and GarmentPhysics set it around their draws), the head, arms and legs with their human
	 * profiles. Each layer (skin, its outer layer, pants, a shirt) is the same mesh pushed out a fixed amount along its normals,
	 * so no layer can cross another.
	 */
	public static PartMesh.Heights meshShape;
	/** How far out (pixels) each layer of the torso mesh is drawn: the skin's outer layer, pants, a shirt. */
	public static final float JACKET_OFFSET = 0.25F, PANTS_OFFSET = 0.5F, SHIRT_OFFSET = 0.75F;
	/**
	 * A part's meshes and what each was last built from: rebuilt only when the human flag or the heights' version change (the
	 * figure's bounce bumps the version while it moves), so a frame's several layers share one build. A part with heights
	 * (each figure player's own torso and legs) keeps a mesh per heights, so several figure players on screen do not rebuild
	 * each other's meshes every frame, and one whose bounce is at rest is not rebuilt at all; forgotten with the player's
	 * Figure.Shape (weak keys). Parts without heights share one mesh.
	 */
	private static final class Slot {
		private final java.util.function.Supplier<PartMesh> make;
		/** The part's profile, plain [0] and human [1]. */
		final PartMesh.Profile[] profiles;
		/** The part's profile on the male body (null: the human one, as the head's). */
		private final java.util.function.Function<com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.Male, PartMesh.Profile> maleProfile;
		private final Built shared;
		private final java.util.Map<PartMesh.Heights, Built> perHeights = new java.util.WeakHashMap<>();
		/** At most this many meshes kept per part and level (each figure player drawn at that level has one). */
		private static final int MAX_KEPT = 48;

		Slot(java.util.function.Supplier<PartMesh> make, PartMesh.Profile plain, PartMesh.Profile human) {
			this(make, plain, human, null);
		}

		Slot(java.util.function.Supplier<PartMesh> make, PartMesh.Profile plain, PartMesh.Profile human,
			java.util.function.Function<com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.Male, PartMesh.Profile> maleProfile) {
			this.make = make;
			this.profiles = new PartMesh.Profile[] {plain, human};
			this.maleProfile = maleProfile;
			this.shared = new Built(make.get());
		}

		/** The profile to build with this draw: the male body's (cached per muscle, no allocation), else plain or human. */
		private PartMesh.Profile profile() {
			com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.Male m = maleProfile == null ? null : male();
			return m != null ? maleProfile.apply(m) : profiles[humanBody ? 1 : 0];
		}

		PartMesh get(PartMesh.Heights h) {
			Built b = shared;
			if (h != null) {
				b = perHeights.get(h);
				if (b == null) {
					if (perHeights.size() >= MAX_KEPT) {
						perHeights.clear(); // a safety net: only ever a few figure players are drawn at one level
					}
					b = new Built(make.get());
					perHeights.put(h, b);
				}
			}
			int v = h == null ? 0 : h.version();
			PartMesh.Profile p = profile();
			if (!b.built || b.profile != p || b.version != v) {
				b.mesh.build(p, h);
				b.built = true;
				b.profile = p;
				b.version = v;
			}
			return b.mesh;
		}
	}

	/** One built mesh of a Slot (it must not hold its heights: they are the weak key). */
	private static final class Built {
		final PartMesh mesh;
		boolean built;
		/** The profile it was built from (plain, human or a male body's): a different one this draw rebuilds it. */
		PartMesh.Profile profile;
		int version;

		Built(PartMesh mesh) {
			this.mesh = mesh;
		}
	}

	private static PartMesh sealed(PartMesh m, boolean top, boolean bottom) {
		m.seal(top, bottom);
		return m;
	}

	/** The torso (its bottom row a seam onto the legs' tops), the head, each arm (its corners against the torso sharp at the
	 * shoulder) and each leg (on the torso's 0.25 grid, so its top ring lands point for point on the torso's bottom ring). */
	/**
	 * How finely the figure meshes are drawn this draw: HIGH close up (the dressing room, first person, your own player in
	 * third person), MEDIUM a little way off, LOW far off. The finest grid is about 40 000 vertices for a dressed figure and
	 * a vanilla player a few hundred, so a server full of figures at full detail cost frames for detail nobody could see.
	 * PlayerRig sets it per player from the camera's distance; the torso and the legs always share a level, so the legs'
	 * tops still land on the torso's bottom ring point for point.
	 */
	public static final int HIGH = 0, MEDIUM = 1, LOW = 2;
	public static int detail = HIGH;
	/** Ring step and row step (pixels) of the torso and legs, and of the arms and head, per level. */
	private static final float[] BODY_STEP = {0.25F, 0.5F, 1F}, BODY_ROWS = {0.5F, 1F, 1F}, LIMB_STEP = {0.5F, 1F, 1F};

	private static Slot[] levels(java.util.function.IntFunction<Slot> make) {
		return new Slot[] {make.apply(HIGH), make.apply(MEDIUM), make.apply(LOW)};
	}

	private static final Slot[] TORSO = levels(l -> new Slot(() -> sealed(new PartMesh(8, 4, 12, BODY_STEP[l], BODY_ROWS[l]), false, true), com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.torso(false),
		com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.torso(true), com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.Male::torso));
	private static final Slot[] HEAD = levels(l -> new Slot(() -> new PartMesh(8, 8, 8, LIMB_STEP[l]), com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.head(false),
		com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.head(true)));
	private static final Slot[] ARM4_R = levels(l -> arm(4, true, l)), ARM4_L = levels(l -> arm(4, false, l)), ARM3_R = levels(l -> arm(3, true, l)),
		ARM3_L = levels(l -> arm(3, false, l));
	private static final Slot[] LEG_R = levels(l -> leg(true, l)), LEG_L = levels(l -> leg(false, l));
	/** The left leg built as a right-leg mesh with the left leg's heights reflected: drawn mirrored it is exactly the left leg,
	 * wearing the right leg's texture mirrored (the armour layout, old skins). */
	private static final Slot[] LEG_LM = levels(l -> leg(true, l));

	private static Slot arm(float w, boolean right, int level) {
		return new Slot(() -> new PartMesh(w, 4, 12, LIMB_STEP[level]), com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.arm(false, right), com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.arm(true, right),
			m -> m.arm(right));
	}

	private static Slot leg(boolean right, int level) {
		return new Slot(() -> sealed(new PartMesh(4, 4, 12, BODY_STEP[level], BODY_ROWS[level]), true, false), com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.leg(false, right),
			com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.leg(true, right), m -> m.leg(right));
	}

	/** The legs' heights: the figure's seat carried on down the thighs when the torso has the figure's, else none. */
	private static PartMesh.Heights legShape(boolean right) {
		// the SAME player's legs as the torso being drawn (each figure player has its own Figure.Shape)
		return meshShape instanceof com.mzcod.tacticalmovement.client.cosmetics.physics.Figure.Shape f ? (right ? f.legR : f.legL) : null;
	}

	/** The heights of LEG_LM (the left leg's, reflected), or none without the figure. */
	private static PartMesh.Heights legShapeMirrored() {
		return meshShape instanceof com.mzcod.tacticalmovement.client.cosmetics.physics.Figure.Shape f ? f.legLMirrored : null;
	}

	/**
	 * One layer of the torso mesh (offset pixels out), mapped onto the posed torso's sections (SectionMapper: smooth through a
	 * bend or a lean). v0: the texture's torso origin row (16; the skin's outer layer 32). bottomCap: the torso's underside
	 * (under the joined legs only a safety net: their tops cover it).
	 */
	private static void meshTorso(Out o, Joints j, float offset, boolean bottomCap, float v0) {
		PartMesh torso = TORSO[detail].get(meshShape);
		hipSeam(torso, hipSeamMirrorLeft);
		emitMapped(o, torso(j), torso, offset, true, bottomCap, 16, v0, 8, false);
	}

	/** Whether this draw's left leg is a mirrored right-leg mesh (old skins and the armour layout), so the hip seam maps
	 * the torso's left half onto it reflected (set by draw and drawMeshLayer around their draws). */
	private static boolean hipSeamMirrorLeft;

	/** The hip seam's normal averaging (HipSeam) for this draw's meshes: the torso, and both legs as meshLeg draws them
	 * (the left one mirrored when this draw mirrors it), their sockets a leg offset apart as legSections places them. */
	private static void hipSeam(PartMesh torsoMesh, boolean leftMirrored) {
		PartMesh legR = (LEG_R)[detail].get(legShape(true));
		PartMesh legL = leftMirrored ? (LEG_LM)[detail].get(legShapeMirrored()) : (LEG_L)[detail].get(legShape(false));
		HipSeam.apply(torsoMesh, legR, legL,
			com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSurface.LEG_OFFSET * hipWidth(), leftMirrored);
	}

	/** One layer of a leg's mesh: the figure's legs carry the seat on down from the torso. mirror: the right leg's texture
	 * and mesh mirrored onto the left leg (the armour layout and old skins paint one leg for both). */
	private static void meshLeg(Out o, Joints j, boolean right, float offset, boolean capTop, float u0, float v0, boolean mirror) {
		// a mirrored leg (the left one wearing the right one's texture) is LEG_LM drawn mirrored: the left leg's own shape
		PartMesh mesh = mirror ? (right ? LEG_L : LEG_LM)[detail].get(right ? legShape(false) : legShapeMirrored())
			: (right ? LEG_R : LEG_L)[detail].get(legShape(right));
		hipSeam(TORSO[detail].get(meshShape), mirror && !right);
		if (!joinLimbs || j.pR == null) {
			emitMapped(o, legSections(j, right), mesh, offset, capTop, true, u0, v0, 4, mirror);
			return;
		}
		// joined: each point a blend of the pelvis (the torso carried on down) and the leg's own pose, the seat held by the
		// pelvis longest (LimbBlend), so the hip bends without dragging the seat along
		Section[] leg = shapeLimb(right ? limb(j.hipR, j.kneeR, j.footR, j.kneePoleR) : limb(j.hipL, j.kneeL, j.footL, j.kneePoleL), true);
		Vec3 socket = j.pelvis.add(j.pR.scale((right ? 1 : -1) * com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSurface.LEG_OFFSET * hipWidth() / 16.0));
		BODY_FRAME[0] = (float) socket.x; BODY_FRAME[1] = (float) socket.y; BODY_FRAME[2] = (float) socket.z;
		Vec3[] pf = pelvisFrame(j);
		BODY_FRAME[3] = (float) pf[0].x; BODY_FRAME[4] = (float) pf[0].y; BODY_FRAME[5] = (float) pf[0].z;
		BODY_FRAME[6] = (float) pf[1].x; BODY_FRAME[7] = (float) pf[1].y; BODY_FRAME[8] = (float) pf[1].z;
		BODY_FRAME[9] = (float) pf[2].x; BODY_FRAME[10] = (float) pf[2].y; BODY_FRAME[11] = (float) pf[2].z;
		// the male body's hips blend over its own zones (LimbBlend.MALE_*: no full seat to keep the back of the hip round)
		com.mzcod.tacticalmovement.client.cosmetics.physics.LimbBlend lb = male() != null ? MALE_BLEND : BLEND;
		lb.set(BODY_FRAME, sectionFloats(leg), leg.length, 2 * legDepth(0));
		blend = lb;
		try {
			emitPlaced(o, mesh, offset, capTop, true, u0, v0, 4, mirror);
		} finally {
			blend = null;
		}
	}

	/** The legs' hip blend zones (pixels down the leg, the figure's): the front goes over to the thigh within rows 0-2
	 * and the seat's back within rows 1-4 (LimbBlend's own defaults are 0-1 and 1-3), so the inner and top thigh rows
	 * wrap up into the pelvis frame over more rows, the way the knee and elbow joins do: no flat cut is left where the
	 * thigh meets the torso's bottom when the legs swing or spread. */
	public static final float LEG_FRONT_END = 2F, LEG_BACK_START = 1F, LEG_BACK_END = 4F;
	private static final com.mzcod.tacticalmovement.client.cosmetics.physics.LimbBlend BLEND = new com.mzcod.tacticalmovement.client.cosmetics.physics.LimbBlend().legZones(com.mzcod.tacticalmovement.client.cosmetics.physics.LimbBlend.FRONT_START, LEG_FRONT_END, LEG_BACK_START, LEG_BACK_END);
	private static final com.mzcod.tacticalmovement.client.cosmetics.physics.LimbBlend MALE_BLEND = new com.mzcod.tacticalmovement.client.cosmetics.physics.LimbBlend().legZones(com.mzcod.tacticalmovement.client.cosmetics.physics.LimbBlend.FRONT_START, com.mzcod.tacticalmovement.client.cosmetics.physics.LimbBlend.MALE_FRONT_END,
		com.mzcod.tacticalmovement.client.cosmetics.physics.LimbBlend.MALE_BACK_START, com.mzcod.tacticalmovement.client.cosmetics.physics.LimbBlend.MALE_BACK_END);
	private static final float[] THIGH_R = new float[3], THIGH_L = new float[3];

	/**
	 * The pelvis's frame {right, up, front} the torso's bottom and the legs hang from. On the mesh body with joined limbs it
	 * turns under with the thighs in a deep bend (a squat or the tactical crouch: LimbBlend.pelvisTilt), so the hip itself
	 * never has to bend 140 degrees; otherwise the model's own.
	 */
	private static final Vec3[] PELVIS = new Vec3[3];

	private static Vec3[] pelvisFrame(Joints j) {
		PELVIS[0] = j.pR;
		PELVIS[1] = j.pU;
		PELVIS[2] = j.pF;
		if (meshShape == null || !joinLimbs || j.pR == null || j.kneeR == null || j.kneeL == null || j.hipR == null || j.hipL == null) {
			return PELVIS;
		}
		Vec3 a = j.kneeR.subtract(j.hipR), b = j.kneeL.subtract(j.hipL);
		THIGH_R[0] = (float) a.x; THIGH_R[1] = (float) a.y; THIGH_R[2] = (float) a.z;
		THIGH_L[0] = (float) b.x; THIGH_L[1] = (float) b.y; THIGH_L[2] = (float) b.z;
		float t = com.mzcod.tacticalmovement.client.cosmetics.physics.LimbBlend.pelvisTilt((float) j.pU.x, (float) j.pU.y, (float) j.pU.z, (float) j.pF.x, (float) j.pF.y,
			(float) j.pF.z, THIGH_R, THIGH_L);
		if (t == 0) {
			return PELVIS;
		}
		double c = Math.cos(t), s = Math.sin(t);
		PELVIS[1] = j.pU.scale(c).subtract(j.pF.scale(s));
		PELVIS[2] = j.pF.scale(c).add(j.pU.scale(s));
		return PELVIS;
	}
	private static final float[] BODY_FRAME = new float[12];

	// ---- the crotch web ----
	/** How far down (pixels below the torso's bottom row) the web bridges onto the thighs, how far its rim side drops
	 * per pixel of that bridge (the rest of the drop is the lerp onto the thighs' own front-top edges), and how far
	 * its top edge stands proud of the torso's bottom rim (in front of the legs' top ring's front edge, so neither
	 * pokes through the stitch). */
	private static final float WEB_BRIDGE = 2.5F, WEB_HANG = 0.55F, WEB_TUCK = 0.3F;
	/** How far up the torso's front the web's top row overlaps it (pixels above the bottom rim), so the stitch hides
	 * under the torso and the vulva's paint runs on over the web instead of breaking at the rim. */
	private static final float WEB_UP = 0.8F;
	/** The web's grid: across the torso's bottom front edge (its ring's front points) and down the bridge. */
	private static final int WEB_COLS = 33, WEB_ROWS = 8;
	private static final float[] WEB_POS = new float[WEB_COLS * WEB_ROWS * 3], WEB_NOR = new float[WEB_COLS * WEB_ROWS * 3];
	private static final float[] WEB_EDGE = new float[6], WEB_TH = new float[6], WEB_TH2 = new float[6], WEB_CX = new float[WEB_COLS];
	/** One thigh's hip blend for the web, set up exactly as meshLeg sets the drawn leg's (the pelvis frame at its
	 * socket, the thigh's own posed sections), so the web's lower rows meet the thigh's front-top edge where the leg
	 * mesh's are. */
	private static final com.mzcod.tacticalmovement.client.cosmetics.physics.LimbBlend WEB_R = new com.mzcod.tacticalmovement.client.cosmetics.physics.LimbBlend();
	private static final com.mzcod.tacticalmovement.client.cosmetics.physics.LimbBlend WEB_L = new com.mzcod.tacticalmovement.client.cosmetics.physics.LimbBlend();

	/**
	 * The crotch web: a bridge of skin under the pelvis front where the torso's sealed flat bottom
	 * used to show its rim against the thighs' tops with a gap behind it. Its top edge runs along the torso's bottom
	 * front edge (the torso's flat front carried on down past row 12 -- no 3D vulva on main, the painted band is the
	 * only vulva), its lower rows meet the thighs' front-top edges
	 * through the same hip blend the legs are drawn with: from below and in front the
	 * skin runs on from the torso over the crotch onto the inner thighs instead of breaking at the cap's rim. Emitted
	 * after the legs, in the pelvis frame; the torso's flat bottom cap stays behind it as the underside's safety net.
	 */
	private static void crotchWeb(Out o, Joints j) {
		if (meshShape == null || !joinLimbs || j.pR == null || j.hipR == null || j.hipL == null) {
			return;
		}
		PartMesh torso = TORSO[detail].get(meshShape);
		Section[] secs = torso(j);
		MAPPER.set(sectionFloats(secs), secs.length);
		int ring = torso.ringSize(), br = (torso.rows() - 1) * ring;
		// the torso's front face is a third of the ring (w 8, d 4), its corners included: the web's columns are its
		// bottom ring's front points, so the web's top edge lands on the torso's bottom rim point for point
		int cols = ring / 3 + 1;
		Vec3[] pf = pelvisFrame(j);
		Vec3 pR = pf[0], pU = pf[1], pF = pf[2];
		float off = com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSurface.LEG_OFFSET * hipWidth();
		webBlend(WEB_R, j, true, pf);
		webBlend(WEB_L, j, false, pf);
		float hw = 4F * hipWidth();
		for (int c = 0; c < cols; c++) {
			float mx = torso.x(br + c), mz = torso.z(br + c);
			float hV0 = com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSurface.vulvaWeb(mx,
				com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSurface.TORSO_ROWS, 0F);
			// the torso's own bottom front edge (its heights and corner rounding included), placed through the torso's
			// sections: the web hangs from it
			MAPPER.map(mx, com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSurface.TORSO_ROWS, mz, torso.nx(br + c),
					torso.ny(br + c), torso.nz(br + c), WEB_EDGE);
			WEB_CX[c] = mx;
			float ex = WEB_EDGE[0], ey = WEB_EDGE[1], ez = WEB_EDGE[2];
			boolean right = mx >= 0F;
			com.mzcod.tacticalmovement.client.cosmetics.physics.LimbBlend lb = right ? WEB_R : WEB_L;
			com.mzcod.tacticalmovement.client.cosmetics.physics.LimbBlend other = right ? WEB_L : WEB_R;
			float lx = right ? mx - off : mx + off;
			// near the crotch's centre line the two thighs' inner edges meet: the web's lower rows take the other
			// thigh's edge too there, so the bridge's bottom edge runs on smooth instead of stepping at the middle
			float mix = Math.max(0F, 1F - Math.abs(mx) / 0.75F) * 0.5F;
			for (int r = 0; r < WEB_ROWS; r++) {
				float t = -WEB_UP + (WEB_BRIDGE + WEB_UP) * r / (WEB_ROWS - 1);
				float w = smooth01(t / WEB_BRIDGE);
				// the thigh side: the thigh's front-top edge at row t through the hip blend (the crotch web is flat here:
				// no 3D vulva on main, the painted band is the only vulva)
				float hV = com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSurface.vulvaWeb(mx,
					com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSurface.TORSO_ROWS + t, t);
				lb.map(lx, t, -2F, 0F, 0F, -1F, WEB_TH);
				float hp = hV / 16F;
				float tx = WEB_TH[0] + WEB_TH[3] * hp, ty = WEB_TH[1] + WEB_TH[4] * hp, tz = WEB_TH[2] + WEB_TH[5] * hp;
				if (mix > 0F) {
					other.map(right ? mx + off : mx - off, t, -2F, 0F, 0F, -1F, WEB_TH2);
					float ox = WEB_TH2[0] + WEB_TH2[3] * hp, oy = WEB_TH2[1] + WEB_TH2[4] * hp, oz = WEB_TH2[2] + WEB_TH2[5] * hp;
					tx += (ox - tx) * mix;
					ty += (oy - ty) * mix;
					tz += (oz - tz) * mix;
				}
				// the rim side: the torso's bottom edge carried on down the bridge, standing a touch proud of it over and
				// above the ones the mesh already carries
				float dF = (hV - hV0) / 16F + WEB_TUCK / 16F, hang = -t * WEB_HANG / 16F;				float rx = (float) (ex + pF.x * dF + pU.x * hang), ry = (float) (ey + pF.y * dF + pU.y * hang),
						rz = (float) (ez + pF.z * dF + pU.z * hang);
				int i = (r * cols + c) * 3;
				WEB_POS[i] = rx + (tx - rx) * w;
				WEB_POS[i + 1] = ry + (ty - ry) * w;
				WEB_POS[i + 2] = rz + (tz - rz) * w;
			}
		}
		// normals: central differences round the grid, oriented down and forward (away from the body), the top rows
		// leaned further down so the shading runs on from the torso's bottom (whose rim HipSeam has averaged with the
		// legs' tops) instead of breaking at the stitch
		for (int r = 0; r < WEB_ROWS; r++) {
			// leaned down only below the rim (above it the web lies on the torso's front, whose own normal stands)
			float tr = -WEB_UP + (WEB_BRIDGE + WEB_UP) * r / (WEB_ROWS - 1);
			float lean = 0.9F * smooth01(tr / WEB_BRIDGE);
			for (int c = 0; c < cols; c++) {
				int i = (r * cols + c) * 3;
				int c0 = r * cols * 3 + Math.max(0, c - 1) * 3, c1 = r * cols * 3 + Math.min(cols - 1, c + 1) * 3;
				int r0 = Math.max(0, r - 1) * cols * 3 + c * 3, r1 = Math.min(WEB_ROWS - 1, r + 1) * cols * 3 + c * 3;
				float ax = WEB_POS[c1] - WEB_POS[c0], ay = WEB_POS[c1 + 1] - WEB_POS[c0 + 1], az = WEB_POS[c1 + 2] - WEB_POS[c0 + 2];
				float bx = WEB_POS[r1] - WEB_POS[r0], by = WEB_POS[r1 + 1] - WEB_POS[r0 + 1], bz = WEB_POS[r1 + 2] - WEB_POS[r0 + 2];
				float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
				float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
				if (!(l > 1e-9F)) {
					nx = (float) pF.x;
					ny = (float) pF.y;
					nz = (float) pF.z;
					l = 1;
				}
				nx /= l;
				ny /= l;
				nz /= l;
				if (nx * (pF.x - pU.x) + ny * (pF.y - pU.y) + nz * (pF.z - pU.z) < 0) {
					nx = -nx;
					ny = -ny;
					nz = -nz;
				}
				nx += (float) (-pU.x * lean);
				ny += (float) (-pU.y * lean);
				nz += (float) (-pU.z * lean);
				l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
				WEB_NOR[i] = nx / l;
				WEB_NOR[i + 1] = ny / l;
				WEB_NOR[i + 2] = nz / l;
			}
		}
		// the quads: u across like the torso's front face (it is emitted at u0 16, d 4, tw 8), v on down past the front
		// face into the skin's seat-and-vulva band (v 32 .. 36), the bridge's rows spread over it. The winding (which side
		// of a quad faces out) follows the grid's normals, worked out on the first quad: the thighs hanging and raised
		// (the floor-sit pose's) tilt the bridge the other way, and the game culls the winding's back side
		float uBase = 20F, vBase = 32F;
		float vSpan = 4F / (WEB_BRIDGE + WEB_UP);
		int a = 0, b = cols * 3, c2 = (cols + 1) * 3;
		float wx = WEB_POS[b] - WEB_POS[a], wy = WEB_POS[b + 1] - WEB_POS[a + 1], wz = WEB_POS[b + 2] - WEB_POS[a + 2];
		float vx = WEB_POS[c2] - WEB_POS[a], vy = WEB_POS[c2 + 1] - WEB_POS[a + 1], vz = WEB_POS[c2 + 2] - WEB_POS[a + 2];
		float gx = wy * vz - wz * vy, gy = wz * vx - wx * vz, gz = wx * vy - wy * vx;
		boolean flip = gx * WEB_NOR[a] + gy * WEB_NOR[a + 1] + gz * WEB_NOR[a + 2] < 0F;
		for (int r = 0; r + 1 < WEB_ROWS; r++) {
			float ta = -WEB_UP + (WEB_BRIDGE + WEB_UP) * r / (WEB_ROWS - 1);
			float tb = -WEB_UP + (WEB_BRIDGE + WEB_UP) * (r + 1) / (WEB_ROWS - 1);
			float va = vBase + ta * vSpan, vb = vBase + tb * vSpan;
			for (int c = 0; c + 1 < cols; c++) {
				float x0 = WEB_CX[c], x1 = WEB_CX[c + 1];
				int i00 = (r * cols + c) * 3, i01 = ((r + 1) * cols + c) * 3, i10 = (r * cols + c + 1) * 3,
					i11 = ((r + 1) * cols + c + 1) * 3;
				float ua = uBase + (hw - x0), ub = uBase + (hw - x1);
				if (flip) {
					webVertex(o, i00, ua, va);
					webVertex(o, i10, ub, va);
					webVertex(o, i11, ub, vb);
					webVertex(o, i01, ua, vb);
				} else {
					webVertex(o, i00, ua, va);
					webVertex(o, i01, ua, vb);
					webVertex(o, i11, ub, vb);
					webVertex(o, i10, ub, va);
				}
			}
		}
	}

	/** One web grid point into the buffer, in the joints' space with its soft-skin colour and the game's lights. */
	private static void webVertex(Out o, int i, float u, float v) {
		VIEW_IN[0] = WEB_POS[i];
		VIEW_IN[1] = WEB_POS[i + 1];
		VIEW_IN[2] = WEB_POS[i + 2];
		VIEW_IN[3] = WEB_NOR[i];
		VIEW_IN[4] = WEB_NOR[i + 1];
		VIEW_IN[5] = WEB_NOR[i + 2];
		int c = o.view(VIEW_IN, VIEW_OUT);
		o.emit(VIEW_OUT[0], VIEW_OUT[1], VIEW_OUT[2], u, v, VIEW_OUT[3], VIEW_OUT[4], VIEW_OUT[5], c);
	}

	/** One thigh's blend for the crotch web (see WEB_R / WEB_L). */
	private static void webBlend(com.mzcod.tacticalmovement.client.cosmetics.physics.LimbBlend lb, Joints j, boolean right,
		Vec3[] pf) {
		Section[] leg = shapeLimb(
				right ? limb(j.hipR, j.kneeR, j.footR, j.kneePoleR) : limb(j.hipL, j.kneeL, j.footL, j.kneePoleL), true);
		Vec3 socket = j.pelvis
				.add(pf[0].scale((right ? 1 : -1) * com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSurface.LEG_OFFSET
						* hipWidth() / 16.0));
		BODY_FRAME[0] = (float) socket.x;
		BODY_FRAME[1] = (float) socket.y;
		BODY_FRAME[2] = (float) socket.z;
		BODY_FRAME[3] = (float) pf[0].x;
		BODY_FRAME[4] = (float) pf[0].y;
		BODY_FRAME[5] = (float) pf[0].z;
		BODY_FRAME[6] = (float) pf[1].x;
		BODY_FRAME[7] = (float) pf[1].y;
		BODY_FRAME[8] = (float) pf[1].z;
		BODY_FRAME[9] = (float) pf[2].x;
		BODY_FRAME[10] = (float) pf[2].y;
		BODY_FRAME[11] = (float) pf[2].z;
		lb.set(BODY_FRAME, sectionFloats(leg), leg.length, 2 * legDepth(0));
	}

	private static float smooth01(float x) {
		float e = x < 0F ? 0F : (x > 1F ? 1F : x);
		return e * e * (3F - 2F * e);
	}

	/** The blend emitPlaced maps through (a joined leg's or arm's), or null for MAPPER. */
	private static com.mzcod.tacticalmovement.client.cosmetics.physics.LimbBlend blend;

	/** One layer of an arm's mesh (aw: the arm's width, 3 for slim arms; tw: the texture's width across its front). */
	private static void meshArm(Out o, Joints j, Section[] s, boolean right, float aw, float offset, float u0, float v0, float tw,
		boolean mirror) {
		boolean meshRight = mirror ? !right : right;
		Slot slot = (aw < 4 ? (meshRight ? ARM3_R : ARM3_L) : (meshRight ? ARM4_R : ARM4_L))[detail];
		// the male body's arms carry its biceps and triceps (its own heights: one mesh per male player)
		PartMesh mesh = slot.get(maleArm());
		if (!joinLimbs || j.cR == null) {
			emitMapped(o, s, mesh, offset, true, true, u0, v0, tw, mirror);
			return;
		}
		// joined: the arm's top stays flat on the shoulder and the arm turns out of it over a few rows, about its own pivot
		// (LimbBlend, as the legs at the hips), so a reach far forward or out (the crouch's arms) never folds the shoulder
		Section[] arm = shapeLimb(right ? limb(j.shoulderR, j.elbowR, j.handR, j.elbowPoleR.scale(-1))
			: limb(j.shoulderL, j.elbowL, j.handL, j.elbowPoleL.scale(-1)), false);
		Vec3 top = j.torsoTop != null ? j.torsoTop : j.neck;
		Vec3 socket = top.add(j.cR.scale((right ? 1 : -1) * (4 + j.armWidth / 2) / 16.0));
		BODY_FRAME[0] = (float) socket.x; BODY_FRAME[1] = (float) socket.y; BODY_FRAME[2] = (float) socket.z;
		BODY_FRAME[3] = (float) j.cR.x; BODY_FRAME[4] = (float) j.cR.y; BODY_FRAME[5] = (float) j.cR.z;
		BODY_FRAME[6] = (float) j.cU.x; BODY_FRAME[7] = (float) j.cU.y; BODY_FRAME[8] = (float) j.cU.z;
		BODY_FRAME[9] = (float) j.cF.x; BODY_FRAME[10] = (float) j.cF.y; BODY_FRAME[11] = (float) j.cF.z;
		ARM_BLEND.set(BODY_FRAME, sectionFloats(arm), arm.length, 2);
		blend = ARM_BLEND;
		try {
			emitPlaced(o, mesh, offset, true, true, u0, v0, tw, mirror);
		} finally {
			blend = null;
		}
	}

	/**
	 * One layer of an arm's mesh on its own, for the figure's first-person arm (FirstPersonFigureArm): shoulder, elbow, hand
	 * and the way the arm's front faces, as the hand renderer posed it. No chest to join, so it is mapped on its own sections
	 * (shaped as third person's in human mode). textureHeight: 64 for the skin, 32 for a garment; human: the human profile.
	 */
	public static void drawFirstPersonArm(PoseStack.Pose pose, VertexConsumer vc, Vec3 shoulder, Vec3 elbow, Vec3 hand, Vec3 front, float aw,
		boolean right, float offset, float u0, float v0, float tw, boolean mirror, int light, float textureHeight, boolean human) {
		drawFirstPersonArm(pose, vc, shoulder, elbow, hand, front, aw, right, offset, u0, v0, tw, mirror, light, textureHeight, human, null);
	}

	/** The same for a player with this figure (the male body's arm: its proportions and muscle; null or the female figure:
	 * the figure's arm). */
	public static void drawFirstPersonArm(PoseStack.Pose pose, VertexConsumer vc, Vec3 shoulder, Vec3 elbow, Vec3 hand, Vec3 front, float aw,
		boolean right, float offset, float u0, float v0, float tw, boolean mirror, int light, float textureHeight, boolean human,
		com.mzcod.tacticalmovement.client.cosmetics.physics.Figure.Shape figure) {
		boolean was = humanBody;
		int wasDetail = detail;
		humanBody = human;
		detail = HIGH; // the first-person arm fills the screen
		softSkin = human && textureHeight == 64;
		boolean isMale = figure != null && figure.male();
		fpMale = isMale ? figure.maleBody() : null;
		fpArm = isMale ? figure.arm : null;
		maleSkin = isMale;
		try {
			Out o = new Out(pose, vc, Vec3.ZERO, light, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF, textureHeight);
			meshArm(o, FP_JOINTS, shapeLimb(limb(shoulder, elbow, hand, front), false), right, aw, offset, u0, v0, tw, mirror);
		} finally {
			humanBody = was;
			detail = wasDetail;
			softSkin = false;
			fpMale = null;
			fpArm = null;
			maleSkin = false;
		}
	}

	/** No chest frame (cR null): meshArm then maps the first-person arm on its own sections. */
	private static final Joints FP_JOINTS = new Joints();

	private static final com.mzcod.tacticalmovement.client.cosmetics.physics.LimbBlend ARM_BLEND = new com.mzcod.tacticalmovement.client.cosmetics.physics.LimbBlend().zones(com.mzcod.tacticalmovement.client.cosmetics.physics.LimbBlend.ARM_START,
		com.mzcod.tacticalmovement.client.cosmetics.physics.LimbBlend.ARM_END, com.mzcod.tacticalmovement.client.cosmetics.physics.LimbBlend.ARM_START, com.mzcod.tacticalmovement.client.cosmetics.physics.LimbBlend.ARM_END, com.mzcod.tacticalmovement.client.cosmetics.physics.LimbBlend.ARM_PIVOT);

	private static final com.mzcod.tacticalmovement.client.cosmetics.physics.SectionMapper MAPPER = new com.mzcod.tacticalmovement.client.cosmetics.physics.SectionMapper();
	/** The hat layer stands this far out (pixels), as Minecraft's own. */
	public static final float HAT_OFFSET = 0.5F;
	private static final float[] MAPPED = new float[6];
	private static float[] sectionFloats = new float[13 * 16];
	/** A quad's four vertices, held to emit a mirrored quad in reverse order (mirroring flips its winding). */
	private static final float[] QUAD = new float[4 * 8];
	private static final int[] QUAD_COLOR = new int[4];
	private static int quadVerts;

	/**
	 * Emits a built mesh's layer through the sections' frames (SectionMapper), with no allocation per vertex. mirror: the mesh
	 * reflected across its x = 0 plane (x and the normal's x negated, each quad's vertices reversed so it still faces out).
	 */
	private static void emitMapped(Out o, Section[] s, PartMesh mesh, float offset, boolean capTop, boolean capBottom, float u0, float v0,
		float tw, boolean mirror) {
		MAPPER.set(sectionFloats(s), s.length);
		emitPlaced(o, mesh, offset, capTop, capBottom, u0, v0, tw, mirror);
	}

	/** The sections in SectionMapper's float layout (a shared buffer). */
	private static float[] sectionFloats(Section[] s) {
		if (sectionFloats.length < s.length * 13) {
			sectionFloats = new float[s.length * 13];
		}
		float[] f = sectionFloats;
		for (int i = 0; i < s.length; i++) {
			Section x = s[i];
			int k = i * 13;
			f[k] = (float) x.c.x; f[k + 1] = (float) x.c.y; f[k + 2] = (float) x.c.z;
			f[k + 3] = (float) x.r.x; f[k + 4] = (float) x.r.y; f[k + 5] = (float) x.r.z;
			f[k + 6] = (float) x.u.x; f[k + 7] = (float) x.u.y; f[k + 8] = (float) x.u.z;
			f[k + 9] = (float) x.f.x; f[k + 10] = (float) x.f.y; f[k + 11] = (float) x.f.z;
			f[k + 12] = x.row;
		}
		return f;
	}

	private static void place(float x, float row, float z, float nx, float ny, float nz) {
		if (blend != null) {
			blend.map(x, row, z, nx, ny, nz, MAPPED);
		} else {
			MAPPER.map(x, row, z, nx, ny, nz, MAPPED);
		}
	}

	/** Emits a built mesh's layer through the mapper set up (MAPPER, or BLEND for a joined leg). */
	static void emitPlaced(Out o, PartMesh mesh, float offset, boolean capTop, boolean capBottom, float u0, float v0, float tw,
		boolean mirror) {
		// every grid point placed once (PartMesh.emitPlaced), not once per quad corner: the placement (frames, the hip's blend)
		// is most of a figure's cost
		if (cloth != null) {
			cloth.begin(mesh.ringSize(), mesh.rows());
		}
		// each grid point is also taken into the pose's space (and given its soft-skin colour) once, as it is placed, not once
		// for each of the four quads it is a corner of (VIEW): the same numbers Out.vertex works out, a quarter as often
		VIEW.o = o;
		VIEW.mirror = mirror;
		try {
			if (!mirror) {
				mesh.emitPlaced(offset, capTop, capBottom, u0, v0, tw, VIEW, VIEW_SINK);
				return;
			}
			quadVerts = 0;
			mesh.emitPlaced(offset, capTop, capBottom, u0, v0, tw, VIEW, MIRRORED_SINK);
		} finally {
			VIEW.o = null;
		}
	}

	/** Places a point (PLACER, or MIRRORED_PLACER for a mirrored layer) and takes it into the pose's space with its colour
	 * (Out.view). Drawing is single-threaded, so one instance is set up around each layer. */
	private static final class ViewPlacer implements PartMesh.ColorPlacer {
		Out o;
		boolean mirror;
		private int color;
		private final float[] at = new float[6];

		@Override
		public void place(float x, float row, float z, float nx, float ny, float nz, float[] out) {
			(mirror ? MIRRORED_PLACER : PLACER).place(x, row, z, nx, ny, nz, at);
			color = o.view(at, out);
		}

		@Override
		public int color() {
			return color;
		}

		@Override
		public int crease(int c, float amount) {
			if (o.textureHeight != 64) {
				return c;
			}
			return maleSkin ? creaseMale(c, amount) : softSkin ? creaseFemale(c, amount) : c;
		}
	}

	private static final ViewPlacer VIEW = new ViewPlacer();
	/** The placed (view-space) vertices into the buffer. */
	private static final PartMesh.ColorSink VIEW_SINK = (x, y, z, nx, ny, nz, u, v, c) -> VIEW.o.emit(x, y, z, u, v, nx, ny, nz, c);
	/** The same, each quad's corners in reverse order: mirroring flips a quad's winding. */
	private static final PartMesh.ColorSink MIRRORED_SINK = (x, y, z, nx, ny, nz, u, v, c) -> {
		int q = quadVerts * 8;
		QUAD[q] = x; QUAD[q + 1] = y; QUAD[q + 2] = z; QUAD[q + 3] = nx; QUAD[q + 4] = ny; QUAD[q + 5] = nz;
		QUAD[q + 6] = u; QUAD[q + 7] = v;
		QUAD_COLOR[quadVerts] = c;
		if (++quadVerts == 4) {
			quadVerts = 0;
			for (int i = 3; i >= 0; i--) {
				int p = i * 8;
				VIEW.o.emit(QUAD[p], QUAD[p + 1], QUAD[p + 2], QUAD[p + 6], QUAD[p + 7], QUAD[p + 3], QUAD[p + 4], QUAD[p + 5], QUAD_COLOR[i]);
			}
		}
	};

	private static final PartMesh.Placer PLACER = (x, row, z, nx, ny, nz, out) -> {
		if (blend != null) {
			blend.map(x, row, z, nx, ny, nz, out);
		} else {
			MAPPER.map(x, row, z, nx, ny, nz, out);
		}
		if (BodyRig.cloth != null) {
			BodyRig.cloth.placed(x, row, z, nx, ny, nz, out);
		}
	};
	/**
	 * Set by GarmentPhysics around one garment layer's draw on a figure close up (drawMeshLayer / drawMeshLeg /
	 * drawMeshSleeve): sees every placed point of the layer, which is the cloth's rest surface, and moves it by the cloth.
	 */
	public static com.mzcod.tacticalmovement.client.cosmetics.physics.FigureCloth cloth;
	/** The mesh reflected across its x = 0 plane, then placed. */
	private static final PartMesh.Placer MIRRORED_PLACER = (x, row, z, nx, ny, nz, out) -> PLACER.place(-x, row, z, -nx, ny, nz, out);

	/** One layer of the torso mesh into a clothing buffer (64 x 32 texture), for GarmentPhysics: a shirt open at the bottom
	 * (its hem hangs over the pants), pants closed under the torso. */
	public static void drawMeshLayer(PoseStack.Pose pose, VertexConsumer vc, Joints j, float offset, boolean bottomCap, int light,
		int overlay, int color) {
		uprightNormals = true;
		hipSeamMirrorLeft = false;
		try {
			meshTorso(new Out(pose, vc, Vec3.ZERO, light, overlay, color, 32), j, offset, bottomCap, 16);
		} finally {
			uprightNormals = false;
		}
	}

	/** One pants leg as a layer of the leg's mesh into a clothing buffer (64 x 32, the armour layout: the left leg is the right
	 * one mirrored), for GarmentPhysics on the figure: it follows the seat down the thigh exactly, over the skin. */
	public static void drawMeshLeg(PoseStack.Pose pose, VertexConsumer vc, Joints j, boolean right, float offset, int light, int overlay,
		int color) {
		uprightNormals = true;
		try {
			meshLeg(new Out(pose, vc, Vec3.ZERO, light, overlay, color, 32), j, right, offset, !joinLimbs, 0, 16, !right);
		} finally {
			uprightNormals = false;
		}
	}

	/** One shirt sleeve as a layer of the arm's mesh into a clothing buffer (64 x 32, the armour layout: the left arm wears the
	 * right one's texture mirrored), for GarmentPhysics on the figure: it follows the joined, rounded arm exactly. */
	public static void drawMeshSleeve(PoseStack.Pose pose, VertexConsumer vc, Joints j, boolean right, float offset, int light, int overlay,
		int color) {
		uprightNormals = true;
		try {
			meshArm(new Out(pose, vc, Vec3.ZERO, light, overlay, color, 32), j, armSections(j, right), right, j.armWidth, offset, 40, 16, 4, !right);
		} finally {
			uprightNormals = false;
		}
	}

	/** A limb's sections with their width and depth scaled by row (human mode), so the boxes and the clothing take its shape. */
	private static Section[] shapeLimb(Section[] s, boolean leg) {
		if (!humanBody) {
			return s;
		}
		Section[] out = new Section[s.length];
		for (int i = 0; i < s.length; i++) {
			Section x = s[i];
			float w = leg ? legWidth(x.row) : armWidth(x.row), d = leg ? legDepth(x.row) : armWidth(x.row);
			out[i] = new Section(x.c, x.r.scale(w), x.u, x.f.scale(d), x.row);
		}
		return out;
	}

	/** One arm on its own (first person): shoulder, elbow, hand, the way its front faces; its skin and sleeve. */
	public static void drawArm(PoseStack.Pose pose, VertexConsumer vc, Vec3 shoulder, Vec3 elbow, Vec3 hand, Vec3 front, float width, boolean right,
		boolean sleeve, int light) {
		Out o = new Out(pose, vc, Vec3.ZERO, light);
		Section[] arm = limb(shoulder, elbow, hand, front);
		box(o, arm, width, 4, right ? 40 : 32, right ? 16 : 48, 0);
		if (sleeve) {
			box(o, arm, width, 4, right ? 40 : 48, right ? 32 : 48, 0.25F);
		}
	}

	/** A cutscene zombie on a rig (its animator gives the pose). */
	public static void submitMob(net.minecraft.client.renderer.entity.state.LivingEntityRenderState state, int id,
		net.minecraft.resources.Identifier texture, PoseStack poseStack, SubmitNodeCollector collector) {
		Animator a = RIGS.get(id);
		if (a != null) {
			submitMobPose(state, a.pose(Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false)), texture, null, poseStack, collector);
		}
	}

	/**
	 * A mob drawn on the rig in a given pose: its texture (humanoid layout, left limbs mirrored), flashing red when hurt,
	 * its wounds over it (if any), and its glowing eyes.
	 */
	public static void submitMobPose(net.minecraft.client.renderer.entity.state.LivingEntityRenderState state, Pose p,
		net.minecraft.resources.Identifier texture, net.minecraft.resources.Identifier wounds, PoseStack poseStack, SubmitNodeCollector collector) {
		Joints j = solve(p, false);
		Vec3 origin = new Vec3(state.x, state.y, state.z);
		int overlay = OverlayTexture.pack(OverlayTexture.u(0.0F), OverlayTexture.v(state.hasRedOverlay));
		Look look = new Look(true, false, false, false, false, false, true);
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(texture),
			(pose, vc) -> draw(new Out(pose, vc, origin, state.lightCoords, overlay), j, p, look));
		if (wounds != null) {
			collector.order(1).submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(wounds),
				(pose, vc) -> draw(new Out(pose, vc, origin, state.lightCoords, overlay), j, p, new Look(false, false, false, false, false, false, true)));
		}
		if (!p.hideHead) {
			// Glowing (full-bright, drawn after the body), just proud of the face
			collector.order(2).submitCustomGeometry(poseStack, RenderTypes.entityTranslucentEmissive(MOB_EYES), (pose, vc) -> {
				Out o = new Out(pose, vc, origin, 0xF000F0, OverlayTexture.NO_OVERLAY);
				box(o, new Section[] {new Section(j.neck.add(j.hU.scale(0.5)), j.hR, j.hU, j.hF, 0), new Section(j.neck, j.hR, j.hU, j.hF, 8)}, 8,
					8, 0, 0, 0.05F);
			});
		}
	}

	/** Where vertices go; textureHeight: 64 for skins, 32 for clothing (both are 64 wide). */
	record Out(PoseStack.Pose pose, VertexConsumer vc, Vec3 origin, int light, int overlay, int color, float textureHeight) {
		Out(PoseStack.Pose pose, VertexConsumer vc, Vec3 origin, int light, int overlay, int color) {
			this(pose, vc, origin, light, overlay, color, 64);
		}

		Out(PoseStack.Pose pose, VertexConsumer vc, Vec3 origin, int light, int overlay) {
			this(pose, vc, origin, light, overlay, 0xFFFFFFFF);
		}

		Out(PoseStack.Pose pose, VertexConsumer vc, Vec3 origin, int light) {
			this(pose, vc, origin, light, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
		}

		/** A vertex already in the joints' space (the torso mesh's), texture in pixels. */
		void vertex(float x, float y, float z, float u, float v, float nx, float ny, float nz) {
			VIEW_IN[0] = x;
			VIEW_IN[1] = y;
			VIEW_IN[2] = z;
			VIEW_IN[3] = nx;
			VIEW_IN[4] = ny;
			VIEW_IN[5] = nz;
			int c = view(VIEW_IN, VIEW_OUT);
			emit(VIEW_OUT[0], VIEW_OUT[1], VIEW_OUT[2], u, v, VIEW_OUT[3], VIEW_OUT[4], VIEW_OUT[5], c);
		}

		/** A point and normal in the joints' space (p: x, y, z, nx, ny, nz) into the pose's space (out, the same layout), and
		 * the vertex colour there (the soft skin's shading leans the normal and warms the colour); for emit. */
		int view(float[] p, float[] out) {
			float x = p[0], y = p[1], z = p[2], nx = p[3], ny = p[4], nz = p[5];
			Vector3f pos = pose.pose().transformPosition((float) (x - origin.x), (float) (y - origin.y), (float) (z - origin.z), SCRATCH_POS);
			out[0] = pos.x;
			out[1] = pos.y;
			out[2] = pos.z;
			int c = color;
			// the normal as the game lights it (turned over in y on the third-person mesh body: upright), so the soft skin
			// below works in the lights' own frame (up +y)
			Vector3f nor = pose.transformNormal(nx, ny, nz, SCRATCH_NOR);
			nx = nor.x;
			ny = uprightNormals ? -nor.y : nor.y;
			nz = nor.z;
			if (softSkin && textureHeight == 64) {
				// soft skin: light wraps further round the body (the normal leans a little toward the light), and the side
				// turned from it is warmer rather than just darker, as light through skin is
				float lit = 0.6F * (Math.max(0, nx * LIGHT0[0] + ny * LIGHT0[1] + nz * LIGHT0[2])
					+ Math.max(0, nx * LIGHT1[0] + ny * LIGHT1[1] + nz * LIGHT1[2])) + 0.4F;
				float shade = 1 - Math.min(1, lit);
				c = maleSkin ? warmMale(color, shade) : warm(color, shade);
				float wrap = maleSkin ? MALE_SKIN_WRAP : SKIN_WRAP;
				float wx = nx + wrap * LIGHT_UP[0], wy = ny + wrap * LIGHT_UP[1], wz = nz + wrap * LIGHT_UP[2];
				float wl = (float) Math.sqrt(wx * wx + wy * wy + wz * wz);
				if (wl > 1e-6F) {
					nx = wx / wl;
					ny = wy / wl;
					nz = wz / wl;
				}
			}
			out[3] = nx;
			out[4] = ny;
			out[5] = nz;
			return c;
		}

		/** A vertex already in the pose's space (view), texture in pixels. */
		void emit(float x, float y, float z, float u, float v, float nx, float ny, float nz, int c) {
			vc.addVertex(x, y, z, c, u / 64.0F, v / textureHeight, overlay, light, nx, ny, nz);
		}

		void vertex(Vec3 w, float u, float v, Vec3 n) {
			// (scratch vectors: a box player is drawn every frame, and two new vectors a vertex added up)
			Vector3f pos = pose.pose().transformPosition((float) (w.x - origin.x), (float) (w.y - origin.y), (float) (w.z - origin.z), SCRATCH_POS);
			Vector3f nor = pose.transformNormal((float) n.x, (float) n.y, (float) n.z, SCRATCH_NOR);
			vc.addVertex(pos.x, pos.y, pos.z, color, u / 64.0F, v / textureHeight, overlay, light, nor.x, nor.y, nor.z);
		}
	}

	/**
	 * Soft skin shading, on while a figure player's own skin is drawn (drawPlayer with the mesh body, and the first-person
	 * arm): Minecraft lights an entity from two fixed directions with a hard falloff, which on the smooth figure reads as
	 * plastic. Leaning each normal SKIN_WRAP toward the lights' mean lets the light wrap round the curves, and the shadowed
	 * side gets a warm tint (SKIN_WARM_G / _B: green and blue dimmed a little more than red) instead of only going grey: the
	 * cheap stand-in for light passing through skin. Clothing (32-high textures) and other players are untouched.
	 */
	static boolean softSkin;
	public static final float SKIN_WRAP = 0.35F, SKIN_WARM_G = 0.16F, SKIN_WARM_B = 0.28F;
	/** Minecraft's two entity light directions (Lighting: (0.2, 1, -0.7) and (-0.2, 1, 0.7), normalised) and their mean. */
	private static final float[] LIGHT0 = unit3(0.2F, 1F, -0.7F), LIGHT1 = unit3(-0.2F, 1F, 0.7F), LIGHT_UP = unit3(0F, 2F, 0F);

	private static float[] unit3(float x, float y, float z) {
		float l = (float) Math.sqrt(x * x + y * y + z * z);
		return new float[] {x / l, y / l, z / l};
	}

	/**
	 * The male body's soft skin (maleSkin, on with softSkin for a male player): less warm and a touch more contrast than the
	 * figure's, so the muscle's planes read: the light wraps less far (MALE_SKIN_WRAP), the shadowed side is tinted less
	 * (MALE_WARM_G / _B) and darkened a little (MALE_SHADE) instead.
	 */
	static boolean maleSkin;
	public static final float MALE_SKIN_WRAP = 0.22F, MALE_WARM_G = 0.07F, MALE_WARM_B = 0.13F, MALE_SHADE = 0.1F;

	/**
	 * The male body's creases (PartMesh.Heights.crease: the chest's and stomach's grooves, the crease under the chest, the V
	 * lines): Minecraft's two lights come from above, front and back, so a groove running down the body barely shades and a
	 * small one across it is softened away by the smoothed normals. The skin in a crease is darkened a little (MALE_CREASE at
	 * a full crease) and warmed (MALE_CREASE_G / _B), as the light reaching into a fold would be; clothing is untouched.
	 */
	public static final float MALE_CREASE = 0.2F, MALE_CREASE_G = 0.06F, MALE_CREASE_B = 0.12F;

	/** The female figure's creases (the sternum's groove, the seat's cleft): the same channel ratios as
	 * the male body's, at a gentler depth (FEM_CREASE at a full crease). */
	public static final float FEM_CREASE = 0.16F;

	private static int creaseMale(int argb, float amount) {
		int a = argb >>> 24, r = argb >> 16 & 0xFF, g = argb >> 8 & 0xFF, b = argb & 0xFF;
		float k = 1 - MALE_CREASE * amount;
		r = Math.round(r * k);
		g = Math.round(g * k * (1 - MALE_CREASE_G * amount));
		b = Math.round(b * k * (1 - MALE_CREASE_B * amount));
		return a << 24 | r << 16 | g << 8 | b;
	}

	/** creaseMale at the female figure's gentler depth (the same channel ratios). */
	private static int creaseFemale(int argb, float amount) {
		return creaseMale(argb, amount * (FEM_CREASE / MALE_CREASE));
	}

	/** The crease shading for a point of the skin: the male body's grooves or the female figure's creases. */
	static int creaseSkin(int argb, float amount, boolean male) {
		return male ? creaseMale(argb, amount) : creaseFemale(argb, amount);
	}

	/** warm() for the male body: a lighter warm tint, and the shadowed side a little darker overall. */
	private static int warmMale(int argb, float shade) {
		int a = argb >>> 24, r = argb >> 16 & 0xFF, g = argb >> 8 & 0xFF, b = argb & 0xFF;
		float k = 1 - MALE_SHADE * shade;
		r = Math.round(r * k);
		g = Math.round(g * k * (1 - MALE_WARM_G * shade));
		b = Math.round(b * k * (1 - MALE_WARM_B * shade));
		return a << 24 | r << 16 | g << 8 | b;
	}

	/** The colour (ARGB) warmed by `shade` 0..1: green and blue dimmed a little more than red where the skin is in shadow. */
	private static int warm(int argb, float shade) {
		int a = argb >>> 24, r = argb >> 16 & 0xFF, g = argb >> 8 & 0xFF, b = argb & 0xFF;
		g = Math.round(g * (1 - SKIN_WARM_G * shade));
		b = Math.round(b * (1 - SKIN_WARM_B * shade));
		return a << 24 | r << 16 | g << 8 | b;
	}

	/** Scratch for Out.vertex (drawing is single-threaded). */
	private static final Vector3f SCRATCH_POS = new Vector3f(), SCRATCH_NOR = new Vector3f();
	private static final float[] VIEW_IN = new float[6], VIEW_OUT = new float[6];
	/**
	 * Whether the mesh normals are turned over in y after the pose (on while a player's mesh body or its clothing is drawn in
	 * third person: drawPlayer, drawClothing, and GarmentPhysics' drawMeshLayer / drawMeshLeg / drawMeshSleeve; not the
	 * first-person arm, drawn in the hand's own space). Measured in game (2026-12): without it the third-person mesh body was lit
	 * upside down, every surface facing up shaded as if it faced down and the other way round (the tops of the figure's
	 * shapes darkened and their undersides lit, the hands' undersides bright), so any shape on the body read inverted.
	 */
	static boolean uprightNormals;

	/** A cross-section of a box: its centre, its frame, and how far down the box (pixels) it is. */
	record Section(Vec3 c, Vec3 r, Vec3 u, Vec3 f, float row) {
	}

	private static Section[] mirror(Section[] in) {
		Section[] out = new Section[in.length];
		for (int i = 0; i < in.length; i++) {
			out[i] = new Section(in[i].c, in[i].r.scale(-1), in[i].u, in[i].f, in[i].row);
		}
		return out;
	}

	private static void draw(Out o, Joints j, Pose p, Look s) {
		float aw = j.armWidth;
		hipSeamMirrorLeft = s.mirrorLeft();
		Section[] torso = torso(j);
		// the torso's bottom joins the legs when the limbs are joined: no cap there
		if (!p.hideBody) {
			if (meshShape != null) {
				// the figure's torso: one mesh for the skin and every layer over it (PartMesh)
				meshTorso(o, j, 0, true, 16);
				if (s.jacket()) {
					meshTorso(o, j, JACKET_OFFSET, true, 32);
				}
			} else {
				box(o, torso, 8, 8, 4, 16, 16, -torsoInset, true, !joinLimbs);
				if (s.jacket() && torsoInset == 0) {
					box(o, torso, 8, 8, 4, 16, 32, 0.25F, true, !joinLimbs);
				}
			}
		}
		if (!p.hideHead) {
			Section[] head = {new Section(j.neck.add(j.hU.scale(0.5)), j.hR, j.hU, j.hF, 0), new Section(j.neck, j.hR, j.hU, j.hF, 8)};
			if (meshShape != null) {
				emitMapped(o, head, HEAD[detail].get(null), 0, true, true, 0, 0, 8, false);
				if (s.hat()) {
					emitMapped(o, head, HEAD[detail].get(null), HAT_OFFSET, true, true, 32, 0, 8, false);
				}
			} else {
				box(o, head, 8, 8, 8, 0, 0, 0, true, true);
				if (s.hat()) {
					box(o, head, 8, 8, 8, 32, 0, 0.5F, true, true);
				}
			}
		}
		// Arms bend toward the back at the elbow (their front faces away from the elbow); legs toward the front at the knee
		Section[] armR = armSections(j, true);
		Section[] armL = armSections(j, false);
		if (meshShape != null) {
			// the figure's player: the arms as smooth meshes on their posed sections, the sleeves the same mesh further out (old
			// 64 x 32 skins paint one arm for both: the right one mirrored)
			boolean mirror = s.mirrorLeft();
			if (!p.hideArmR) {
				meshArm(o, j, armR, true, aw, 0, 40, 16, aw, false);
				if (s.sleeveR()) {
					meshArm(o, j, armR, true, aw, JACKET_OFFSET, 40, 32, aw, false);
				}
			}
			if (!p.hideArmL) {
				meshArm(o, j, armL, false, aw, 0, mirror ? 40 : 32, mirror ? 16 : 48, aw, mirror);
				if (s.sleeveL() && !mirror) {
					meshArm(o, j, armL, false, aw, JACKET_OFFSET, 48, 48, aw, false);
				}
			}
		} else {
		if (!p.hideArmR) {
			box(o, armR, aw, aw, 4, 40, 16, 0, true, true);
			if (s.sleeveR()) {
				box(o, armR, aw, aw, 4, 40, 32, 0.25F, true, true);
			}
		}
		if (!p.hideArmL) {
			if (s.mirrorLeft()) {
				box(o, mirror(armL), aw, aw, 4, 40, 16, 0, true, true);
			} else {
				box(o, armL, aw, aw, 4, 32, 48, 0, true, true);
			}
			if (s.sleeveL()) {
				box(o, armL, aw, aw, 4, 48, 48, 0.25F, true, true);
			}
		}
		}
		Section[] legR = legSections(j, true);
		Section[] legL = legSections(j, false);
		boolean legTop = !joinLimbs;
		if (meshShape != null) {
			// the legs as smooth meshes, their tops (joined) landing on the torso's bottom ring point for point; the figure's
			// carry the seat on down the thighs
			boolean mirror = s.mirrorLeft();
			if (!p.hideLegR) {
				meshLeg(o, j, true, -legInset, legTop, 0, 16, false);
				if (s.pantsR() && legInset == 0) {
					meshLeg(o, j, true, JACKET_OFFSET, legTop, 0, 32, false);
				}
			}
			if (!p.hideLegL) {
				meshLeg(o, j, false, -legInset, legTop, mirror ? 0 : 16, mirror ? 16 : 48, mirror);
				if (s.pantsL() && legInset == 0 && !mirror) {
					meshLeg(o, j, false, JACKET_OFFSET, legTop, 0, 48, false);
				}
			}
			crotchWeb(o, j);
			return;
		}
		if (!p.hideLegR) {
			box(o, legR, 4, 4, 4, 0, 16, -legInset, legTop, true);
			if (s.pantsR() && legInset == 0) {
				box(o, legR, 4, 4, 4, 0, 32, 0.25F, legTop, true);
			}
		}
		if (!p.hideLegL) {
			if (s.mirrorLeft()) {
				box(o, mirror(legL), 4, 4, 4, 0, 16, -legInset, legTop, true);
			} else {
				box(o, legL, 4, 4, 4, 16, 48, -legInset, legTop, true);
			}
			if (s.pantsL() && legInset == 0) {
				box(o, legL, 4, 4, 4, 0, 48, 0.25F, legTop, true);
			}
		}
	}

	/**
	 * Debug (/tacticaledbg joints): limbs joined to the body. Off, a limb is a box hinged at its pivot, so a raised arm's top
	 * pokes out above the shoulder and a swinging leg's top corners dig into the hips or open a gap under them. On, the top
	 * of each arm stays on the side of the chest and the top of each leg flat under the pelvis, and the limb bends out of
	 * them over JOIN_ROWS pixels, the way the elbow and knee bend.
	 */
	public static boolean joinLimbs;
	/** Pixels the torso / legs are drawn smaller this draw (set by PlayerRig under a cloth shirt or pants, else 0). */
	public static float torsoInset, legInset;
	/** How many pixels down the leg the bend from the pelvis into the thigh takes (the box body's joined legs; the mesh
	 * body's is the LimbBlend's leg zones): longer than the arms' join rows, so the top thigh rows wrap up into the
	 * pelvis frame over more rows, the way the knee and elbow joins do. */
	public static final float JOIN_ROWS = 6;
	/** The arm's bend: over how many pixels, and the share of a forward / back swing its top takes (see join). */
	public static final float ARM_JOIN_ROWS = 4F;
	public static final double ARM_TILT = 0.55;

	/** An arm's sections (shoulder to hand), joined to the chest when joinLimbs is on. */
	private static Section[] armSections(Joints j, boolean right) {
		Section[] s = right ? limb(j.shoulderR, j.elbowR, j.handR, j.elbowPoleR.scale(-1))
			: limb(j.shoulderL, j.elbowL, j.handL, j.elbowPoleL.scale(-1));
		if (!joinLimbs || j.cR == null) {
			return shapeLimb(s, false);
		}
		// The arm's top sits on the torso: level with the torso's top, its centre (4 + armWidth / 2) pixels to the side,
		// wherever the arm's own pivot has gone; the arm turns about the point 2 pixels below its top
		Vec3 top = j.torsoTop != null ? j.torsoTop : j.neck;
		Vec3 socket = top.add(j.cR.scale((right ? 1 : -1) * (4 + j.armWidth / 2) / 16.0));
		Vec3 pivot = s[0].c.subtract(s[0].u.scale(2 / 16.0));
		return shapeLimb(join(s, socket, pivot, 2, j.cR, j.cU, j.cF, ARM_JOIN_ROWS, ARM_TILT), false);
	}

	/** A leg's sections (hip to foot), joined to the pelvis when joinLimbs is on. */
	private static Section[] legSections(Joints j, boolean right) {
		Section[] s = right ? limb(j.hipR, j.kneeR, j.footR, j.kneePoleR) : limb(j.hipL, j.kneeL, j.footL, j.kneePoleL);
		if (!joinLimbs || j.pR == null) {
			return shapeLimb(s, true);
		}
		// The leg's top sits under the torso (1.9 pixels to the side of the pelvis, as the model places the legs), so torso
		// and legs are one piece even when the body leans (sneaking) and the legs' own pivots move away; it turns about its top
		// (in human mode the hips are wider: the legs sit as much further out as they are wider)
		// (on the mesh body exactly 2: the two legs' tops then tile the torso's 8-wide bottom with no gap and no overlap)
		double apart = meshShape != null ? com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSurface.LEG_OFFSET : 1.9;
		Vec3 socket = j.pelvis.add(j.pR.scale((right ? 1 : -1) * apart * hipWidth() / 16.0));
		return shapeLimb(join(s, socket, s[0].c, 0, j.pR, j.pU, j.pF, JOIN_ROWS, 0), true);
	}

	/**
	 * The limb's first rows bent from the body's frame (r, u, f) into the limb's own: at row 0 the limb sits on the body at
	 * socket (its top, hanging along the body's frame), by row `rows` it is the limb, in between its centre runs on a smooth
	 * arc (a Hermite curve between the two ends' directions) and each cross-section stays square to that arc, so the surface
	 * sweeps round the bend instead of being dragged through it. pivot: the point the limb turns about, pivotRow pixels down it
	 * (the arm's 2, the leg's 0). tilt: the share of a forward / back swing (about the body's right axis) the top itself takes:
	 * an arm's top is only 2 pixels above its pivot, and a bend that turns the whole swing below it has too tight a radius for
	 * the arm's 2-pixel half-depth, so the inside of the bend would fold over itself; tilted part of the way (a shoulder rises
	 * when the arm is raised) the bend stays wider than the arm. The sections from `rows` on (elbow, knee) stay as they are.
	 */
	private static Section[] join(Section[] s, Vec3 socket, Vec3 pivot, float pivotRow, Vec3 r, Vec3 u, Vec3 f, float rows, double tilt) {
		Section top = s[0];
		Vec3 u0 = u, f0 = f;
		if (tilt > 0) {
			// the limb's swing seen in the body's up / front plane, and the top's share of it
			double cu = top.u.dot(u), cf = top.u.dot(f);
			double len = Math.sqrt(cu * cu + cf * cf);
			if (len > 1e-3) {
				double a = tilt * Math.atan2(cf, cu) * Math.min(1, len / 0.5);
				double ca = Math.cos(a), sa = Math.sin(a);
				u0 = u.scale(ca).add(f.scale(sa)).normalize();
				f0 = f.scale(ca).subtract(u.scale(sa)).normalize();
			}
		}
		// the arc's ends: the socket heading down the (tilted) body, and the limb at `rows` heading down the limb
		Vec3 p1 = pivot.add(top.u.scale((pivotRow - rows) / 16.0));
		Vec3 d0 = u0.scale(-1), d1 = top.u.scale(-1);
		double chord = Math.sqrt(p1.subtract(socket).lengthSqr());
		double cos = Math.max(-1, Math.min(1, d0.dot(d1)));
		double turn = Math.acos(cos);
		// tangent length for a circular arc through the turn (4 tan(turn / 4) R), the chord itself when nearly straight
		double m = turn < 1e-3 ? chord : 4 * Math.tan(turn / 4) * chord / (2 * Math.sin(turn / 2));
		m = Math.min(m, chord * 2.5);
		Vec3 t0 = d0.scale(m), t1 = d1.scale(m);
		int steps = Math.max(2, Math.round(rows * 2));
		java.util.List<Section> out = new java.util.ArrayList<>();
		for (int i = 0; i < steps; i++) {
			float row = rows * i / steps;
			double t = (double) i / steps;
			double h00 = 2 * t * t * t - 3 * t * t + 1, h10 = t * t * t - 2 * t * t + t, h01 = -2 * t * t * t + 3 * t * t, h11 = t * t * t - t * t;
			Vec3 c = socket.scale(h00).add(t0.scale(h10)).add(p1.scale(h01)).add(t1.scale(h11));
			// the arc's direction here: the cross-section's up is against it
			double g00 = 6 * t * t - 6 * t, g10 = 3 * t * t - 4 * t + 1, g01 = -6 * t * t + 6 * t, g11 = 3 * t * t - 2 * t;
			Vec3 dir = socket.scale(g00).add(t0.scale(g10)).add(p1.scale(g01)).add(t1.scale(g11));
			Vec3 uu = dir.lengthSqr() < 1.0E-12 ? u0.lerp(top.u, t) : dir.scale(-1);
			if (uu.lengthSqr() < 1.0E-12) {
				uu = top.u;
			}
			uu = uu.normalize();
			Vec3 ff = f0.lerp(top.f, t);
			ff = ff.subtract(uu.scale(ff.dot(uu)));
			if (ff.lengthSqr() < 1.0E-6) {
				ff = top.f.subtract(uu.scale(top.f.dot(uu)));
			}
			ff = ff.lengthSqr() < 1.0E-8 ? perp(uu) : ff.normalize();
			out.add(new Section(c, ff.cross(uu).normalize(), uu, ff, row));
		}
		for (Section x : s) {
			if (x.row >= rows) {
				out.add(x);
			}
		}
		return out.toArray(new Section[0]);
	}

	/**
	 * A limb from a (top) through the joint b to c: straight along each bone, and around the joint a section halfway
	 * between the two bones' directions, so it bends smoothly instead of folding. The upper bone's front is the hint made
	 * square to it; the lower bone's frame is the upper one's turned by the joint's own bend (the shortest turn from the
	 * upper bone's direction to the lower's), the joint's section by half of it. (The lower front used to be the hint made
	 * square to the lower bone: past a 90-degree knee or elbow that points the other way, so the lower limb's frame turned
	 * 180 degrees about its bone and the joint twisted through itself -- a crack across the outside of the bend.)
	 */
	private static Section[] limb(Vec3 a, Vec3 b, Vec3 c, Vec3 frontHint) {
		Vec3 u1 = a.subtract(b).normalize(), u2 = b.subtract(c).normalize();
		Vec3 f1 = frontHint.subtract(u1.scale(frontHint.dot(u1)));
		f1 = f1.lengthSqr() < 1.0E-8 ? perp(u1) : f1.normalize();
		Vec3 r1 = f1.cross(u1).normalize();
		Vec3[] lower = bend(u1, f1, r1, u2);
		Vec3 f2 = lower[0], um = lower[1], fm = lower[2];
		Vec3 r2 = f2.cross(u2).normalize(), rm = fm.cross(um).normalize();
		return new Section[] {new Section(a, r1, u1, f1, 0), new Section(a.lerp(b, 4 / 6.0), r1, u1, f1, 4), new Section(b, rm, um, fm, 6),
			new Section(b.lerp(c, 2 / 6.0), r2, u2, f2, 8), new Section(c, r2, u2, f2, 12)};
	}

	/**
	 * The joint's turn from the upper bone (up u1, front f1, right r1) to the lower bone (up u2): {the lower bone's front,
	 * the joint section's up and front (half the turn)}. The turn is about u1 x u2 (a knee or elbow's hinge); fully folded
	 * back (u2 = -u1) it is about the upper bone's right, the way knees and elbows bend.
	 */
	static Vec3[] bend(Vec3 u1, Vec3 f1, Vec3 r1, Vec3 u2) {
		Vec3 axis = u1.cross(u2);
		double sin = Math.sqrt(axis.lengthSqr()), cos = u1.dot(u2);
		if (sin < 1.0E-6) {
			axis = r1;
		} else {
			axis = axis.scale(1 / sin);
		}
		double turn = Math.atan2(sin, cos);
		Vec3 f2 = rot(f1, axis, turn);
		f2 = f2.subtract(u2.scale(f2.dot(u2)));
		f2 = f2.lengthSqr() < 1.0E-8 ? perp(u2) : f2.normalize();
		Vec3 um = rot(u1, axis, turn / 2).normalize();
		Vec3 fm = rot(f1, axis, turn / 2);
		fm = fm.subtract(um.scale(fm.dot(um)));
		fm = fm.lengthSqr() < 1.0E-8 ? perp(um) : fm.normalize();
		return new Vec3[] {f2, um, fm};
	}

	private static Vec3 perp(Vec3 u) {
		Vec3 t = Math.abs(u.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
		return t.subtract(u.scale(t.dot(u))).normalize();
	}

	/**
	 * A box w x d (pixels) through the sections (top first), skinned like a Minecraft model box whose texture starts at
	 * (u0, v0); inflated by `inf` pixels for the outer layer.
	 */
	private static void box(Out o, Section[] s, float w, float d, float u0, float v0, float inf) {
		box(o, s, w, w, d, u0, v0, inf);
	}

	/** The same, w wide on the body but taking tw pixels of the texture across (a slim arm wearing a 4-wide sleeve). */
	private static void box(Out o, Section[] s, float geometryWidth, float w, float d, float u0, float v0, float inf) {
		box(o, s, geometryWidth, w, d, u0, v0, inf, true, true);
	}

	/** The same, with the top and bottom caps optional (a joined body leaves out the caps hidden inside it). */
	private static void box(Out o, Section[] s, float geometryWidth, float w, float d, float u0, float v0, float inf, boolean capTop,
		boolean capBottom) {
		int last = s.length - 1;
		float hw = (geometryWidth / 2 + inf) / 16, hd = (d / 2 + inf) / 16, cap = inf / 16;
		Vec3[][] q = new Vec3[s.length][];
		for (int i = 0; i < s.length; i++) {
			Section x = s[i];
			Vec3 c = x.c;
			if (i == 0) {
				c = c.add(x.u.scale(cap));
			} else if (i == last) {
				c = c.subtract(x.u.scale(cap));
			}
			Vec3 r = x.r.scale(hw), f = x.f.scale(hd);
			// corners: +R+F, -R+F, -R-F, +R-F
			q[i] = new Vec3[] {c.add(r).add(f), c.subtract(r).add(f), c.subtract(r).subtract(f), c.add(r).subtract(f)};
		}
		float side = v0 + d;
		for (int i = 0; i < last; i++) {
			float va = side + s[i].row, vb = side + s[i + 1].row;
			Vec3[] t = q[i], b = q[i + 1];
			Vec3 nf = s[i].f.normalize(), nr = s[i].r.normalize(); // the axes can be scaled (human mode's waist)
			// front (+F): +R at u0+d, -R at u0+d+w
			quad(o, t[0], u0 + d, va, t[1], u0 + d + w, va, b[1], u0 + d + w, vb, b[0], u0 + d, vb, nf);
			// back (-F): -R at u0+2d+w, +R at u0+2d+2w
			quad(o, t[2], u0 + 2 * d + w, va, t[3], u0 + 2 * d + 2 * w, va, b[3], u0 + 2 * d + 2 * w, vb, b[2], u0 + 2 * d + w, vb, nf.scale(-1));
			// right (+R): -F at u0, +F at u0+d
			quad(o, t[3], u0, va, t[0], u0 + d, va, b[0], u0 + d, vb, b[3], u0, vb, nr);
			// left (-R): +F at u0+d+w, -F at u0+2d+w
			quad(o, t[1], u0 + d + w, va, t[2], u0 + 2 * d + w, va, b[2], u0 + 2 * d + w, vb, b[1], u0 + d + w, vb, nr.scale(-1));
		}
		// top: +R at u0+d, -R at u0+d+w; -F at v0, +F at v0+d
		Vec3[] t = q[0];
		if (capTop) {
			quad(o, t[3], u0 + d, v0, t[2], u0 + d + w, v0, t[1], u0 + d + w, v0 + d, t[0], u0 + d, v0 + d, s[0].u);
		}
		// bottom: +R at u0+d+w, -R at u0+d+2w; +F at v0, -F at v0+d
		Vec3[] b = q[last];
		if (capBottom) {
			quad(o, b[0], u0 + d + w, v0, b[1], u0 + d + 2 * w, v0, b[2], u0 + d + 2 * w, v0 + d, b[3], u0 + d + w, v0 + d, s[last].u.scale(-1));
		}
	}

	private static void quad(Out o, Vec3 a, float ua, float va, Vec3 b, float ub, float vb, Vec3 c, float uc, float vc, Vec3 d, float ud, float vd,
		Vec3 n) {
		o.vertex(a, ua, va, n);
		o.vertex(b, ub, vb, n);
		o.vertex(c, uc, vc, n);
		o.vertex(d, ud, vd, n);
	}
}
