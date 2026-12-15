import com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile;
import com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSurface;
import com.mzcod.tacticalmovement.client.cosmetics.physics.PartMesh;
import com.mzcod.tacticalmovement.client.cosmetics.physics.SectionMapper;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Offline preview and clipping test of the player body model, in seconds and without the game. It builds the same torso PartMesh
 * the game draws (same profile, same female figure shape, same layer offsets as BodyRig) plus simple arms, legs and a head from
 * BodyProfile, and
 *   1. writes contact sheets (bare and dressed) of that torso test body to compare the shape with the reference, and
 *   2. counts, over 36 camera angles, how many pixels of an inner layer (skin, pants) show through the shirt: any is a clip.
 *
 * It then extends the preview to the WHOLE posed body: head, torso, arms and legs as PartMeshes on the sections BodyRig builds
 * (its joint math copied here in pure Java -- BodyRig itself uses Minecraft classes), mapped with SectionMapper exactly as the
 * game maps them and joined with joinLimbs' blend. Per pose it
 *   3. writes bare and dressed contact sheets (8 yaws x 2 pitches) next to the torso sheets, and
 *   4. measures two limb glitches over those 16 views: "holes" (background pixels fully surrounded by body pixels on the bare
 *      render: a crack between parts or a missing cap) and "pokes" (skin pixels showing inside a covering layer's own coverage --
 *      sleeve over arm, pants over leg, hat over head; the covering layer is rendered alone first, for its coverage mask).
 * Exit code 2 if any pose has pokes, else 1 if the torso's shirt clips.
 *
 * Compile (from the repo root) with the mesh's pure classes, SectionMapper and MeshRaster:
 *   javac -d OUT src/client/java/com/mzcod/tacticalmovement/client/cosmetics/physics/{PartMesh,SectionMapper,BodyProfile,FigureSurface}.java
 *         tools/body-preview/MeshRaster.java tools/body-preview/BodyPreview.java
 *   java -cp OUT BodyPreview [outDir] [human 0|1] [size 0..1]
 */
public class BodyPreview {
	/** The layer offsets the game uses for the torso (BodyRig's PANTS_OFFSET, SHIRT_OFFSET). */
	static final float PANTS = 0.5F, SHIRT = 0.75F;
	/** The game's offsets for the small parts (BodyRig): HAT_OFFSET on the head, JACKET_OFFSET as sleeves and leg pants. */
	static final float HAT = 0.5F, SLEEVE = 0.25F, LEG_PANTS = 0.25F;
	static final int SKIN_RGB = 0xE8C09A, PANTS_RGB = 0x5A6B3A, SHIRT_RGB = 0xA8322E, LIMB_RGB = 0xD9B08C;
	/** The posed body's own skin colours per part (bare sheets), plus the hat's brown. */
	static final int HEAD_RGB = 0xEED0AC, LEG_RGB = 0xC79A72, HAT_RGB = 0x6B4A2A;
	/** Layer ids: skin (every part of the bare body), then one per covering layer the pokes are measured against. */
	static final int ID_SKIN = 1, ID_PANTS = 2, ID_SHIRT = 3, ID_LIMB = 4, ID_HAT = 5, ID_SLEEVE = 6, ID_LEG_PANTS = 7;
	/** The posed body's skin, one id per part: a covering layer's pokes count only ITS OWN part's skin (the right arm's skin
	 * through the right sleeve), since another part's skin in front of a layer (the torso before the far sleeve) is just
	 * occlusion, not a clip. */
	static final int ID_SKIN_HEAD = 8, ID_SKIN_ARM_R = 9, ID_SKIN_ARM_L = 10, ID_SKIN_LEG_R = 11, ID_SKIN_LEG_L = 12;
	/** The skin id under each covering layer, in COVER_NAMES order. */
	static final int[] COVER_SKIN = {ID_SKIN_ARM_R, ID_SKIN_ARM_L, ID_SKIN_LEG_R, ID_SKIN_LEG_L, ID_SKIN_HEAD};
	/** The covering layers, in the order the pokes are printed per pose. */
	static final String[] COVER_NAMES = {"sleeveR", "sleeveL", "pantsR", "pantsL", "hat"};

	/** One preview pose, angles in degrees: bend the chest forward; swing a thigh (+ forward) and bend a knee (+ shin back);
	 * swing an upper arm about the chest's right (+ forward) and bend an elbow (the forearm continues the same swing). */
	record Pose(String name, float bend, float swingR, float swingL, float kneeR, float kneeL, float armR, float armL,
			float elbowR, float elbowL) {
	}

