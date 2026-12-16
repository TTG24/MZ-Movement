package com.mzcod.tacticalmovement.client.zombie;

import com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile;
import com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSurface;
import com.mzcod.tacticalmovement.client.cosmetics.physics.LimbBlend;
import com.mzcod.tacticalmovement.client.cosmetics.physics.PartMesh;
import com.mzcod.tacticalmovement.client.cosmetics.physics.SectionMapper;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * The arena zombie's own mesh body: the zombie, denizen, giant, screamer and soldier drawn as smooth meshes (PartMesh, the
 * player figure's parts) over the bones their Blockbench model's animation poses each frame, instead of as its boxes.
 *
 * <p>Nothing about how a zombie moves changes: ZombieModel still samples the animations (idle, walk, sprint, crawl, the
 * claw, rise, duck, latch, the bus, burning, shock, the corpse's ragdoll) into one matrix per bone, and this reads those
 * matrices. The torso runs through sections taken from the chest and lower-back bones; each arm and leg through sections
 * from its three bones (upper, lower, hand / foot), joined to the body at the shoulder and the hip by LimbBlend as the
 * player figure's limbs are; the head is rigid on its bone and the jaw on its own, opened a little further by the mouth
 * (ZombieMouth). Each kind keeps its proportions: the cross-sections are scaled to the model's own boxes (the denizen's
 * big head, the giant's bulk, the screamer's thin frame), read once per model (Dims).
 *
 * <p>Looks: a lean, gaunt body (sunken belly, bony knees and wrists, a narrow skull and a tapering chin), or for a look
 * that is a woman (ZombieLooks) the player female figure's proportions with its shape (FigureSurface) at a small size.
 * Shading: soft light wrapped round the curves like the figure's skin, the shadowed side turning colder rather than warm,
 * and darker creases (under the arms, between the legs, at the hip, elbow and knee, round the eyes, under the chin).
 *
 * <p>The mouth: the head is cut at the mouth line (the face's row 5.5, where the model's jaw box starts); the skull and
 * the jaw are separate meshes, and between them a dark palate, the mouth's floor, a few uneven teeth and the cheeks at
 * the sides (the face's own pixels at the mouth line, stretched), so the jaw can drop open anywhere from slack to a scream.
 *
 * <p>Pure Java (joml for the matrices; no Minecraft): the offline preview (tools/zombie-preview) builds exactly what the
 * game draws. One instance per thread; build() allocates nothing once its buffers have grown.
 */
public final class ZombieBody {
	/** Frame layers: the skin texture (body, hat layer, cheeks), and the gore texture (the mouth's insides, the teeth). */
	public static final int SKIN = 0, MOUTH = 1;
	/** How finely the meshes are gridded: close up, a little way off, far off. */
	public static final int HIGH = 0, MEDIUM = 1, LOW = 2;
	/** Grid steps (pixels) round each part and down it, per level: round the girth is where a curve shows; down a part one
	 * row a texture pixel is plenty (the limbs' bends are smoothed by their sections anyway). */
	private static final float[] BODY_STEP = {0.5F, 1F, 2F}, ROWS = {1F, 1F, 2F}, LIMB_STEP = {0.5F, 1F, 2F}, HEAD_STEP = {0.5F, 1F, 2F};
	/** The hat layer stands this far out (texture pixels), as Minecraft's own. */
	public static final float HAT_OFFSET = 0.5F;
	/** How the lower head follows the jaw by depth (head texture px, -4 the face .. +4 the back of the head): fully on the
	 * jaw in front of JAW_FULL_Z, fully on the skull behind JAW_FIXED_Z (the nape and the back of the neck never move), a
	 * smooth hinge between, about where the ear is. Without it the whole lower head swung, out behind the neck. */
	static final float JAW_FULL_Z = -0.5F, JAW_FIXED_Z = 2.5F;

	/** 0..1: how much a point of the lower head at depth z follows the jaw (see JAW_FULL_Z). */
	static float jawWeight(float z) {
		float t = (z - JAW_FULL_Z) / (JAW_FIXED_Z - JAW_FULL_Z);
		t = t < 0 ? 0 : t > 1 ? 1 : t;
		return 1 - t * t * (3 - 2 * t);
	}

	/** The mouth line: the face's row where the skull ends and the jaw begins (zombie_body.py cuts the jaw box there). */
	public static final float MOUTH_ROW = 5.5F;
	/** Floats per vertex in a Frame: x, y, z (model pixels), nx, ny, nz, u, v (texture pixels), wound atlas u, v (NaN: none). */
	public static final int STRIDE = 10;

	/** Parts (for the creases' shading and the wound atlas). */
	static final int TORSO = 0, ARM = 1, LEG = 2, SKULL = 3, JAW = 4, CHEEK = 5;

	// ------------------------------------------------------------------------------------------------------------ output

	/** One zombie's drawn body this frame: quads (4 vertices each) per layer, and each vertex's colour (its shading). */
	public static final class Frame {
		public final float[][] data = {new float[4096 * STRIDE], new float[512 * STRIDE]};
		public final int[][] color = {new int[4096], new int[512]};
		public final int[] count = new int[2];
		/** Work out each skin vertex's place on the wound atlas (only when the zombie wears wounds). */
		public boolean wounds;
		/** What it was last built from (the bones' fingerprint): a still corpse is not built again. */
		long key;
		boolean valid;

		void clear() {
			count[0] = 0;
			count[1] = 0;
		}

		void add(int layer, float x, float y, float z, float nx, float ny, float nz, float u, float v, float wu, float wv, int c) {
			int n = count[layer];
			float[] d = data[layer];
			if ((n + 1) * STRIDE > d.length) {
				d = java.util.Arrays.copyOf(d, d.length * 2);
				data[layer] = d;
				color[layer] = java.util.Arrays.copyOf(color[layer], d.length / STRIDE);
			}
			int o = n * STRIDE;
			d[o] = x; d[o + 1] = y; d[o + 2] = z;
			d[o + 3] = nx; d[o + 4] = ny; d[o + 5] = nz;
			d[o + 6] = u; d[o + 7] = v; d[o + 8] = wu; d[o + 9] = wv;
			color[layer][n] = c;
			count[layer] = n + 1;
		}

		/** Vertices of a layer. */
		public int vertices(int layer) {
			return count[layer];
		}
	}

	/** What a zombie looks like beyond its model: the female figure's weight (0: the lean male body), and debug tints. */
	public static final class Look {
		/** 0: the lean body; above 0: the female figure's proportions, its shape at this size (0..1). */
		public float female;
		/** Extra jaw opening (degrees, on top of the animation's). */
		public float jaw;
		public int detail = MEDIUM;
		/** How far down the head the skin's hat layer has pixels (ZombieLooks.hatRows; -1: none): the hat layer is drawn on
		 * the skull only when it has any, on the jaw only when it reaches past the mouth line. */
		public float hatRows = 8;
	}

	// --------------------------------------------------------------------------------------------- the model's own sizes

	/** A model's bones and the sizes of its body boxes (texture pixels to model pixels), read once per model. */
	static final class Dims {
		int root, torso, chest, head, jaw;
		final int[] arm = new int[2], fore = new int[2], hand = new int[2], leg = new int[2], shin = new int[2], foot = new int[2];
		/** Torso: width / 8, depth / 4 (its chest box). */
		float tsx = 1, tsz = 1;
		/** Arm: its box's centre line (|x|), width / 4, depth / 4, top (y). */
		float armCx = 6, asx = 1, asz = 1, armTop = 24;
		/** Leg: its box's centre line (|x|), width / 4, depth / 4. */
		float legCx = 1.9F, lsx = 1, lsz = 1;
		/** Head: skull width / 8, height / 6, depth / 8, its top (y) and centre (z). */
		float hsx = 1, hsy = 1, hsz = 1, headTop = 32, headZ = 0;
		/** The jaw's hinge (its bone's pivot). */
		float hingeY = 26.5F, hingeZ = 3.7F;
		/** Per bone: its replaced boxes' faces, skin rectangle to wound atlas rectangle (u0, v0, u1, v1, wu0, wv0, wu1, wv1). */
		float[][] wound;

		Dims(BbModel m) {
			root = idx(m, "root");
			torso = idx(m, "torso");
			chest = idx(m, "chest");
			head = idx(m, "hi_head");
			jaw = idx(m, "jaw");
			String[] side = {"right_", "left_"};
			for (int s = 0; s < 2; s++) {
				arm[s] = idx(m, side[s] + "arm");
				fore[s] = idx(m, side[s] + "forearm");
				hand[s] = idx(m, side[s] + "hand");
				leg[s] = idx(m, side[s] + "leg");
				shin[s] = idx(m, side[s] + "shin");
				foot[s] = idx(m, side[s] + "foot");
			}
			BbModel.Cube c = cube(m, chest, "chest");
			if (c != null) {
				tsx = (c.x1 - c.x0) / 8;
				tsz = (c.z1 - c.z0) / 4;
			}
			c = cube(m, arm[0], "arm");
			if (c != null) {
				armCx = Math.abs((c.x0 + c.x1) / 2);
				asx = (c.x1 - c.x0) / 4;
				asz = (c.z1 - c.z0) / 4;
				armTop = Math.min(c.y1, 24.5F);
			}
			c = cube(m, leg[0], "thigh");
			if (c != null) {
				legCx = Math.abs((c.x0 + c.x1) / 2);
				lsx = (c.x1 - c.x0) / 4;
				lsz = (c.z1 - c.z0) / 4;
			}
			c = cube(m, head, "skull");
			if (c != null) {
				hsx = (c.x1 - c.x0) / 8;
				hsy = (c.y1 - c.y0) / 6;
				hsz = (c.z1 - c.z0) / 8;
				headTop = c.y1;
				headZ = (c.z0 + c.z1) / 2;
			}
			if (jaw >= 0) {
				hingeY = m.bones.get(jaw).py;
				hingeZ = m.bones.get(jaw).pz;
			}
			wound = new float[m.bones.size()][];
			for (int b = 0; b < m.bones.size(); b++) {
				java.util.List<float[]> list = new java.util.ArrayList<>();
				for (BbModel.Cube q : m.bones.get(b).cubes) {
					if (!q.replaced || q.glowing) {
						continue;
					}
					for (int f = 0; f < 6; f++) {
						if (q.uv[f] != null && q.woundUv[f] != null && q.texture[f] == 0) {
							float[] a = q.uv[f], w = q.woundUv[f];
							list.add(new float[] {a[0], a[1], a[2], a[3], w[0], w[1], w[2], w[3]});
						}
					}
				}
				float[] flat = new float[list.size() * 8];
				for (int i = 0; i < list.size(); i++) {
					System.arraycopy(list.get(i), 0, flat, i * 8, 8);
				}
				wound[b] = flat;
			}
		}

		private static int idx(BbModel m, String name) {
			Integer i = m.boneIndex.get(name);
			return i == null ? -1 : i;
		}

		private static BbModel.Cube cube(BbModel m, int bone, String name) {
			if (bone < 0) {
				return null;
			}
			for (BbModel.Cube c : m.bones.get(bone).cubes) {
				if (c.name.equals(name)) {
					return c;
				}
			}
			return null;
		}

		/** Whether this model has the bones the mesh body needs. */
		boolean usable() {
			return torso >= 0 && chest >= 0 && head >= 0 && arm[0] >= 0 && fore[0] >= 0 && hand[0] >= 0 && arm[1] >= 0 && fore[1] >= 0
				&& hand[1] >= 0 && leg[0] >= 0 && shin[0] >= 0 && foot[0] >= 0 && leg[1] >= 0 && shin[1] >= 0 && foot[1] >= 0;
		}
	}

	private static final Map<BbModel, Dims> DIMS = new IdentityHashMap<>();

	static synchronized Dims dims(BbModel m) {
		return DIMS.computeIfAbsent(m, Dims::new);
	}

	/** Whether this model can be drawn with the mesh body. */
	public static boolean usable(BbModel m) {
		return m != null && dims(m).usable();
	}

	// --------------------------------------------------------------------------------------------------------- profiles

	/** A smooth curve through (row, value) pairs: eased between neighbours, flat past the ends. */
	static float curve(float row, float[] k) {
		if (row <= k[0]) {
			return k[1];
		}
		for (int i = 2; i < k.length; i += 2) {
			if (row <= k[i]) {
				float t = (row - k[i - 2]) / (k[i] - k[i - 2]);
				return k[i - 1] + (k[i + 1] - k[i - 1]) * smooth(t);
			}
		}
		return k[k.length - 1];
	}

	/** The lean torso: square shoulders, narrowing to a sunken waist and belly, the hips a little narrower than the chest. */
	static final float[] LEAN_W = {0, 0.97F, 2, 1F, 5, 0.97F, 8, 0.86F, 10.5F, 0.9F, 12, 0.93F};
	static final float[] LEAN_D = {0, 0.97F, 3, 1F, 6, 0.97F, 8, 0.95F, 10.5F, 0.95F, 12, 0.97F};
	/** The lean belly's hollow (pixels in, at its deepest), on the front only: the back stays flat, where plates and the spine sit. */
	static final float BELLY = 0.5F;
	/** The lean leg (its top the torso's bottom): a thin thigh, a bony knee, a wasted calf, a thin ankle. */
	static final float[] LEAN_LEG_W = {0, 0.93F, 3, 0.88F, 6, 0.8F, 8, 0.85F, 11, 0.72F, 12, 0.86F};
	static final float[] LEAN_LEG_D = {0, 0.97F, 3, 0.92F, 6, 0.84F, 8, 0.92F, 11, 0.74F, 12, 0.95F};
	/** The lean arm: tapering to a bony elbow, a thin wrist, the hand a little fuller. */
	static final float[] LEAN_ARM_W = {0, 1F, 4, 0.9F, 6, 0.85F, 8, 0.88F, 10.5F, 0.74F, 11.5F, 0.9F, 12, 0.88F};
	static final float[] LEAN_ARM_D = {0, 1F, 4, 0.92F, 6, 0.9F, 8, 0.88F, 10.5F, 0.72F, 11.5F, 0.85F, 12, 0.85F};
	/** The skull: a little narrow at the crown and temples, hollow at the cheeks above the mouth. */
	static final float[] SKULL_W = {0, 0.93F, 1.5F, 1F, 3.5F, 1F, 5.5F, 0.95F};
	static final float[] SKULL_D = {0, 0.93F, 1.5F, 1F, 5.5F, 0.97F};
	/** The jaw: from the skull's own width at the mouth line, tapering to a narrow chin. */
	static final float[] JAW_W = {0, 0.95F, 1.2F, 0.93F, 2.5F, 0.8F};
	static final float[] JAW_D = {0, 0.97F, 2.5F, 0.88F};
	static final float[] JAW_CORNER = {0, 1.5F, 2.5F, 2.3F};

	private static PartMesh.Profile table(float[] w, float[] d, float corner) {
		return new PartMesh.Profile() {
			public float width(float row) {
				return curve(row, w);
			}

			public float depth(float row) {
				return curve(row, d);
			}

			public float corner(float row) {
				return corner;
			}
		};
	}

	/** A leg: its corners toward the other leg sharp at the top (the two tops tile the torso's bottom), rounding out below. */
	private static PartMesh.Profile leg(java.util.function.Function<Float, Float> w, java.util.function.Function<Float, Float> d, boolean right) {
		return new PartMesh.Profile() {
			public float width(float row) {
				return w.apply(row);
			}

			public float depth(float row) {
				return d.apply(row);
			}

			public float corner(float row) {
				return 1.3F;
			}

			@Override
			public float corner(float row, boolean cornerRight, boolean back) {
				boolean inner = right != cornerRight;
				float top = inner ? 0 : 0.9F;
				return top + (1.3F - top) * smooth(row / 3);
			}
		};
	}

	/** An arm: the player figure's (its shoulder's dome, its corners flat on the chest at the top) with the lean taper. */
	private static PartMesh.Profile arm(boolean right) {
		PartMesh.Profile base = BodyProfile.arm(true, right);
		return new PartMesh.Profile() {
			public float width(float row) {
				return curve(row, LEAN_ARM_W);
			}

			public float depth(float row) {
				return curve(row, LEAN_ARM_D);
			}

			public float corner(float row) {
				return base.corner(row);
			}

			@Override
			public float corner(float row, boolean cornerRight, boolean back) {
				return base.corner(row, cornerRight, back);
			}

			@Override
			public float domeRows() {
				return base.domeRows();
			}

			@Override
			public void dome(float c, float hw, float hd, float[] xz) {
				base.dome(c, hw, hd, xz);
			}
		};
	}

	private static final PartMesh.Profile SKULL_PROFILE = new PartMesh.Profile() {
		public float width(float row) {
			return curve(row, SKULL_W);
		}

		public float depth(float row) {
			return curve(row, SKULL_D);
		}

		public float corner(float row) {
			return 1.6F;
		}

		@Override
		public float domeRows() {
			return 1.5F;
		}

		@Override
		public void dome(float c, float hw, float hd, float[] xz) {
			float k = 1 - 0.07F * c;
			xz[0] *= k;
			xz[1] *= k;
		}
	};

	private static final PartMesh.Profile JAW_PROFILE = new PartMesh.Profile() {
		public float width(float row) {
			return curve(row, JAW_W);
		}

		public float depth(float row) {
			return curve(row, JAW_D);
		}

		public float corner(float row) {
			return curve(row, JAW_CORNER);
		}
	};

	/** The torso's heights: the female figure's at this size (FigureSurface: no bounce, the shape at rest), or (size 0) the
	 * lean body's hollow belly. */
	private static PartMesh.Heights torsoHeights(float size) {
		return new PartMesh.Heights() {
			public float front(float s, float row) {
				if (size <= 0) {
					return -BELLY * bell(row, 8.3F, 3.2F) * bell(s, 0, 4.5F);
				}
				return FigureSurface.bust(s, row, size, 0, 0, 1);
			}

			public float back(float s, float row) {
				return FigureSurface.seat(s, row, size, 0, 0, 1);
			}
		};
	}

	/** The seat carried on down a leg (FigureSurface.seatOnLeg). mirrored: the left leg built as a right-leg mesh, its own
	 * heights reflected (it is drawn mirrored, as BodyRig's LEG_LM). */
	private static PartMesh.Heights legHeights(float size, boolean right, boolean mirrored) {
		return new PartMesh.Heights() {
			public float front(float s, float row) {
				return 0;
			}

			public float back(float s, float row) {
				return FigureSurface.seatOnLeg(mirrored ? -s : s, row, right, size, 0, 0, 1);
			}
		};
	}

	/** The meshes at one level of detail and one body (lean, or the female figure at one size); built once, kept. */
	static final class Meshes {
		final PartMesh torso, armR, legR, legL, thighR, thighL, skull, jaw;

		Meshes(int level, float female) {
			float bs = BODY_STEP[level], br = ROWS[level], ls = LIMB_STEP[level], hs = HEAD_STEP[level];
			boolean fem = female > 0;
			torso = new PartMesh(8, 4, 12, bs, br);
			torso.seal(false, true);
			torso.build(fem ? femaleTorso() : table(LEAN_W, LEAN_D, 0.9F), torsoHeights(fem ? female : 0));
			armR = new PartMesh(4, 4, 12, ls, br);
			armR.build(arm(true), null);
			PartMesh.Profile pr = fem ? leg(r -> BodyProfile.legWidth(r, true), r -> BodyProfile.legDepth(r, true), true)
				: leg(r -> curve(r, LEAN_LEG_W), r -> curve(r, LEAN_LEG_D), true);
			legR = new PartMesh(4, 4, 12, bs, br);
			legR.seal(true, false);
			legR.build(pr, fem ? legHeights(female, true, false) : null);
			legL = new PartMesh(4, 4, 12, bs, br);
			legL.seal(true, false);
			legL.build(pr, fem ? legHeights(female, false, true) : null);
			// a leg whose shin is gone (blown off, a crawler): the thigh alone, closed under the stump's wound
			thighR = new PartMesh(4, 4, 6, bs, br);
			thighR.seal(true, false);
			thighR.build(pr, fem ? legHeights(female, true, false) : null);
			thighL = new PartMesh(4, 4, 6, bs, br);
			thighL.seal(true, false);
			thighL.build(pr, fem ? legHeights(female, false, true) : null);
			skull = new PartMesh(8, 8, MOUTH_ROW, hs, br);
			skull.build(SKULL_PROFILE, null);
			jaw = new PartMesh(8, 8, 8 - MOUTH_ROW, hs, br);
			jaw.build(JAW_PROFILE, null);
		}

		/** The female figure's torso: the player figure's proportions (BodyProfile's), a touch gaunter at the waist. */
		private static PartMesh.Profile femaleTorso() {
			return new PartMesh.Profile() {
				public float width(float row) {
					return BodyProfile.width(row, true) - 0.03F * bell(row, 8, 3);
				}

				public float depth(float row) {
					return BodyProfile.depth(row, true) - 0.05F * bell(row, 8, 3);
				}

				public float corner(float row) {
					return BodyProfile.CORNER;
				}
			};
		}
	}

	/** Per thread (a PartMesh keeps its emit's scratch in itself): the meshes built so far, by level and figure. */
	private static final ThreadLocal<Map<Integer, Meshes>> MESHES = ThreadLocal.withInitial(HashMap::new);

	/** The meshes for this level and figure (the size rounded to a twentieth: only a few are ever built), this thread's. */
	static Meshes meshes(int level, float female) {
		int f = Math.round(Math.max(0, Math.min(1, female)) * 20);
		int key = level * 100 + f;
		return MESHES.get().computeIfAbsent(key, k -> new Meshes(level, f / 20F));
	}

	// ------------------------------------------------------------------------------------------------------------ bones

	/** Each bone's matrix (pixels, model space): parent * T(pivot + offset) * Rz * Ry * Rx * S * T(-pivot). pose: 9 floats
	 * a bone (rotation in degrees, position in pixels, scale), as ZombieModel samples them. */
	public static Matrix4f[] matrices(BbModel m, float[] pose) {
		Matrix4f[] out = new Matrix4f[m.bones.size()];
		for (int i = 0; i < out.length; i++) {
			BbModel.Bone b = m.bones.get(i);
			int o = i * 9;
			Matrix4f local = new Matrix4f()
				.translate(b.px + pose[o + 3], b.py + pose[o + 4], b.pz + pose[o + 5])
				.rotateZ((float) Math.toRadians(pose[o + 2]))
				.rotateY((float) Math.toRadians(pose[o + 1]))
				.rotateX((float) Math.toRadians(pose[o]))
				.scale(pose[o + 6], pose[o + 7], pose[o + 8])
				.translate(-b.px, -b.py, -b.pz);
			out[i] = b.parent >= 0 ? new Matrix4f(out[b.parent]).mul(local) : local;
		}
		return out;
	}

	/** A bone scaled to nothing (a blown-off leg, a headless corpse). */
	static boolean hidden(Matrix4f m) {
		return m == null || Math.abs(m.determinant3x3()) < 1.0E-6F;
	}

	// ------------------------------------------------------------------------------------------------------------ build

	private final SectionMapper torsoMap = new SectionMapper();
	private final LimbBlend[] armBlend = {armBlend(), armBlend()};
	private final LimbBlend[] legBlend = {new LimbBlend(), new LimbBlend()};
	/** The same limb's sections on their own: below its blend zone a LimbBlend gives exactly what its sections do (the leg's
	 * weight is 1 and its top's settling done), so those rows skip the blend's extra turns. */
	private final SectionMapper limbMap = new SectionMapper();
	/** Rows from which the arm's / the leg's blend is the limb's own sections (LimbBlend.ARM_END; the leg's settling). */
	private static final float ARM_FREE = LimbBlend.ARM_END, LEG_FREE = Math.max(LimbBlend.BACK_END, LimbBlend.SETTLE_ROWS);
	private final float[] sec = new float[13 * 8], body = new float[12];
	private final Vector3f va = new Vector3f(), vb = new Vector3f();
	private final Matrix4f jawM = new Matrix4f(), jawRel = new Matrix4f();
	/** Where the jaw hinges, as a real one does at the ear: this far behind the head's centre (head texture px) and above
	 * the mouth line. The models' own jaw pivot is at the back corner of the jaw box (zombie_body.py), and opening about
	 * it swung the chin down and back under the head and the jaw's back out behind the neck. */
	static final float EAR_Z = 0.8F, EAR_UP = 0.6F;
	/** The jaw's opening is kept within this (radians about the ear: negative opens). */
	static final float JAW_MIN = -1.15F, JAW_MAX = 0.1F;
	private final Place placer = new Place();
	private final Sink sink = new Sink();

	private static LimbBlend armBlend() {
		return new LimbBlend().zones(LimbBlend.ARM_START, LimbBlend.ARM_END, LimbBlend.ARM_START, LimbBlend.ARM_END, LimbBlend.ARM_PIVOT);
	}

	/** Debug timing (the offline bench): nanoseconds spent on the torso, arms, legs and head, summed over builds. */
	public static boolean timing;
	public static final long[] PART_NS = new long[4];
	private long start;

	/** Adds the time since `since` (or since the build started, for part 0) to part's sum; returns now. */
	private long lap(int part, long since) {
		if (!timing) {
			return 0;
		}
		long now = System.nanoTime();
		PART_NS[part] += now - (part == 0 ? start : since);
		return now;
	}

	/** The last build's cost (vertices of both layers, nanoseconds). */
	public int lastVertices;
	/** The last build's legs on the skin layer: first and end vertex, right then left (empty when not drawn). The offline
	 * leg check (tools/zombie-preview) reads them. */
	final int[] legVerts = new int[4];

	/**
	 * Builds the zombie's body for these bone matrices (pixels, model space: ZombieModel's) into out. False when the model
	 * lacks the bones the mesh body needs (the caller then draws its boxes).
	 */
	public boolean build(BbModel m, Matrix4f[] bones, Look look, Frame out) {
		Dims d = dims(m);
		if (!d.usable() || bones.length != m.bones.size()) {
			return false;
		}
		out.clear();
		start = timing ? System.nanoTime() : 0;
		Meshes ms = meshes(Math.max(HIGH, Math.min(LOW, look.detail)), look.female);
		sink.frame = out;
		sink.dims = d;
		Matrix4f chest = bones[d.chest], torso = bones[d.torso];
		boolean bodyShown = !hidden(chest) && !hidden(torso);

		// ---- the torso: sections down the chest's and lower back's bones, the pelvis turned under in a deep bend
		float tilt = 0;
		if (bodyShown && !hidden(bones[d.leg[0]]) && !hidden(bones[d.leg[1]])) {
			Matrix4f lr = bones[d.leg[0]], ll = bones[d.leg[1]];
			lr.transformDirection(0, -1, 0, va);
			ll.transformDirection(0, -1, 0, vb);
			float[] tr = {va.x, va.y, va.z}, tl = {vb.x, vb.y, vb.z};
			Vector3f u = torso.transformDirection(0, 1, 0, new Vector3f()).normalize();
			Vector3f f = torso.transformDirection(0, 0, -1, new Vector3f()).normalize();
			tilt = LimbBlend.pelvisTilt(u.x, u.y, u.z, f.x, f.y, f.z, tr, tl);
		}
		if (bodyShown) {
			section(sec, 0, chest, null, 0, 0, 24, 0, 0);
			section(sec, 1, chest, null, 0, 0, 22, 0, 2);
			section(sec, 2, chest, null, 0, 0, 20, 0, 4);
			section(sec, 3, chest, torso, 0.5F, 0, 17.5F, 0, 6.5F);
			section(sec, 4, torso, null, 0, 0, 15, 0, 9);
			section(sec, 5, torso, null, 0, 0, 12, 0, 12);
			if (tilt != 0) {
				tiltFrame(sec, 5, tilt);
			}
			torsoMap.set(sec, 6);
			placer.mapped(torsoMap, d.tsx, d.tsx, d.tsz, d.tsz, 0, false, TORSO);
			emit(ms.torso, 0, true, true, 16, 16, 8, false, SKIN, d.chest, d.torso, -1);
		}

		long tp = lap(0, timing ? System.nanoTime() : 0);
		// ---- the arms: shoulder, elbow, wrist from the arm's three bones; joined at the shoulder
		for (int s = 0; s < 2 && bodyShown; s++) {
			Matrix4f a = bones[d.arm[s]], fo = bones[d.fore[s]], h = bones[d.hand[s]];
			if (hidden(a)) {
				continue;
			}
			float cx = s == 0 ? d.armCx : -d.armCx, top = d.armTop;
			boolean foreOff = hidden(fo), handOff = foreOff || hidden(h);
			int n = 0;
			n = section(sec, n, a, null, 0, cx, top, 0, 0);
			n = section(sec, n, a, null, 0, cx, top - 2, 0, 2);
			n = section(sec, n, a, null, 0, cx, top - 4, 0, 4);
			n = section(sec, n, a, foreOff ? null : fo, 0.5F, cx, top - 6, 0, 6);
			if (!foreOff) {
				n = section(sec, n, fo, null, 0, cx, top - 8, 0, 8);
				n = section(sec, n, fo, handOff ? null : h, 0.5F, cx, top - 10.5F, 0, 10.5F);
				if (!handOff) {
					n = section(sec, n, h, null, 0, cx, top - 12, 0, 12);
				}
			}
			chest.transformPosition(cx, top, 0, va);
			body(va, chest, 0);
			armBlend[s].set(body, sec, n, 2 * d.asz);
			limbMap.set(sec, n);
			placer.blended(armBlend[s], ARM_FREE, d.asx, d.asx, d.asz, d.asz, 0, s == 1, ARM);
			// (no forearm: the arm ends at the elbow; the model draws no stump there, so the mesh closes it)
			emit(ms.armR, 0, true, true, 40, 16, 4, s == 1, SKIN, d.arm[s], d.fore[s], d.hand[s]);
		}

		tp = lap(1, tp);
		// ---- the legs: hip, knee, ankle from the leg's three bones; joined at the hip under the torso
		java.util.Arrays.fill(legVerts, out.count[SKIN]);
		for (int s = 0; s < 2 && bodyShown; s++) {
			Matrix4f l = bones[d.leg[s]], sh = bones[d.shin[s]], ft = bones[d.foot[s]];
			legVerts[s * 2] = legVerts[s * 2 + 1] = out.count[SKIN];
			if (hidden(l)) {
				continue;
			}
			boolean stump = hidden(sh);
			float cx = s == 0 ? d.legCx : -d.legCx;
			int n = 0;
			n = section(sec, n, l, null, 0, cx, 12, 0, 0);
			n = section(sec, n, l, null, 0, cx, 9, 0, 3);
			n = section(sec, n, l, stump ? null : sh, 0.5F, cx, 6, 0, 6);
			if (!stump) {
				n = section(sec, n, sh, null, 0, cx, 4, 0, 8);
				boolean footOff = hidden(ft);
				n = section(sec, n, sh, footOff ? null : ft, 0.5F, cx, 2, 0, 10);
				if (!footOff) {
					n = section(sec, n, ft, null, 0, cx, 0, 0, 12);
				}
			}
			float sock = (s == 0 ? 2 : -2) * d.tsx;
			torso.transformPosition(sock, 12, 0, va);
			body(va, torso, tilt);
			legBlend[s].set(body, sec, n, 2 * d.tsz);
			limbMap.set(sec, n);
			// the top as wide and deep as the torso's half it hangs from, easing to the leg's own box by three rows down
			placer.blended(legBlend[s], LEG_FREE, d.tsx, d.lsx, d.tsz, d.lsz, 3, s == 1, LEG);
			PartMesh mesh = stump ? (s == 0 ? ms.thighR : ms.thighL) : (s == 0 ? ms.legR : ms.legL);
			emit(mesh, 0, false, true, 0, 16, 4, s == 1, SKIN, d.leg[s], d.shin[s], d.foot[s]);
			legVerts[s * 2 + 1] = out.count[SKIN];
		}

		tp = lap(2, tp);
		// ---- the head: the skull rigid on its bone, the jaw on its own (opened further by the mouth)
		Matrix4f head = bones[d.head];
		if (!hidden(head)) {
			placer.rigid(head, d, 0, SKULL);
			emit(ms.skull, 0, true, false, 0, 0, 8, false, SKIN, d.head, -1, -1);
			if (look.hatRows >= 0) {
				emit(ms.skull, HAT_OFFSET, true, false, 32, 0, 8, false, SKIN, d.head, -1, -1);
			}
			boolean jawOn = d.jaw >= 0 && !hidden(bones[d.jaw]);
			if (jawOn) {
				jawM.set(bones[d.jaw]);
				if (look.jaw != 0) {
					// dropped further about its hinge (negative X drops the front, as the model's animations do)
					jawM.translate(0, d.hingeY, d.hingeZ).rotateX((float) Math.toRadians(-look.jaw)).translate(0, -d.hingeY, -d.hingeZ);
				}
				// how far open that is against the skull (the animation's and the mouth's together), hinged again at the ear
				jawRel.set(head).invert().mul(jawM);
				float open = (float) Math.atan2(jawRel.m12(), jawRel.m11());
				open = Math.max(JAW_MIN, Math.min(JAW_MAX, open));
				float earY = d.hingeY + EAR_UP * d.hsy, earZ = d.headZ + EAR_Z * d.hsz;
				jawM.set(head).translate(0, earY, earZ).rotateX(open).translate(0, -earY, -earZ);
				placer.jaw(jawM, head, d, JAW);
				// (the bottom cap's texture is the head's underside, at v 0..8: see Sink.capShift)
				sink.capFrom = (ms.jaw.rows() - 1) * ms.jaw.ringSize() * 4;
				sink.capShift = -MOUTH_ROW;
				emit(ms.jaw, 0, false, true, 0, MOUTH_ROW, 8, false, SKIN, d.jaw, -1, -1);
				if (look.hatRows > MOUTH_ROW) {
					sink.capFrom = (ms.jaw.rows() - 1) * ms.jaw.ringSize() * 4;
					sink.capShift = -MOUTH_ROW;
					emit(ms.jaw, HAT_OFFSET, false, true, 32, MOUTH_ROW, 8, false, SKIN, d.jaw, -1, -1);
				}
				sink.capFrom = Integer.MAX_VALUE;
				mouth(ms, head, jawM, d, out);
			}
		}
		lap(3, tp);
		lastVertices = out.count[0] + out.count[1];
		return true;
	}

	/** A section (SectionMapper's 13 floats) at index n: the point (px, py, pz) of bone a (or a and b blended by t), the
	 * bone's axes, and its row. Returns n + 1. */
	private int section(float[] s, int n, Matrix4f a, Matrix4f b, float t, float px, float py, float pz, float row) {
		int k = n * 13;
		a.transformPosition(px, py, pz, va);
		if (b != null && t > 0) {
			b.transformPosition(px, py, pz, vb);
			va.lerp(vb, t);
		}
		s[k] = va.x / 16;
		s[k + 1] = va.y / 16;
		s[k + 2] = va.z / 16;
		axis(s, k + 3, a, b, t, 1, 0, 0);
		axis(s, k + 6, a, b, t, 0, 1, 0);
		axis(s, k + 9, a, b, t, 0, 0, -1);
		s[k + 12] = row;
		return n + 1;
	}

	private void axis(float[] s, int k, Matrix4f a, Matrix4f b, float t, float x, float y, float z) {
		a.transformDirection(x, y, z, va).normalize();
		if (b != null && t > 0) {
			b.transformDirection(x, y, z, vb).normalize();
			va.lerp(vb, t);
			if (va.lengthSquared() < 1e-8F) {
				a.transformDirection(x, y, z, va);
			}
			va.normalize();
		}
		s[k] = va.x;
		s[k + 1] = va.y;
		s[k + 2] = va.z;
	}

	/** Section i's up and front turned about its right axis by t (radians): the pelvis turning under with the thighs. */
	private static void tiltFrame(float[] s, int i, float t) {
		int k = i * 13;
		float c = (float) Math.cos(t), sn = (float) Math.sin(t);
		float ux = s[k + 6], uy = s[k + 7], uz = s[k + 8], fx = s[k + 9], fy = s[k + 10], fz = s[k + 11];
		s[k + 6] = ux * c - fx * sn;
		s[k + 7] = uy * c - fy * sn;
		s[k + 8] = uz * c - fz * sn;
		s[k + 9] = fx * c + ux * sn;
		s[k + 10] = fy * c + uy * sn;
		s[k + 11] = fz * c + uz * sn;
	}

	/** The body frame a limb joins (LimbBlend): the socket (pixels, into blocks) and the bone's axes, tilted under by t. */
	private void body(Vector3f socket, Matrix4f bone, float t) {
		body[0] = socket.x / 16;
		body[1] = socket.y / 16;
		body[2] = socket.z / 16;
		bone.transformDirection(1, 0, 0, vb).normalize();
		body[3] = vb.x; body[4] = vb.y; body[5] = vb.z;
		bone.transformDirection(0, 1, 0, vb).normalize();
		float ux = vb.x, uy = vb.y, uz = vb.z;
		bone.transformDirection(0, 0, -1, vb).normalize();
		float fx = vb.x, fy = vb.y, fz = vb.z;
		float c = (float) Math.cos(t), sn = (float) Math.sin(t);
		body[6] = ux * c - fx * sn; body[7] = uy * c - fy * sn; body[8] = uz * c - fz * sn;
		body[9] = fx * c + ux * sn; body[10] = fy * c + uy * sn; body[11] = fz * c + uz * sn;
	}

	private void emit(PartMesh mesh, float offset, boolean capTop, boolean capBottom, float u0, float v0, float tw, boolean mirror,
		int layer, int b0, int b1, int b2) {
		sink.layer = layer;
		sink.mirror = mirror;
		sink.quad = 0;
		sink.emitted = 0;
		sink.b0 = b0;
		sink.b1 = b1;
		sink.b2 = b2;
		placer.mirror = mirror;
		mesh.emitPlaced(offset, capTop, capBottom, u0, v0, tw, placer, sink);
		sink.capFrom = Integer.MAX_VALUE;
		sink.capShift = 0;
	}

	// ------------------------------------------------------------------------------------------------------------ mouth

	private final float[] ring = new float[6], ring2 = new float[6], ctr = new float[6], tmp6 = new float[6];
	/** The mouth's colours: the palate and floor (dark), the cheeks' inner side, the teeth. */
	private static final int DARK = 0xFF6A4A48, TOOTH = 0xFFE8E0C8;

	/**
	 * The inside of the mouth, between the skull's bottom ring and the jaw's top ring: the palate under the skull and the
	 * floor on the jaw (dark), the cheeks closing the sides (the face's pixels at the mouth line outside, dark inside, both
	 * stretching as the jaw drops), and a row of uneven teeth along the front of each, a few gone.
	 */
	private void mouth(Meshes ms, Matrix4f head, Matrix4f jaw, Dims d, Frame out) {
		PartMesh sk = ms.skull, jw = ms.jaw;
		int ring0 = sk.ringSize(), lastRow = (sk.rows() - 1) * ring0;
		int ringJ = jw.ringSize();
		if (ring0 != ringJ) {
			return;
		}
		// the palate: a fan over the skull's bottom ring, a little inside it
		float cx = 0, cz = 0;
		for (int k = 0; k < ring0; k++) {
			cx += sk.x(lastRow + k);
			cz += sk.z(lastRow + k);
		}
		cx /= ring0;
		cz /= ring0;
		placer.rigid(head, d, 0, SKULL);
		placer.shade = false;
		fan(sk, lastRow, ring0, cx, MOUTH_ROW - 0.15F, cz, 1, 12, 0, out);
		placer.jaw(jaw, head, d, JAW);
		placer.shade = false;
		fan(jw, 0, ringJ, cx, 0.15F, cz, -1, 0, 0, out);
		// the cheeks: from the skull's ring down to the jaw's, all round but the front
		float hw = 4 * curve(MOUTH_ROW, SKULL_W), hd = 4 * curve(MOUTH_ROW, SKULL_D);
		for (int k = 0; k < ring0; k++) {
			int k1 = (k + 1) % ring0;
			int a = lastRow + k, b = lastRow + k1;
			float ax = sk.x(a), az = sk.z(a), bx = sk.x(b), bz = sk.z(b);
			// (only the back part of each side: from the front the open mouth shows, from the side its front half)
			if (az + bz < -0.2F * hd) {
				continue;
			}
			placer.rigid(head, d, 0, CHEEK);
			placer.place(ax, MOUTH_ROW, az, sk.nx(a), 0, sk.nz(a), ring);
			int ca = placer.color();
			placer.place(bx, MOUTH_ROW, bz, sk.nx(b), 0, sk.nz(b), ring2);
			int cb = placer.color();
			placer.jaw(jaw, head, d, CHEEK);
			placer.place(jw.x(k1), 0, jw.z(k1), jw.nx(k1), 0, jw.nz(k1), ctr);
			int cc = placer.color();
			placer.place(jw.x(k), 0, jw.z(k), jw.nx(k), 0, jw.nz(k), tmp6);
			int cd = placer.color();
			float ua = faceU(ax, az, hw, hd), ub = faceU(bx, bz, hw, hd);
			if (Math.abs(ua - ub) > 4) {
				ub = ua; // across a box corner of the texture: keep one face's pixels
			}
			float v = 8 + MOUTH_ROW;
			// outside: skin; counter-clockwise seen from outside (as PartMesh's quads)
			vert(out, SKIN, ring, ua, v, ca);
			vert(out, SKIN, ring2, ub, v, cb);
			vert(out, SKIN, ctr, ub, v + 0.5F, cc);
			vert(out, SKIN, tmp6, ua, v + 0.5F, cd);
			// inside: dark, a little in from the outside (nothing is culled: the two must not share a plane)
			float in = 0.86F;
			placer.rigid(head, d, 0, CHEEK);
			placer.shade = false;
			placer.place(ax * in, MOUTH_ROW, az * in, -sk.nx(a), 0, -sk.nz(a), ring);
			placer.place(bx * in, MOUTH_ROW, bz * in, -sk.nx(b), 0, -sk.nz(b), ring2);
			placer.jaw(jaw, head, d, CHEEK);
			placer.shade = false;
			placer.place(jw.x(k1) * in, 0, jw.z(k1) * in, -jw.nx(k1), 0, -jw.nz(k1), ctr);
			placer.place(jw.x(k) * in, 0, jw.z(k) * in, -jw.nx(k), 0, -jw.nz(k), tmp6);
			vert(out, MOUTH, tmp6, 1, 1, DARK);
			vert(out, MOUTH, ctr, 2, 1, DARK);
			vert(out, MOUTH, ring2, 2, 2, DARK);
			vert(out, MOUTH, ring, 1, 2, DARK);
		}
		// teeth: hanging from the front of the palate, standing on the front of the floor; uneven, a few gone
		float zf = -hd + 0.55F;
		for (int i = 0; i < 6; i++) {
			float x = -2.6F + i * 1.0F;
			int h = (i * 7 + 3) * 31 % 17;
			if (h % 5 == 0) {
				continue; // gone
			}
			float w = 0.55F + (h % 3) * 0.12F, len = 0.35F + (h % 4) * 0.1F;
			placer.rigid(head, d, 0, SKULL);
			tooth(out, x, w, MOUTH_ROW - 0.05F, MOUTH_ROW - 0.05F + len, zf);
		}
		for (int i = 0; i < 5; i++) {
			float x = -2.2F + i * 1.05F;
			int h = (i * 11 + 5) * 37 % 19;
			if (h % 6 == 1) {
				continue;
			}
			float w = 0.5F + (h % 3) * 0.12F, len = 0.3F + (h % 4) * 0.1F;
			placer.jaw(jaw, head, d, JAW);
			tooth(out, x, w, 0.05F - len, 0.05F, zf + 0.15F);
		}
		placer.shade = true;
	}

	/** A fan of quads over ring row r of a mesh (dark), its centre at (cx, row, cz); dir +1 faces down (the palate),
	 * -1 up (the floor); gore texture pixels from (gu, gv), 3 x 3. */
	private void fan(PartMesh mesh, int r0, int n, float cx, float row, float cz, float dir, float gu, float gv, Frame out) {
		placer.place(cx * 0.9F, row, cz * 0.9F, 0, dir, 0, ctr);
		int cc = DARK;
		for (int k = 0; k < n; k++) {
			int a = r0 + k, b = r0 + (k + 1) % n;
			placer.place(mesh.x(a) * 0.93F, row, mesh.z(a) * 0.93F, 0, dir, 0, ring);
			placer.place(mesh.x(b) * 0.93F, row, mesh.z(b) * 0.93F, 0, dir, 0, ring2);
			float ua = gu + 1.5F + mesh.x(a) * 0.3F, va = gv + 1.5F + mesh.z(a) * 0.3F;
			float ub = gu + 1.5F + mesh.x(b) * 0.3F, vb = gv + 1.5F + mesh.z(b) * 0.3F;
			if (dir > 0) {
				// seen from below
				vert(out, MOUTH, ring2, ub, vb, cc);
				vert(out, MOUTH, ring, ua, va, cc);
				vert(out, MOUTH, ctr, gu + 1.5F, gv + 1.5F, cc);
				vert(out, MOUTH, ctr, gu + 1.5F, gv + 1.5F, cc);
			} else {
				vert(out, MOUTH, ring, ua, va, cc);
				vert(out, MOUTH, ring2, ub, vb, cc);
				vert(out, MOUTH, ctr, gu + 1.5F, gv + 1.5F, cc);
				vert(out, MOUTH, ctr, gu + 1.5F, gv + 1.5F, cc);
			}
		}
	}

	/** One tooth: a small plate across x .. x + w, rows r0 .. r1, at depth z, facing the front (and the back). */
	private void tooth(Frame out, float x, float w, float r0, float r1, float z) {
		placer.place(x + w, r0, z, 0, 0, -1, ring);
		placer.place(x, r0, z, 0, 0, -1, ring2);
		placer.place(x, r1, z, 0, 0, -1, ctr);
		placer.place(x + w, r1, z, 0, 0, -1, tmp6);
		vert(out, MOUTH, ring, 6.2F, 6.2F, TOOTH);
		vert(out, MOUTH, ring2, 8.8F, 6.2F, TOOTH);
		vert(out, MOUTH, ctr, 8.8F, 8.8F, TOOTH);
		vert(out, MOUTH, tmp6, 6.2F, 8.8F, TOOTH);
	}

	private static void vert(Frame out, int layer, float[] p, float u, float v, int c) {
		out.add(layer, p[0], p[1], p[2], p[3], p[4], p[5], u, v, Float.NaN, Float.NaN, c);
	}

	/** The head texture's u (pixels) of a point on the head's outline at the mouth line: the face it is nearest. */
	private static float faceU(float x, float z, float hw, float hd) {
		if (Math.abs(x) / hw > Math.abs(z) / hd) {
			return x > 0 ? 4 - z / hd * 4 : 20 + z / hd * 4; // the right side (u 0..8, back to front), the left (16..24)
		}
		return z > 0 ? 28 + x / hw * 4 : 12 - x / hw * 4; // the back (24..32), the front (8..16)
	}

	// ------------------------------------------------------------------------------------------------------- placement

	/** Places a mesh point (scaled from texture pixels to the model's box, then mapped, blended or rigid) and shades it. */
	private final class Place implements PartMesh.ColorPlacer {
		static final int MAPPED = 0, BLENDED = 1, RIGID = 2;
		int mode, part;
		boolean mirror, shade = true;
		SectionMapper mapper;
		LimbBlend blend;
		Matrix4f rigid;
		/** The jaw skinned to the skull: with this set, a point's place blends from the skull (rigidHead, at the back of the
		 * head) to the jaw (rigid, at the front) by its depth, so only the front of the lower head opens (jawWeight). */
		Matrix4f rigidHead;
		float sx0, sx1, sz0, sz1, sRows;
		float rsx, rsy, rsz, rTop, rZ, rRow0;
		private int color;
		private final float[] tmp = new float[6];
		private final Vector3f p = new Vector3f(), q = new Vector3f();

		void mapped(SectionMapper m, float sx0, float sx1, float sz0, float sz1, float rows, boolean mirror, int part) {
			this.mode = MAPPED;
			this.mapper = m;
			scales(sx0, sx1, sz0, sz1, rows, mirror, part);
		}

		float free;

		void blended(LimbBlend b, float free, float sx0, float sx1, float sz0, float sz1, float rows, boolean mirror, int part) {
			this.mode = BLENDED;
			this.blend = b;
			this.free = free;
			scales(sx0, sx1, sz0, sz1, rows, mirror, part);
		}

		private void scales(float sx0, float sx1, float sz0, float sz1, float rows, boolean mirror, int part) {
			this.sx0 = sx0;
			this.sx1 = sx1;
			this.sz0 = sz0;
			this.sz1 = sz1;
			this.sRows = rows;
			this.mirror = mirror;
			this.part = part;
			this.shade = true;
		}

		void rigid(Matrix4f m, Dims d, float row0, int part) {
			this.mode = RIGID;
			this.rigid = m;
			this.rigidHead = null;
			this.rsx = d.hsx;
			this.rsy = d.hsy;
			this.rsz = d.hsz;
			this.rTop = d.headTop;
			this.rZ = d.headZ;
			this.rRow0 = row0;
			this.part = part;
			this.mirror = false;
			this.shade = true;
		}

		/** The jaw placed by depth between the skull (head) and the jaw bone (jaw): see rigidHead. */
		void jaw(Matrix4f jaw, Matrix4f head, Dims d, int part) {
			rigid(jaw, d, MOUTH_ROW, part);
			this.rigidHead = head;
		}

		private final Vector3f p2 = new Vector3f(), q2 = new Vector3f();

		@Override
		public void place(float x, float row, float z, float nx, float ny, float nz, float[] out) {
			float lx = mirror ? -x : x, lnx = mirror ? -nx : nx;
			if (mode == RIGID) {
				float mx = lx * rsx, my = rTop - (row + rRow0) * rsy, mz = rZ + z * rsz;
				rigid.transformPosition(mx, my, mz, p);
				rigid.transformDirection(lnx / rsx, -ny / rsy, nz / rsz, q);
				if (rigidHead != null) {
					float w = jawWeight(z);
					if (w < 1) {
						rigidHead.transformPosition(mx, my, mz, p2);
						rigidHead.transformDirection(lnx / rsx, -ny / rsy, nz / rsz, q2);
						p2.lerp(p, w, p);
						q2.lerp(q, w, q);
					}
				}
				out[0] = p.x;
				out[1] = p.y;
				out[2] = p.z;
			} else {
				float t = sRows > 0 ? smooth(row / sRows) : 1;
				float sx = sx0 + (sx1 - sx0) * t, sz = sz0 + (sz1 - sz0) * t;
				float mx = lnx / sx, mz = nz / sz, ml = (float) Math.sqrt(mx * mx + ny * ny + mz * mz);
				if (ml < 1e-6F) {
					ml = 1;
				}
				if (mode == MAPPED || row >= free) {
					(mode == MAPPED ? mapper : limbMap).map(lx * sx, row, z * sz, mx / ml, ny / ml, mz / ml, tmp);
				} else {
					blend.map(lx * sx, row, z * sz, mx / ml, ny / ml, mz / ml, tmp);
				}
				out[0] = tmp[0] * 16;
				out[1] = tmp[1] * 16;
				out[2] = tmp[2] * 16;
				q.set(tmp[3], tmp[4], tmp[5]);
			}
			float l = q.length();
			if (!(l > 1e-6F)) {
				q.set(0, 1, 0);
				l = 1;
			}
			float wx = q.x / l, wy = q.y / l, wz = q.z / l;
			if (!shade) {
				out[3] = wx;
				out[4] = wy;
				out[5] = wz;
				color = 0xFFFFFFFF;
				return;
			}
			color = ZombieShading.color(part, x, row + rRowFor(), z, nx, ny, nz, wx, wy, wz);
			// soft skin: the normal leans toward the light from above, so the light wraps round the curves
			float ex = wx, ey = wy + ZombieShading.WRAP, ez = wz;
			float el = (float) Math.sqrt(ex * ex + ey * ey + ez * ez);
			out[3] = ex / el;
			out[4] = ey / el;
			out[5] = ez / el;
		}

		private float rRowFor() {
			return mode == RIGID ? rRow0 : 0;
		}

		@Override
		public int color() {
			return color;
		}
	}

	/** Takes the placed quads into the frame: mirrored layers reversed (mirroring flips their winding), the jaw's bottom cap
	 * moved to the head's underside on the texture, each skin vertex's place on the wound atlas when asked for. */
	private static final class Sink implements PartMesh.ColorSink {
		Frame frame;
		Dims dims;
		int layer, b0, b1, b2, quad, emitted, capFrom = Integer.MAX_VALUE;
		float capShift;
		boolean mirror;
		private final float[] q = new float[4 * 8];
		private final int[] qc = new int[4];
		private final float[] w = new float[2];

		@Override
		public void vertex(float x, float y, float z, float nx, float ny, float nz, float u, float v, int c) {
			if (emitted++ >= capFrom) {
				v += capShift;
			}
			if (!mirror) {
				put(x, y, z, nx, ny, nz, u, v, c);
				return;
			}
			int o = quad * 8;
			q[o] = x; q[o + 1] = y; q[o + 2] = z; q[o + 3] = nx; q[o + 4] = ny; q[o + 5] = nz; q[o + 6] = u; q[o + 7] = v;
			qc[quad] = c;
			if (++quad == 4) {
				quad = 0;
				for (int i = 3; i >= 0; i--) {
					int p = i * 8;
					put(q[p], q[p + 1], q[p + 2], q[p + 3], q[p + 4], q[p + 5], q[p + 6], q[p + 7], qc[i]);
				}
			}
		}

		private void put(float x, float y, float z, float nx, float ny, float nz, float u, float v, int c) {
			float wu = Float.NaN, wv = Float.NaN;
			if (frame.wounds && layer == SKIN && woundUv(u, v)) {
				wu = w[0];
				wv = w[1];
			}
			frame.add(layer, x, y, z, nx, ny, nz, u, v, wu, wv, c);
		}

		/** The wound atlas pixel of skin pixel (u, v) on this part's bones' boxes (the first face whose rectangle has it). */
		private boolean woundUv(float u, float v) {
			return wound(dims, b0, u, v) || wound(dims, b1, u, v) || wound(dims, b2, u, v);
		}

		private boolean wound(Dims d, int bone, float u, float v) {
			if (bone < 0) {
				return false;
			}
			float[] f = d.wound[bone];
			for (int i = 0; i < f.length; i += 8) {
				float u0 = f[i], v0 = f[i + 1], u1 = f[i + 2], v1 = f[i + 3];
				float lo = Math.min(u0, u1) - 1e-3F, hi = Math.max(u0, u1) + 1e-3F, vlo = Math.min(v0, v1) - 1e-3F, vhi = Math.max(v0, v1) + 1e-3F;
				if (u >= lo && u <= hi && v >= vlo && v <= vhi) {
					float a = u1 != u0 ? (u - u0) / (u1 - u0) : 0, b = v1 != v0 ? (v - v0) / (v1 - v0) : 0;
					w[0] = f[i + 4] + (f[i + 6] - f[i + 4]) * a;
					w[1] = f[i + 5] + (f[i + 7] - f[i + 5]) * b;
					return true;
				}
			}
			return false;
		}
	}

	static float smooth(float t) {
		t = t < 0 ? 0 : (t > 1 ? 1 : t);
		return t * t * (3 - 2 * t);
	}

	static float bell(float x, float c, float r) {
		float t = (x - c) / r;
		return t * t >= 1 ? 0 : (1 - t * t) * (1 - t * t);
	}
}
