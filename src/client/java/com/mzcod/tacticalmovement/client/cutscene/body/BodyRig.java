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
		draw(new Out(pose, vc, Vec3.ZERO, light, overlay, color), j, p,
			new Look(show[6], show[7], show[8], show[9], show[10], show[11], false));
	}

	/**
	 * One piece of clothing over a body with these joints, from a 64x32 texture in the game's armour layout (the left arm
	 * and leg are the right ones mirrored); show as for {@link #drawPlayer}. Arms are drawn as wide as the body's own.
	 */
	public static void drawClothing(PoseStack.Pose pose, VertexConsumer vc, Joints j, boolean[] show,
		com.mzcod.tacticalmovement.client.cosmetics.ClothingModel.Piece piece, int light, int overlay, int color) {
		Out o = new Out(pose, vc, Vec3.ZERO, light, overlay, color, 32);
		float inf = piece.inflate;
		boolean shirt = piece == com.mzcod.tacticalmovement.client.cosmetics.ClothingModel.Piece.SHIRT;
		// (the leggings texture paints the waist on the body part)
		if (show[1] && piece != com.mzcod.tacticalmovement.client.cosmetics.ClothingModel.Piece.SHOES) {
			if (meshShape != null) {
				meshTorso(o, j, shirt ? SHIRT_OFFSET : PANTS_OFFSET, !joinLimbs, 16);
			} else {
				box(o, torso(j), 8, 8, 4, 16, 16, inf, true, !joinLimbs);
			}
		}
		if (shirt) {
			Section[] armR = armSections(j, true);
			Section[] armL = armSections(j, false);
			if (show[2]) {
				box(o, armR, j.armWidth, 4, 4, 40, 16, inf, true, true);
			}
			if (show[3]) {
				box(o, mirror(armL), j.armWidth, 4, 4, 40, 16, inf, true, true);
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
		if (!humanBody) {
			return new Section[] {new Section(top, j.cR, j.cU, j.cF, 0), new Section(j.mid, j.mR, j.mU, j.mF, 6),
				new Section(j.pelvis, j.pR, j.pU, j.pF, 12)};
		}
		Section[] s = new Section[13];
		for (int row = 0; row <= 12; row++) {
			boolean upper = row <= 6;
			double t = upper ? row / 6.0 : (row - 6) / 6.0;
			Vec3 c = upper ? top.lerp(j.mid, t) : j.mid.lerp(j.pelvis, t);
			Vec3 r = (upper ? j.cR.lerp(j.mR, t) : j.mR.lerp(j.pR, t)).normalize();
			Vec3 u = (upper ? j.cU.lerp(j.mU, t) : j.mU.lerp(j.pU, t)).normalize();
			Vec3 f = (upper ? j.cF.lerp(j.mF, t) : j.mF.lerp(j.pF, t)).normalize();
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
		return com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.width(row, humanBody);
	}

	/** The torso's depth at row (share of its 4 pixels). */
	public static float waistDepth(float row) {
		return com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.depth(row, humanBody);
	}

	/** How much wider the hips are than the box, which the legs' tops match. */
	public static float hipWidth() {
		return com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.hipWidth(humanBody);
	}

	private static float legWidth(float row) {
		return com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.legWidth(row, humanBody);
	}

	private static float legDepth(float row) {
		return com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.legDepth(row, humanBody);
	}

	private static float armWidth(float row) {
		return com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.armWidth(row, humanBody);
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
	private static final PartMesh TORSO_MESH = new PartMesh(8, 4, 12, 0.25F);
	/** What the torso mesh was last built from: rebuilt only when the heights, their version or the human flag change. */
	private static PartMesh.Heights torsoBuiltFor;
	private static int torsoBuiltVersion = Integer.MIN_VALUE;
	private static boolean torsoBuiltHuman;

	/**
	 * One layer of the torso mesh (offset pixels out), mapped onto the posed torso's sections (SectionMapper: smooth through a
	 * bend or a lean). v0: the texture's torso origin row (16; the skin's outer layer 32).
	 */
	private static void meshTorso(Out o, Joints j, float offset, boolean bottomCap, float v0) {
		if (torsoBuiltFor != meshShape || torsoBuiltVersion != meshShape.version() || torsoBuiltHuman != humanBody) {
			TORSO_MESH.build(com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.torso(humanBody), meshShape);
			torsoBuiltFor = meshShape;
			torsoBuiltVersion = meshShape.version();
			torsoBuiltHuman = humanBody;
		}
		emitMapped(o, torso(j), TORSO_MESH, offset, true, bottomCap, 16, v0, 8);
	}

	/** The head's and the limbs' meshes (PartMesh): half-pixel grids, rebuilt only when the human flag changes. */
	private static final PartMesh HEAD_MESH = new PartMesh(8, 8, 8, 0.5F), ARM4_MESH = new PartMesh(4, 4, 12, 0.5F),
		ARM3_MESH = new PartMesh(3, 4, 12, 0.5F), LEG_MESH = new PartMesh(4, 4, 12, 0.5F);
	private static final PartMesh[] PART_MESHES = {HEAD_MESH, ARM4_MESH, ARM3_MESH, LEG_MESH};
	private static final boolean[] PART_BUILT = new boolean[4], PART_BUILT_HUMAN = new boolean[4];
	private static final com.mzcod.tacticalmovement.client.cosmetics.physics.SectionMapper MAPPER = new com.mzcod.tacticalmovement.client.cosmetics.physics.SectionMapper();
	/** The hat layer stands this far out (pixels), as Minecraft's own. */
	public static final float HAT_OFFSET = 0.5F;
	private static final float[] MAPPED = new float[6];
	private static float[] sectionFloats = new float[13 * 16];

	/** One layer of a part drawn as a smooth mesh on its posed sections (the profile fixes the mesh's shape, built once per
	 * human flag). Texture in the box layout at (u0, v0), tw texture pixels across the front. */
	private static void meshPart(Out o, Section[] s, PartMesh mesh, PartMesh.Profile profile, float offset, boolean capTop, boolean capBottom,
		float u0, float v0, float tw) {
		int m = mesh == HEAD_MESH ? 0 : mesh == ARM4_MESH ? 1 : mesh == ARM3_MESH ? 2 : 3;
		if (!PART_BUILT[m] || PART_BUILT_HUMAN[m] != humanBody) {
			mesh.build(profile, null);
			PART_BUILT[m] = true;
			PART_BUILT_HUMAN[m] = humanBody;
		}
		emitMapped(o, s, mesh, offset, capTop, capBottom, u0, v0, tw);
	}

	/** Emits a built mesh's layer through the sections' frames (SectionMapper), with no allocation per vertex. */
	private static void emitMapped(Out o, Section[] s, PartMesh mesh, float offset, boolean capTop, boolean capBottom, float u0, float v0,
		float tw) {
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
		MAPPER.set(f, s.length);
		mesh.emit(offset, capTop, capBottom, u0, v0, tw, (x, row, z, nx, ny, nz, u, v) -> {
			MAPPER.map(x, row, z, nx, ny, nz, MAPPED);
			o.vertex(MAPPED[0], MAPPED[1], MAPPED[2], u, v, MAPPED[3], MAPPED[4], MAPPED[5]);
		});
	}

	/** One layer of the torso mesh into a clothing buffer (64 x 32 texture), for GarmentPhysics. */
	public static void drawMeshLayer(PoseStack.Pose pose, VertexConsumer vc, Joints j, float offset, int light, int overlay, int color) {
		meshTorso(new Out(pose, vc, Vec3.ZERO, light, overlay, color, 32), j, offset, !joinLimbs, 16);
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
	private record Out(PoseStack.Pose pose, VertexConsumer vc, Vec3 origin, int light, int overlay, int color, float textureHeight) {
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
			Vector3f pos = pose.pose().transformPosition((float) (x - origin.x), (float) (y - origin.y), (float) (z - origin.z), SCRATCH_POS);
			Vector3f nor = pose.transformNormal(nx, ny, nz, SCRATCH_NOR);
			vc.addVertex(pos.x, pos.y, pos.z, color, u / 64.0F, v / textureHeight, overlay, light, nor.x, nor.y, nor.z);
		}

		void vertex(Vec3 w, float u, float v, Vec3 n) {
			Vector3f pos = pose.pose().transformPosition((float) (w.x - origin.x), (float) (w.y - origin.y), (float) (w.z - origin.z), new Vector3f());
			Vector3f nor = pose.transformNormal((float) n.x, (float) n.y, (float) n.z, new Vector3f());
			vc.addVertex(pos.x, pos.y, pos.z, color, u / 64.0F, v / textureHeight, overlay, light, nor.x, nor.y, nor.z);
		}
	}

	/** Scratch for Out.vertex (drawing is single-threaded). */
	private static final Vector3f SCRATCH_POS = new Vector3f(), SCRATCH_NOR = new Vector3f();

	/** A cross-section of a box: its centre, its frame, and how far down the box (pixels) it is. */
	private record Section(Vec3 c, Vec3 r, Vec3 u, Vec3 f, float row) {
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
		Section[] torso = torso(j);
		// the torso's bottom joins the legs when the limbs are joined: no cap there
		if (!p.hideBody) {
			if (meshShape != null) {
				// the figure's torso: one mesh for the skin and every layer over it (PartMesh)
				meshTorso(o, j, 0, !joinLimbs, 16);
				if (s.jacket()) {
					meshTorso(o, j, JACKET_OFFSET, !joinLimbs, 32);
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
				meshPart(o, head, HEAD_MESH, com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.head(humanBody), 0, true, true, 0, 0, 8);
				if (s.hat()) {
					meshPart(o, head, HEAD_MESH, com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.head(humanBody), HAT_OFFSET, true, true, 32, 0, 8);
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
		if (meshShape != null && !s.mirrorLeft()) {
			// the figure's player: the arms as smooth meshes on their posed sections, the sleeves the same mesh further out
			PartMesh arm = aw < 4 ? ARM3_MESH : ARM4_MESH;
			if (!p.hideArmR) {
				meshPart(o, armR, arm, com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.arm(humanBody), 0, true, true, 40, 16, aw);
				if (s.sleeveR()) {
					meshPart(o, armR, arm, com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.arm(humanBody), JACKET_OFFSET, true, true, 40, 32, aw);
				}
			}
			if (!p.hideArmL) {
				meshPart(o, armL, arm, com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.arm(humanBody), 0, true, true, 32, 48, aw);
				if (s.sleeveL()) {
					meshPart(o, armL, arm, com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.arm(humanBody), JACKET_OFFSET, true, true, 48, 48, aw);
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
		if (meshShape != null && !s.mirrorLeft()) {
			// the legs as smooth meshes; under cloth pants the skin sits a little smaller and the pants overlay is left out
			if (!p.hideLegR) {
				meshPart(o, legR, LEG_MESH, com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.leg(humanBody), -legInset, legTop, true, 0, 16, 4);
				if (s.pantsR() && legInset == 0) {
					meshPart(o, legR, LEG_MESH, com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.leg(humanBody), JACKET_OFFSET, legTop, true, 0, 32, 4);
				}
			}
			if (!p.hideLegL) {
				meshPart(o, legL, LEG_MESH, com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.leg(humanBody), -legInset, legTop, true, 16, 48, 4);
				if (s.pantsL() && legInset == 0) {
					meshPart(o, legL, LEG_MESH, com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile.leg(humanBody), JACKET_OFFSET, legTop, true, 0, 48, 4);
				}
			}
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
	/** How many pixels down a limb the bend from the body's frame into the limb's own takes. */
	public static final float JOIN_ROWS = 4;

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
		return shapeLimb(join(s, socket, pivot, 2, j.cR, j.cU, j.cF), false);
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
		Vec3 socket = j.pelvis.add(j.pR.scale((right ? 1 : -1) * 1.9 * hipWidth() / 16.0));
		return shapeLimb(join(s, socket, s[0].c, 0, j.pR, j.pU, j.pF), true);
	}

	/**
	 * The limb's first JOIN_ROWS pixels blended from the body's frame (r, u, f) into the limb's own: at row 0 the limb sits
	 * on the body at socket (its top, hanging straight down the body's frame), by row JOIN_ROWS it is the limb, in between
	 * both the centre and the frame ease across. pivot: the point the limb turns about, pivotRow pixels down it (the arm's
	 * 2, the leg's 0). The sections past JOIN_ROWS (elbow or knee and below) stay as they are.
	 */
	private static Section[] join(Section[] s, Vec3 socket, Vec3 pivot, float pivotRow, Vec3 r, Vec3 u, Vec3 f) {
		Section top = s[0];
		int steps = 4;
		java.util.List<Section> out = new java.util.ArrayList<>();
		for (int i = 0; i < steps; i++) {
			float row = JOIN_ROWS * i / steps;
			double w = row / JOIN_ROWS;
			// where this row is on the limb, and where it would be on a limb hanging along the body's up
			double above = (pivotRow - row) / 16.0;
			Vec3 onBody = socket.subtract(u.scale(row / 16.0)), onLimb = pivot.add(top.u.scale(above));
			Vec3 c = onBody.lerp(onLimb, w);
			Vec3 uu = u.lerp(top.u, w);
			if (uu.lengthSqr() < 0.04) { // the limb points back along the body (an arm straight up): no sensible blend
				uu = top.u;
			}
			uu = uu.normalize();
			Vec3 ff = f.lerp(top.f, w);
			ff = ff.subtract(uu.scale(ff.dot(uu)));
			if (ff.lengthSqr() < 1.0E-6) {
				ff = top.f.subtract(uu.scale(top.f.dot(uu)));
			}
			ff = ff.lengthSqr() < 1.0E-8 ? perp(uu) : ff.normalize();
			out.add(new Section(c, ff.cross(uu).normalize(), uu, ff, row));
		}
		for (Section x : s) {
			if (x.row >= JOIN_ROWS) {
				out.add(x);
			}
		}
		return out.toArray(new Section[0]);
	}

	/**
	 * A limb from a (top) through the joint b to c: straight along each bone, and around the joint a section halfway
	 * between the two bones' directions, so it bends smoothly instead of folding.
	 */
	private static Section[] limb(Vec3 a, Vec3 b, Vec3 c, Vec3 frontHint) {
		Vec3 u1 = a.subtract(b).normalize(), u2 = b.subtract(c).normalize();
		Vec3 f1 = frontHint.subtract(u1.scale(frontHint.dot(u1)));
		Vec3 f2 = frontHint.subtract(u2.scale(frontHint.dot(u2)));
		f1 = f1.lengthSqr() < 1.0E-8 ? perp(u1) : f1.normalize();
		f2 = f2.lengthSqr() < 1.0E-8 ? perp(u2) : f2.normalize();
		Vec3 r1 = f1.cross(u1).normalize(), r2 = f2.cross(u2).normalize();
		Vec3 um = avg(u1, u2), fm = avg(f1, f2);
		fm = fm.subtract(um.scale(fm.dot(um))).normalize();
		Vec3 rm = fm.cross(um).normalize();
		return new Section[] {new Section(a, r1, u1, f1, 0), new Section(a.lerp(b, 4 / 6.0), r1, u1, f1, 4), new Section(b, rm, um, fm, 6),
			new Section(b.lerp(c, 2 / 6.0), r2, u2, f2, 8), new Section(c, r2, u2, f2, 12)};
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