	/** The poses the contact sheets show: standing; walking (thighs +-30, arms +-25 opposite); one arm raised forward 90 with
	 * the elbow bent 90; sneaking (chest bent 30, knees bent 40 -- with a modest thigh swing so the feet stay under the body). */
	static final Pose[] POSES = {new Pose("standing", 0, 0, 0, 0, 0, 0, 0, 0, 0),
		new Pose("walking", 0, 30, -30, 0, 0, -25, 25, 0, 0), new Pose("raised", 0, 0, 0, 0, 0, 90, 0, 90, 0),
		new Pose("sneaking", 30, 15, 15, 40, 40, 0, 0, 0, 0)};

	public static void main(String[] args) throws Exception {
		String out = args.length > 0 ? args[0] : "body-preview-out";
		boolean human = args.length <= 1 || !args[1].equals("0");
		float size = args.length > 2 ? Float.parseFloat(args[2]) : 1;
		new File(out).mkdirs();
		PartMesh mesh = new PartMesh(8, 4, 12, 0.25F);
		long t0 = System.nanoTime();
		mesh.build(BodyProfile.torso(human), new PartMesh.Heights() {
			public float front(float s, float row) {
				return FigureSurface.bust(s, row, size, 0, 0, 1);
			}

			public float back(float s, float row) {
				return FigureSurface.seat(s, row, size, 0, 0, 1);
			}
		});
		System.out.printf("mesh: %d points in %.2f ms%n", mesh.rows() * mesh.ringSize(), (System.nanoTime() - t0) / 1e6);

		// 1. contact sheets (the torso test body)
		float[][] views = {{0, 5}, {35, 5}, {90, 5}, {145, 5}, {180, 5}, {0, -25}, {180, -25}, {0, 30}};
		for (int dressed = 0; dressed <= 1; dressed++) {
			List<String> files = new ArrayList<>();
			for (float[] v : views) {
				MeshRaster r = new MeshRaster(360, 520, 0x8FB8F0);
				r.camera(0, -10, 0, 70, v[0], v[1], 30);
				r.clear();
				drawBody(r, mesh, human, dressed == 1);
				String f = out + "/" + (dressed == 1 ? "dressed" : "bare") + "_" + (int) v[0] + "_" + (int) v[1] + ".png";
				r.writePng(f);
				files.add(f);
			}
			MeshRaster.contactSheet(files, 4, 0.75F, out + "/sheet_" + (dressed == 1 ? "dressed" : "bare") + ".png");
		}

		// 2. clipping: inner layers showing through the shirt
		int worst = 0, total = 0;
		String worstView = "";
		for (int yaw = 0; yaw < 360; yaw += 30) {
			for (int pitch : new int[] {-30, 0, 30}) {
				MeshRaster r = new MeshRaster(400, 400, 0);
				r.camera(0, -6, 0, 40, yaw, pitch, 30);
				r.clear();
				drawLayer(r, mesh, 0, SKIN_RGB, ID_SKIN);
				drawLayer(r, mesh, PANTS, PANTS_RGB, ID_PANTS);
				drawLayer(r, mesh, SHIRT, SHIRT_RGB, ID_SHIRT);
				int through = r.count(ID_SKIN) + r.count(ID_PANTS);
				total += through;
				if (through > worst) {
					worst = through;
					worstView = "yaw " + yaw + " pitch " + pitch;
					r.writePng(out + "/clip_worst.png");
				}
			}
		}
		System.out.println("clipping: " + total + " inner-layer pixels through the shirt over 36 views"
			+ (worst > 0 ? " (worst " + worst + " at " + worstView + ", see clip_worst.png)" : ""));
		System.out.println("sheets: " + new File(out, "sheet_bare.png").getAbsolutePath() + " and sheet_dressed.png");

		// 3+4. the posed whole bodies: their sheets and the hole / poke metrics
		int totalHoles = 0, totalPokes = 0;
		t0 = System.nanoTime();
		for (Pose p : POSES) {
			int[] res = posedBody(out, mesh, human, p);
			totalHoles += res[0];
			totalPokes += res[1];
		}
		System.out.printf("posed bodies: %d hole pixels, %d poke pixels over %d poses x 16 views in %.1f s%n", totalHoles,
			totalPokes, POSES.length, (System.nanoTime() - t0) / 1e9);

		// the posed bodies' pokes are the stricter gate; the torso clipping keeps its exit code
		if (totalPokes > 0) {
			System.exit(2);
		}
		if (total > 0) {
			System.exit(1);
		}
	}
	/**
	 * One pose: builds the body's four meshes and sections, writes its bare and dressed contact sheets
	 * (body_&lt;pose&gt;_bare.png / body_&lt;pose&gt;_dressed.png: 8 yaws x 2 pitches), and measures the holes and pokes over those
	 * 16 views, writing the worst view of each. Returns {hole pixels, poke pixels} summed over the views.
	 */
	static int[] posedBody(String out, PartMesh torsoMesh, boolean human, Pose p) throws Exception {
		PartMesh headMesh = new PartMesh(8, 8, 8, 0.5F);
		headMesh.build(BodyProfile.head(human), null);
		PartMesh armMesh = new PartMesh(3, 4, 12, 0.5F); // the slim arm BodyRig draws (ARM3_MESH)
		armMesh.build(BodyProfile.arm(human), null);
		PartMesh legMesh = new PartMesh(4, 4, 12, 0.5F);
		legMesh.build(BodyProfile.leg(human), null);
		Body b = new Body(torsoMesh, headMesh, armMesh, legMesh, solve(p), human);
		SectionMapper mapper = new SectionMapper();

		final int W = 240, H = 360;
		MeshRaster bare = new MeshRaster(W, H, 0x8FB8F0), dressed = new MeshRaster(W, H, 0x8FB8F0), cover = new MeshRaster(W, H, 0);
		int holes = 0, pokes = 0;
		int worstHoles = 0;
		int[] worstPoke = new int[COVER_NAMES.length], pokeTotal = new int[COVER_NAMES.length];
		List<String> bareFiles = new ArrayList<>(), dressedFiles = new ArrayList<>();
		for (float pitch : new float[] {12, -18}) {
			for (int yaw = 0; yaw < 360; yaw += 45) {
				bare.camera(0, 0.25F, 0, 4.6F, yaw, pitch, 30);
				bare.clear();
				drawPose(bare, mapper, b, false);
				int h = countHoles(bare.ids(), W, H);
				holes += h;
				if (h > worstHoles) {
					worstHoles = h;
					bare.writePng(out + "/body_" + p.name() + "_holes_worst.png");
				}
				String bf = out + "/body_" + p.name() + "_bare_" + yaw + "_" + (int) pitch + ".png";
				bare.writePng(bf);
				bareFiles.add(bf);

				dressed.camera(0, 0.25F, 0, 4.6F, yaw, pitch, 30);
				dressed.clear();
				drawPose(dressed, mapper, b, true);
				String df = out + "/body_" + p.name() + "_dressed_" + yaw + "_" + (int) pitch + ".png";
				dressed.writePng(df);
				dressedFiles.add(df);

				for (int limb = 0; limb < COVER_NAMES.length; limb++) {
					cover.camera(0, 0.25F, 0, 4.6F, yaw, pitch, 30);
					cover.clear();
					drawCoverage(cover, mapper, b, limb);
					int pk = countPokes(dressed.ids(), cover.ids(), COVER_SKIN[limb]);
					pokes += pk;
					pokeTotal[limb] += pk;
					if (pk > worstPoke[limb]) {
						worstPoke[limb] = pk;
						dressed.writePng(out + "/body_" + p.name() + "_poke_" + COVER_NAMES[limb] + ".png");
					}
				}
			}
		}
		MeshRaster.contactSheet(bareFiles, 8, 0.55F, out + "/body_" + p.name() + "_bare.png");
		MeshRaster.contactSheet(dressedFiles, 8, 0.55F, out + "/body_" + p.name() + "_dressed.png");
		StringBuilder sb = new StringBuilder();
		for (int limb = 0; limb < COVER_NAMES.length; limb++) {
			sb.append(String.format(", %s %d", COVER_NAMES[limb], pokeTotal[limb]));
		}
		System.out.printf("pose %-9s holes %5d  pokes %5d (%s )%n", p.name(), holes, pokes, sb.toString().substring(2));
		if (worstHoles > 0) {
			System.out.println("    worst hole view: body_" + p.name() + "_holes_worst.png");
		}
		for (int limb = 0; limb < COVER_NAMES.length; limb++) {
			if (worstPoke[limb] > 0) {
				System.out.println("    worst " + COVER_NAMES[limb] + " view: body_" + p.name() + "_poke_" + COVER_NAMES[limb] + ".png");
			}
		}
		return new int[] {holes, pokes};
	}

	/**
	 * Draws the whole posed body: bare (every part its own skin colour) or dressed (the game's layers over it -- hat 0.5 on the
	 * head, sleeves 0.25 on the arms, pants 0.25 on the legs, pants 0.5 and shirt 0.75 on the torso). Caps as BodyRig draws them
	 * with joinLimbs on: the torso's bottom and the legs' tops open into each other, the rest capped.
	 */
	static void drawPose(MeshRaster r, SectionMapper mapper, Body b, boolean dressed) {
		drawMapped(r, mapper, b.torsoS, b.torso, 0, true, false, SKIN_RGB, ID_SKIN);
		drawMapped(r, mapper, b.headS, b.head, 0, true, true, HEAD_RGB, ID_SKIN_HEAD);
		drawMapped(r, mapper, b.armRS, b.arm, 0, true, true, LIMB_RGB, ID_SKIN_ARM_R);
		drawMapped(r, mapper, b.armLS, b.arm, 0, true, true, LIMB_RGB, ID_SKIN_ARM_L);
		drawMapped(r, mapper, b.legRS, b.leg, 0, false, true, LEG_RGB, ID_SKIN_LEG_R);
		drawMapped(r, mapper, b.legLS, b.leg, 0, false, true, LEG_RGB, ID_SKIN_LEG_L);
		if (dressed) {
			drawMapped(r, mapper, b.torsoS, b.torso, PANTS, true, false, PANTS_RGB, ID_PANTS);
			drawMapped(r, mapper, b.torsoS, b.torso, SHIRT, true, false, SHIRT_RGB, ID_SHIRT);
			drawMapped(r, mapper, b.headS, b.head, HAT, true, true, HAT_RGB, ID_HAT);
			drawMapped(r, mapper, b.armRS, b.arm, SLEEVE, true, true, SHIRT_RGB, ID_SLEEVE);
			drawMapped(r, mapper, b.armLS, b.arm, SLEEVE, true, true, SHIRT_RGB, ID_SLEEVE);
			drawMapped(r, mapper, b.legRS, b.leg, LEG_PANTS, false, true, PANTS_RGB, ID_LEG_PANTS);
			drawMapped(r, mapper, b.legLS, b.leg, LEG_PANTS, false, true, PANTS_RGB, ID_LEG_PANTS);
		}
	}

	/** Draws one covering layer alone (its sleeve, pants leg or the hat) for a coverage mask: 0 right sleeve, 1 left sleeve,
	 * 2 right pants, 3 left pants, 4 hat. */
	static void drawCoverage(MeshRaster r, SectionMapper mapper, Body b, int limb) {
		switch (limb) {
			case 0 -> drawMapped(r, mapper, b.armRS, b.arm, SLEEVE, true, true, SHIRT_RGB, ID_SLEEVE);
			case 1 -> drawMapped(r, mapper, b.armLS, b.arm, SLEEVE, true, true, SHIRT_RGB, ID_SLEEVE);
			case 2 -> drawMapped(r, mapper, b.legRS, b.leg, LEG_PANTS, false, true, PANTS_RGB, ID_LEG_PANTS);
			case 3 -> drawMapped(r, mapper, b.legLS, b.leg, LEG_PANTS, false, true, PANTS_RGB, ID_LEG_PANTS);
			default -> drawMapped(r, mapper, b.headS, b.head, HAT, true, true, HAT_RGB, ID_HAT);
		}
	}

	/** Scratch for drawMapped (BodyRig's own pattern): the sections' floats, the mapped vertex, and a quad's four corners --
	 * positions and normals in separate rings because MeshRaster.quad reads normals from [0..2]. */
	static final float[] SECTION_FLOATS = new float[13 * 16];
	static final float[] MAPPED = new float[6];
	static final float[][] QP = new float[4][3], QN = new float[4][3];
	static int qn;

	/**
	 * Draws one layer of a part's mesh through its sections, exactly as BodyRig.emitMapped does: the sections into a
	 * SectionMapper, the mesh emitted through it, every four vertices a quad into the raster. Reuses its scratch, so nothing is
	 * allocated per vertex.
	 */
	static void drawMapped(MeshRaster r, SectionMapper mapper, Section[] s, PartMesh mesh, float offset, boolean capTop,
			boolean capBottom, int rgb, int id) {
		float[] f = SECTION_FLOATS;
		for (int i = 0; i < s.length; i++) {
			Section x = s[i];
			int k = i * 13;
			f[k] = x.c.x;
			f[k + 1] = x.c.y;
			f[k + 2] = x.c.z;
			f[k + 3] = x.r.x;
			f[k + 4] = x.r.y;
			f[k + 5] = x.r.z;
			f[k + 6] = x.u.x;
			f[k + 7] = x.u.y;
			f[k + 8] = x.u.z;
			f[k + 9] = x.f.x;
			f[k + 10] = x.f.y;
			f[k + 11] = x.f.z;
			f[k + 12] = x.row;
		}
		mapper.set(f, s.length);
		qn = 0;
		mesh.emit(offset, capTop, capBottom, 16, 16, 8, (x, row, z, nx, ny, nz, u, v) -> {
			mapper.map(x, row, z, nx, ny, nz, MAPPED);
			float[] pos = QP[qn], nor = QN[qn];
			pos[0] = MAPPED[0];
			pos[1] = MAPPED[1];
			pos[2] = MAPPED[2];
			nor[0] = MAPPED[3];
			nor[1] = MAPPED[4];
			nor[2] = MAPPED[5];
			if (++qn == 4) {
				r.quad(QP[0], QP[1], QP[2], QP[3], QN[0], QN[1], QN[2], QN[3], rgb, id);
				qn = 0;
			}
		});
	}

	/** Background pixels fully surrounded by body pixels (all 8 neighbours drawn, interior only): a crack between parts or a
	 * missing cap. Counted on the bare render, where every part is drawn. */
	static int countHoles(int[] ids, int w, int h) {
		int n = 0;
		for (int y = 1; y < h - 1; y++) {
			for (int x = 1; x < w - 1; x++) {
				int i = y * w + x;
				if (ids[i] != -1) {
					continue;
				}
				boolean enclosed = true;
				for (int dy = -1; dy <= 1 && enclosed; dy++) {
					for (int dx = -1; dx <= 1; dx++) {
						if (ids[i + dy * w + dx] == -1) {
							enclosed = false;
							break;
						}
					}
				}
				n += enclosed ? 1 : 0;
			}
		}
		return n;
	}

	/** The covered part's own skin showing inside its covering layer's coverage (the layer rendered alone first): a clip. */
	static int countPokes(int[] full, int[] cover, int skin) {
		int n = 0;
		for (int i = 0; i < full.length; i++) {
			if (cover[i] != -1 && full[i] == skin) {
				n++;
			}
		}
		return n;
	}
	/** A vector in blocks (the preview's world: x right, y up, z toward the back). WHY pure Java: BodyRig uses Minecraft's
	 * Vec3, which this offline check cannot import. */
	static final class V {
		final float x, y, z;

		V(float x, float y, float z) {
			this.x = x;
			this.y = y;
			this.z = z;
		}

		V add(V o) {
			return new V(x + o.x, y + o.y, z + o.z);
		}

		V subtract(V o) {
			return new V(x - o.x, y - o.y, z - o.z);
		}

		V scale(double s) {
			return new V((float) (x * s), (float) (y * s), (float) (z * s));
		}

		float dot(V o) {
			return x * o.x + y * o.y + z * o.z;
		}

		V cross(V o) {
			return new V(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x);
		}

		float lengthSqr() {
			return x * x + y * y + z * z;
		}

		V normalize() {
			float l = (float) Math.sqrt(lengthSqr());
			return l > 1.0E-9F ? new V(x / l, y / l, z / l) : new V(0, 1, 0);
		}

		V lerp(V o, double t) {
			return new V((float) (x + (o.x - x) * t), (float) (y + (o.y - y) * t), (float) (z + (o.z - z) * t));
		}
	}

	/** BodyRig.rot: v rotated about the axis k by a radians (Rodrigues' formula). */
	static V rot(V v, V k, double a) {
		double c = Math.cos(a), s = Math.sin(a), kd = k.dot(v);
		V kv = k.cross(v);
		return new V((float) (v.x * c + kv.x * s + k.x * kd * (1 - c)), (float) (v.y * c + kv.y * s + k.y * kd * (1 - c)),
			(float) (v.z * c + kv.z * s + k.z * kd * (1 - c)));
	}

	/** BodyRig.avg: the mean direction of two unit vectors (either one when they cancel). */
	static V avg(V a, V b) {
		V m = a.add(b);
		return m.lengthSqr() < 1.0E-8 ? a : m.normalize();
	}

	/** BodyRig.perp: any unit vector at right angles to u. */
	static V perp(V u) {
		V t = Math.abs(u.y) < 0.9 ? new V(0, 1, 0) : new V(1, 0, 0);
		return t.subtract(u.scale(t.dot(u))).normalize();
	}

	/** BodyRig.Section: one ring of a part -- its centre (blocks), right / up / front axes and the row in part pixels from the
	 * top. The right and front axes carry the part's width and depth shares as their scale (SectionMapper uses directions). */
	record Section(V c, V r, V u, V f, float row) {
	}

	/** The posed skeleton's points and frames: BodyRig.Joints for the angles the preview poses use (no twist, lean, head
	 * rotation or IK targets -- the limbs' joints come straight from their angles). */
	static final class Rig {
		V pelvis, mid, neck;
		V pR, pU, pF, cR, cU, cF, mR, mU, mF;
		V shoulderR, shoulderL, elbowR, elbowL, handR, handL, elbowPoleR, elbowPoleL;
		V hipR, hipL, kneeR, kneeL, footR, footL;
	}

	/**
	 * Poses the skeleton for a preview pose: the chest bent about the pelvis's right by `bend` (BodyRig.solve's chest math),
	 * the shoulders and hips where solve places them, and every limb joint from its angles -- the same joints solve's IK gives
	 * for a hand or foot placed along those directions.
	 */
	static Rig solve(Pose p) {
		Rig j = new Rig();
		V u = new V(0, 1, 0), f = new V(0, 0, -1), r = f.cross(u).normalize(), down = new V(0, -1, 0);
		j.pelvis = new V(0, 0, 0);
		j.pR = r;
		j.pU = u;
		j.pF = f;
		j.cU = rot(u, r, -Math.toRadians(p.bend));
		j.cF = rot(f, r, -Math.toRadians(p.bend));
		j.cR = r;
		j.mid = u.scale(0.375);
		j.neck = j.mid.add(j.cU.scale(0.375));
		j.mU = avg(u, j.cU);
		j.mF = avg(f, j.cF);
		j.mR = j.mF.cross(j.mU).normalize();
		// the slim arm (3 px): the shoulder (4 + armWidth / 2) pixels to the side of the chest, as BodyRig.solve places it
		double armOff = (4 + 3 / 2.0) / 16.0;
		j.shoulderR = j.neck.add(j.cR.scale(armOff)).subtract(j.cU.scale(0.06));
		j.shoulderL = j.neck.subtract(j.cR.scale(armOff)).subtract(j.cU.scale(0.06));
		j.elbowPoleR = j.cF.scale(-1).add(j.cR.scale(0.3));
		j.elbowPoleL = j.cF.scale(-1).subtract(j.cR.scale(0.3));
		// an arm: the upper arm swings about the chest's right (+ forward), the elbow continues the same swing
		V dR = rot(down, j.cR, Math.toRadians(p.armR));
		j.elbowR = j.shoulderR.add(dR.scale(0.375));
		j.handR = j.elbowR.add(rot(down, j.cR, Math.toRadians(p.armR + p.elbowR)).scale(0.375));
		V dL = rot(down, j.cR, Math.toRadians(p.armL));
		j.elbowL = j.shoulderL.add(dL.scale(0.375));
		j.handL = j.elbowL.add(rot(down, j.cR, Math.toRadians(p.armL + p.elbowL)).scale(0.375));
		// a leg: the thigh swings about the pelvis's right (+ forward), the knee bends the shin back by `knee`
		j.hipR = j.pelvis.add(r.scale(0.125));
		j.hipL = j.pelvis.subtract(r.scale(0.125));
		V tR = rot(down, r, Math.toRadians(p.swingR));
		j.kneeR = j.hipR.add(tR.scale(0.375));
		j.footR = j.kneeR.add(rot(down, r, Math.toRadians(p.swingR - p.kneeR)).scale(0.375));
		V tL = rot(down, r, Math.toRadians(p.swingL));
		j.kneeL = j.hipL.add(tL.scale(0.375));
		j.footL = j.kneeL.add(rot(down, r, Math.toRadians(p.swingL - p.kneeL)).scale(0.375));
		return j;
	}

	/** A posed whole body: the four PartMeshes (built once per pose, shared by all its layers) and every part's sections. */
	static final class Body {
		final PartMesh torso, head, arm, leg;
		final Section[] torsoS, headS, armRS, armLS, legRS, legLS;

		Body(PartMesh torso, PartMesh head, PartMesh arm, PartMesh leg, Rig j, boolean human) {
			this.torso = torso;
			this.head = head;
			this.arm = arm;
			this.leg = leg;
			torsoS = torsoSections(j, human);
			// the head on the chest's frame (the preview poses do not turn or pitch it), rows 0 and 8 as BodyRig places it
			headS = new Section[] {new Section(j.neck.add(j.cU.scale(0.5)), j.cR, j.cU, j.cF, 0),
				new Section(j.neck, j.cR, j.cU, j.cF, 8)};
			armRS = armSections(j, true, human);
			armLS = armSections(j, false, human);
			legRS = legSections(j, true, human);
			legLS = legSections(j, false, human);
		}
	}

	/** BodyRig.torso's human-mode sections: a section every row, centres top -> mid -> pelvis, frames chest -> mid -> pelvis,
	 * right and front scaled by the profile's width and depth shares. */
	static Section[] torsoSections(Rig j, boolean human) {
		Section[] s = new Section[13];
		for (int row = 0; row <= 12; row++) {
			boolean upper = row <= 6;
			double t = upper ? row / 6.0 : (row - 6) / 6.0;
			V c = upper ? j.neck.lerp(j.mid, t) : j.mid.lerp(j.pelvis, t);
			V r = (upper ? j.cR.lerp(j.mR, t) : j.mR.lerp(j.pR, t)).normalize();
			V u = (upper ? j.cU.lerp(j.mU, t) : j.mU.lerp(j.pU, t)).normalize();
			V f = (upper ? j.cF.lerp(j.mF, t) : j.mF.lerp(j.pF, t)).normalize();
			s[row] = new Section(c, r.scale(BodyProfile.width(row, human)), u, f.scale(BodyProfile.depth(row, human)), row);
		}
		return s;
	}

	/** An arm's sections (shoulder to hand), joined to the chest as BodyRig.armSections does with joinLimbs on: the arm's top
	 * socket at the torso's top, (4 + armWidth / 2) pixels to the side, turning about the point 2 pixels below its top. */
	static Section[] armSections(Rig j, boolean right, boolean human) {
		Section[] s = right ? limb(j.shoulderR, j.elbowR, j.handR, j.elbowPoleR.scale(-1))
			: limb(j.shoulderL, j.elbowL, j.handL, j.elbowPoleL.scale(-1));
		V socket = j.neck.add(j.cR.scale((right ? 1 : -1) * (4 + 3 / 2.0) / 16.0));
		Section top = s[0];
		V pivot = top.c.subtract(top.u.scale(2 / 16.0));
		return shapeLimb(join(s, socket, pivot, 2, j.cR, j.cU, j.cF), false, human);
	}

	/** A leg's sections (hip to foot), joined to the pelvis as BodyRig.legSections does with joinLimbs on: the leg's top socket
	 * 1.9 * hipWidth pixels to the side of the pelvis, turning about its top. */
	static Section[] legSections(Rig j, boolean right, boolean human) {
		Section[] s = right ? limb(j.hipR, j.kneeR, j.footR, j.pF) : limb(j.hipL, j.kneeL, j.footL, j.pF);
		V socket = j.pelvis.add(j.pR.scale((right ? 1 : -1) * 1.9 * BodyProfile.hipWidth(human) / 16.0));
		return shapeLimb(join(s, socket, s[0].c, 0, j.pR, j.pU, j.pF), true, human);
	}

	/** BodyRig.join: the limb's first JOIN_ROWS (4) pixels blended from the body's frame into the limb's own -- at row 0 the
	 * limb sits on the body at socket, by row 4 it is the limb, in between centre and frame ease across. pivot: the point the
	 * limb turns about, pivotRow pixels down it (the arm's 2, the leg's 0). Sections past the blend stay as they are. */
	static Section[] join(Section[] s, V socket, V pivot, float pivotRow, V r, V u, V f) {
		Section top = s[0];
		int steps = 4;
		List<Section> out = new ArrayList<>();
		for (int i = 0; i < steps; i++) {
			float row = 4 * i / steps;
			double w = row / 4.0;
			// where this row is on the limb, and where it would be on a limb hanging along the body's up
			double above = (pivotRow - row) / 16.0;
			V onBody = socket.subtract(u.scale(row / 16.0)), onLimb = pivot.add(top.u.scale(above));
			V c = onBody.lerp(onLimb, w);
			V uu = u.lerp(top.u, w);
			if (uu.lengthSqr() < 0.04) { // the limb points back along the body (an arm straight up): no sensible blend
				uu = top.u;
			}
			uu = uu.normalize();
			V ff = f.lerp(top.f, w);
			ff = ff.subtract(uu.scale(ff.dot(uu)));
			if (ff.lengthSqr() < 1.0E-6) {
				ff = top.f.subtract(uu.scale(top.f.dot(uu)));
			}
			ff = ff.lengthSqr() < 1.0E-8 ? perp(uu) : ff.normalize();
			out.add(new Section(c, ff.cross(uu).normalize(), uu, ff, row));
		}
		for (Section x : s) {
			if (x.row >= 4) {
				out.add(x);
			}
		}
		return out.toArray(new Section[0]);
	}

	/** BodyRig.limb: a limb from a (top) through the joint b to c -- straight along each bone, and a section at the joint
	 * halfway between the two bones' directions, so it bends smoothly instead of folding. */
	static Section[] limb(V a, V b, V c, V frontHint) {
		V u1 = a.subtract(b).normalize(), u2 = b.subtract(c).normalize();
		V f1 = frontHint.subtract(u1.scale(frontHint.dot(u1)));
		V f2 = frontHint.subtract(u2.scale(frontHint.dot(u2)));
		f1 = f1.lengthSqr() < 1.0E-8 ? perp(u1) : f1.normalize();
		f2 = f2.lengthSqr() < 1.0E-8 ? perp(u2) : f2.normalize();
		V r1 = f1.cross(u1).normalize(), r2 = f2.cross(u2).normalize();
		V um = avg(u1, u2), fm = avg(f1, f2);
		fm = fm.subtract(um.scale(fm.dot(um))).normalize();
		V rm = fm.cross(um).normalize();
		return new Section[] {new Section(a, r1, u1, f1, 0), new Section(a.lerp(b, 4 / 6.0), r1, u1, f1, 4),
			new Section(b, rm, um, fm, 6), new Section(b.lerp(c, 2 / 6.0), r2, u2, f2, 8), new Section(c, r2, u2, f2, 12)};
	}

	/** BodyRig.shapeLimb: the sections' right and front scaled by the limb's profile at each row (human mode), so the mesh takes
	 * the limb's shape; the mapper uses the axes' directions, so only the scale matters. */
	static Section[] shapeLimb(Section[] s, boolean leg, boolean human) {
		if (!human) {
			return s;
		}
		Section[] out = new Section[s.length];
		for (int i = 0; i < s.length; i++) {
			Section x = s[i];
			float w = leg ? BodyProfile.legWidth(x.row, human) : BodyProfile.armWidth(x.row, human);
			float d = leg ? BodyProfile.legDepth(x.row, human) : BodyProfile.armWidth(x.row, human);
			out[i] = new Section(x.c, x.r.scale(w), x.u, x.f.scale(d), x.row);
		}
		return out;
	}
	/** World: x right, y up (= -row), z toward the back; pixels. */
	static void drawLayer(MeshRaster r, PartMesh mesh, float offset, int rgb, int id) {
		List<float[]> quad = new ArrayList<>();
		mesh.emit(offset, true, true, 16, 16, 8, (x, row, z, nx, ny, nz, u, v) -> {
			quad.add(new float[] {x, -row, z, nx, -ny, nz});
			if (quad.size() == 4) {
				float[] a = quad.get(0), b = quad.get(1), c = quad.get(2), d = quad.get(3);
				r.quad(new float[] {a[0], a[1], a[2]}, new float[] {b[0], b[1], b[2]}, new float[] {c[0], c[1], c[2]},
					new float[] {d[0], d[1], d[2]}, new float[] {a[3], a[4], a[5]}, new float[] {b[3], b[4], b[5]},
					new float[] {c[3], c[4], c[5]}, new float[] {d[3], d[4], d[5]}, rgb, id);
				quad.clear();
			}
		});
	}

	static void drawBody(MeshRaster r, PartMesh mesh, boolean human, boolean dressed) {
		drawLayer(r, mesh, 0, SKIN_RGB, ID_SKIN);
		if (dressed) {
			drawLayer(r, mesh, PANTS, PANTS_RGB, ID_PANTS);
			drawLayer(r, mesh, SHIRT, SHIRT_RGB, ID_SHIRT);
		}
		// head 8 x 8 x 8 above the shoulders
		box(r, 0, 4, 0, 4, 4, 4, LIMB_RGB);
		// legs: tops under the hips, shaped by the profile (12 px long, sampled every 2 px)
		float hip = BodyProfile.hipWidth(human);
		for (int side = -1; side <= 1; side += 2) {
			float cx = side * 1.9F * hip;
			for (int row = 0; row < 12; row += 2) {
				float w0 = 2 * BodyProfile.legWidth(row, human), d0 = 2 * BodyProfile.legDepth(row, human);
				box(r, cx, -12 - row - 1, 0, w0, 1, d0, dressed ? PANTS_RGB : LIMB_RGB);
			}
			// arms (slim, 3 px) hanging at the sides
			for (int row = 0; row < 12; row += 2) {
				float w = 1.5F * BodyProfile.armWidth(row, human);
				box(r, side * (4 * BodyProfile.width(0, human) + 1.5F), -row - 1, 0, w, 1, 2 * BodyProfile.armWidth(row, human),
					dressed && row < 6 ? SHIRT_RGB : LIMB_RGB);
			}
		}
	}

	/** An axis-aligned box centred at (cx, cy, cz) with half sizes (hx, hy, hz). */
	static void box(MeshRaster r, float cx, float cy, float cz, float hx, float hy, float hz, int rgb) {
		float[][] c = new float[8][];
		for (int i = 0; i < 8; i++) {
			c[i] = new float[] {cx + ((i & 1) == 0 ? -hx : hx), cy + ((i & 2) == 0 ? -hy : hy), cz + ((i & 4) == 0 ? -hz : hz)};
		}
		int[][] faces = {{0, 1, 3, 2}, {4, 6, 7, 5}, {0, 4, 5, 1}, {2, 3, 7, 6}, {0, 2, 6, 4}, {1, 5, 7, 3}};
		float[][] ns = {{0, 0, -1}, {0, 0, 1}, {0, -1, 0}, {0, 1, 0}, {-1, 0, 0}, {1, 0, 0}};
		for (int f = 0; f < 6; f++) {
			int[] q = faces[f];
			float[] n = ns[f];
			r.quad(c[q[0]], c[q[1]], c[q[2]], c[q[3]], n, n, n, n, rgb, ID_LIMB);
		}
	}
}