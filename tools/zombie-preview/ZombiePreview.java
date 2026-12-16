package com.mzcod.tacticalmovement.client.zombie;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Offline preview of the mesh zombie body (ZombieBody), no game needed: each kind's model (mz_*.bbmodel), posed by its own
 * animations exactly as ZombieModel samples them (the claw over the upper body as well), built by the same ZombieBody the
 * game uses and drawn textured by a small software rasterizer; the Blockbench boxes beside it for comparison. Writes PNG
 * sheets, and times the build of 30 zombies a frame.
 *
 * <pre>
 *   javac -cp gson.jar:joml.jar -d OUT (BbModel, ZombieBody, ZombieShading, ZombieLooks, cosmetics/physics PartMesh,
 *         SectionMapper, LimbBlend, BodyProfile, MaleSurface, FigureSurface) tools/zombie-preview/ZombiePreview.java
 *   java -cp OUT:gson.jar:joml.jar com.mzcod.tacticalmovement.client.zombie.ZombiePreview outDir [repoRoot]
 * </pre>
 * tools/zombie-preview/run.sh does both. Sheets: zombie_&lt;kind&gt;.png (rows: animations; columns: three views of the
 * mesh body and the boxes), mouth.png (the jaw shut, slack, wide), looks.png (every look, the female ones marked),
 * walks.png (every walk and sprint from the side through a step, mesh and boxes), legs.txt (the leg check: how far each
 * knee and foot swings per stepping animation, mesh against boxes) and report.txt.
 */
public final class ZombiePreview {
	static final String MODELS = "src/main/resources/assets/tacticalmovement/models/";
	static final String TEX = "src/main/resources/assets/tacticalmovement/textures/entity/";

	public static void main(String[] args) throws Exception {
		String out = args.length > 0 ? args[0] : "build/zombie-preview";
		String root = args.length > 1 ? args[1] : ".";
		new File(out).mkdirs();
		Tex gore = Tex.load(root + "/" + TEX + "zombie_gore.png"), eyes = Tex.load(root + "/" + TEX + "zombie_eyes.png");
		String[][] frames = {
			{"rest", "", "0"}, {"idle", "idle_1", "0.6"}, {"walk", "walk_1", "0.3"}, {"walk 2", "walk_4", "0.55"}, {"sprint", "sprint_1", "0.2"},
			{"claw", "walk_1", "0.3", "attack", "0.5"}, {"crawl", "crawl_1", "0.4"}, {"crawl fast", "crawl_fast_2", "0.3"},
			{"rise", "rise", "0.9"}, {"duck walk", "duck_walk", "0.3"}, {"latch", "latch", "0.2"}, {"bus tear", "bus_tear_2", "0.6"},
			{"death", "death_back", "1.4"}, {"burn", "burn_1", "0.5"}};
		String[] kinds = {"zombie", "zombie9", "denizen", "giant", "screamer", "soldier"};
		StringBuilder report = new StringBuilder();
		for (String kind : kinds) {
			boolean fem = kind.equals("zombie9");
			String model = fem ? "zombie" : kind;
			BbModel m = BbModel.read(new FileReader(root + "/" + MODELS + "mz_" + model + ".bbmodel", StandardCharsets.UTF_8));
			String skinName = kind.equals("zombie") ? "zombie_1" : fem ? "zombie_9" : "zombie_" + kind;
			Tex skin = Tex.load(root + "/" + TEX + skinName + ".png");
			float female = ZombieLooks.tableWeight("textures/entity/" + skinName + ".png");
			List<BufferedImage> cells = new ArrayList<>();
			List<String> labels = new ArrayList<>();
			for (String[] fr : frames) {
				if (!fr[1].isEmpty() && !m.animations.containsKey(fr[1])) {
					continue;
				}
				Matrix4f[] bones = pose(m, fr);
				ZombieBody.Frame f = new ZombieBody.Frame();
				ZombieBody.Look look = new ZombieBody.Look();
				look.detail = ZombieBody.HIGH;
				look.female = female;
				look.hatRows = ZombieLooks.hatRows(skin.argb, skin.w, skin.h);
				look.jaw = 4;
				if (!new ZombieBody().build(m, bones, look, f)) {
					throw new IllegalStateException(kind + ": model not usable");
				}
				float[] yaws = {200, 270, 340};
				for (float yaw : yaws) {
					Raster r = new Raster(220, 300, 9.5F, 16);
					r.view(yaw, 12);
					r.mesh(f, skin, gore);
					r.boxes(m, bones, skin, gore, eyes, true);
					cells.add(r.image());
					labels.add(fr[0] + " " + (int) yaw);
				}
				Raster r = new Raster(220, 300, 9.5F, 16);
				r.view(200, 12);
				r.boxes(m, bones, skin, gore, eyes, false);
				cells.add(r.image());
				labels.add(fr[0] + " boxes");
			}
			sheet(cells, labels, 4, out + "/zombie_" + kind + ".png");
			report.append(kind).append(": female weight ").append(female).append('\n');
		}
		mouthSheet(root, out, gore, eyes);
		looksSheet(root, out, gore, eyes, report);
		bench(root, out, report);
		benchParallel(BbModel.read(new FileReader(root + "/" + MODELS + "mz_zombie.bbmodel", StandardCharsets.UTF_8)), report);
		boolean ok = check(root, report);
		ok &= legCheck(root, out, report);
		walkSheet(root, out, gore, eyes);
		java.nio.file.Files.writeString(new File(out, "report.txt").toPath(), report.toString());
		System.out.print(report);
		if (!ok) {
			System.exit(1);
		}
	}

	/** The bones for one frame: {label, animation, seconds [, overlay animation, its share 0..1 (the claw)]}. */
	static Matrix4f[] pose(BbModel m, String[] fr) {
		int n = m.bones.size();
		float[] p = new float[n * 9];
		BbModel.Animation a = fr[1].isEmpty() ? null : m.animations.get(fr[1]);
		float t = Float.parseFloat(fr[2]);
		for (int b = 0; b < n; b++) {
			if (a != null) {
				a.sample(b, t, p, b * 9);
			} else {
				// the rest pose: every bone at rest, the stumps' wounds hidden as every animation but the crawlers' has them
				float k = m.bones.get(b).name.endsWith("_wound") ? 0 : 1;
				p[b * 9 + 6] = p[b * 9 + 7] = p[b * 9 + 8] = k;
			}
		}
		if (fr.length > 3) {
			// the claw over the bones it keys, as ZombieModel.pose blends it (at its height: full weight)
			BbModel.Animation at = m.animations.get(fr[3]);
			float swing = Float.parseFloat(fr[4]);
			float w = Math.min(1, (float) Math.sin(swing * Math.PI) * 3);
			float[] tmp = new float[9];
			for (int b = 0; b < n; b++) {
				if (at.keys(b)) {
					at.sample(b, swing * at.length, tmp, 0);
					for (int i = 0; i < 6; i++) {
						p[b * 9 + i] += (tmp[i] - p[b * 9 + i]) * w;
					}
				}
			}
		}
		return ZombieBody.matrices(m, p);
	}

	/** The face close up: the jaw shut, slack and wide, for the zombie and the denizen, front and three quarters. */
	static void mouthSheet(String root, String out, Tex gore, Tex eyes) throws Exception {
		List<BufferedImage> cells = new ArrayList<>();
		List<String> labels = new ArrayList<>();
		for (String model : new String[] {"zombie", "denizen", "screamer", "giant", "soldier"}) {
			BbModel m = BbModel.read(new FileReader(root + "/" + MODELS + "mz_" + model + ".bbmodel", StandardCharsets.UTF_8));
			Tex skin = Tex.load(root + "/" + TEX + (model.equals("zombie") ? "zombie_6" : "zombie_" + model) + ".png");
			Matrix4f[] bones = pose(m, new String[] {"", "", "0"});
			float top = model.equals("denizen") ? 30 : 28;
			for (float jaw : new float[] {0, 34}) {
				ZombieBody.Frame f = new ZombieBody.Frame();
				ZombieBody.Look look = new ZombieBody.Look();
				look.detail = ZombieBody.HIGH;
				look.jaw = jaw;
				new ZombieBody().build(m, bones, look, f);
				for (float yaw : new float[] {180, 270, 0}) {
					Raster r = new Raster(240, 240, 18, top);
					r.view(yaw, 8);
					r.mesh(f, skin, gore);
					r.boxes(m, bones, skin, gore, eyes, true);
					cells.add(r.image());
					labels.add(model + " jaw " + (int) (jaw + 10) + "deg");
				}
			}
		}
		sheet(cells, labels, 6, out + "/mouth.png");
	}

	/** Every look standing, with its female weight (the table, and what femaleScore would guess from its pixels). */
	static void looksSheet(String root, String out, Tex gore, Tex eyes, StringBuilder report) throws Exception {
		BbModel m = BbModel.read(new FileReader(root + "/" + MODELS + "mz_zombie.bbmodel", StandardCharsets.UTF_8));
		Matrix4f[] bones = pose(m, new String[] {"", "idle_1", "0.4"});
		List<BufferedImage> cells = new ArrayList<>();
		List<String> labels = new ArrayList<>();
		report.append("look  table  guess-score\n");
		for (int i = 1; i <= 40; i++) {
			File file = new File(root + "/" + TEX + "zombie_" + i + ".png");
			if (!file.exists()) {
				break;
			}
			Tex skin = Tex.load(file.getPath());
			float table = ZombieLooks.tableWeight("textures/entity/zombie_" + i + ".png");
			float score = ZombieLooks.femaleScore(skin.argb, skin.w, skin.h);
			report.append(String.format("%4d  %5.2f  %5.2f%n", i, table, score));
			ZombieBody.Frame f = new ZombieBody.Frame();
			ZombieBody.Look look = new ZombieBody.Look();
			look.detail = ZombieBody.HIGH;
			look.female = Float.isNaN(table) ? ZombieLooks.guessWeight(skin.argb, skin.w, skin.h) : table;
			look.hatRows = ZombieLooks.hatRows(skin.argb, skin.w, skin.h);
			report.append(String.format("      hat layer down to row %.0f%n", look.hatRows));
			look.jaw = 4;
			new ZombieBody().build(m, bones, look, f);
			for (float yaw : new float[] {200, 290}) {
				Raster r = new Raster(200, 280, 9, 16);
				r.view(yaw, 10);
				r.mesh(f, skin, gore);
				r.boxes(m, bones, skin, gore, eyes, true);
				cells.add(r.image());
				labels.add("look " + i + (look.female > 0 ? " female " + look.female : ""));
			}
		}
		sheet(cells, labels, 8, out + "/looks.png");
	}

	/** 30 zombies a frame, each its own animation and time: how long the build takes, per detail level. */
	static void bench(String root, String out, StringBuilder report) throws Exception {
		BbModel m = BbModel.read(new FileReader(root + "/" + MODELS + "mz_zombie.bbmodel", StandardCharsets.UTF_8));
		String[] anims = {"walk_1", "walk_3", "sprint_2", "idle_2", "crawl_1", "walk_7"};
		ZombieBody body = new ZombieBody();
		ZombieBody.Frame[] frames = new ZombieBody.Frame[30];
		for (int i = 0; i < 30; i++) {
			frames[i] = new ZombieBody.Frame();
		}
		ZombieBody.Look look = new ZombieBody.Look();
		look.hatRows = 3; // a cap (most looks)
		ZombieBody.timing = Boolean.getBoolean("zp.timing");
		for (int level = 0; level < 3; level++) {
			java.util.Arrays.fill(ZombieBody.PART_NS, 0);
			look.detail = level;
			long verts = 0, ns = 0;
			int frameCount = 400;
			for (int fr = 0; fr < frameCount; fr++) {
				for (int z = 0; z < 30; z++) {
					Matrix4f[] bones = pose(m, new String[] {"", anims[z % anims.length], String.valueOf((fr + z * 7) * 0.016F)});
					look.jaw = (fr + z) % 20;
					look.female = z % 7 == 0 ? 0.2F : 0;
					long t0 = System.nanoTime();
					body.build(m, bones, look, frames[z]);
					long t = System.nanoTime() - t0;
					if (fr >= 100) {
						ns += t;
						verts += frames[z].count[0] + frames[z].count[1];
					}
				}
			}
			int measured = frameCount - 100;
			report.append(String.format("bench detail %d: %.3f ms a frame for 30 zombies (build only), %d vertices a zombie%n", level,
				ns / 1.0E6 / measured, verts / (measured * 30L)));
			if (ZombieBody.timing) {
				long[] t = ZombieBody.PART_NS;
				report.append(String.format("   torso %.2f, arms %.2f, legs %.2f, head %.2f ms a frame%n", t[0] / 1.0E6 / frameCount,
					t[1] / 1.0E6 / frameCount, t[2] / 1.0E6 / frameCount, t[3] / 1.0E6 / frameCount));
				java.util.Arrays.fill(t, 0);
			}
		}
	}

	/**
	 * Every kind, every animation, a few times through each, every detail level: the mesh body must come out finite, with
	 * both layers drawn, and every vertex within 6 pixels of the boxes it replaces (the boxes' own bounds as posed). Prints
	 * the worst and fails (exit 1) on any NaN or anything further out.
	 */
	static boolean check(String root, StringBuilder report) throws Exception {
		boolean ok = true;
		int builds = 0;
		float worst = 0;
		String worstAt = "";
		for (String model : new String[] {"zombie", "denizen", "giant", "screamer", "soldier"}) {
			BbModel m = BbModel.read(new FileReader(root + "/" + MODELS + "mz_" + model + ".bbmodel", StandardCharsets.UTF_8));
			ZombieBody body = new ZombieBody();
			ZombieBody.Frame f = new ZombieBody.Frame();
			f.wounds = true;
			for (String anim : new java.util.TreeSet<>(m.animations.keySet())) {
				BbModel.Animation a = m.animations.get(anim);
				for (int k = 0; k < 4; k++) {
					Matrix4f[] bones = pose(m, new String[] {"", anim, String.valueOf(a.length * k / 3.0F)});
					float[] box = bounds(m, bones);
					for (int level = 0; level < 3; level++) {
						ZombieBody.Look look = new ZombieBody.Look();
						look.detail = level;
						look.jaw = k * 10;
						look.female = k == 2 ? 0.2F : 0;
						if (!body.build(m, bones, look, f)) {
							report.append("CHECK FAIL ").append(model).append(": not built\n");
							return false;
						}
						builds++;
						for (int layer = 0; layer < 2; layer++) {
							float[] d = f.data[layer];
							for (int i = 0; i < f.count[layer]; i++) {
								int o = i * ZombieBody.STRIDE;
								for (int c = 0; c < 6; c++) {
									if (!Float.isFinite(d[o + c])) {
										report.append("CHECK FAIL ").append(model).append(' ').append(anim).append(": NaN\n");
										return false;
									}
								}
								float out = 0;
								for (int c = 0; c < 3; c++) {
									out = Math.max(out, Math.max(box[c] - d[o + c], d[o + c] - box[c + 3]));
								}
								if (out > worst) {
									worst = out;
									worstAt = model + " " + anim + " t" + k + " detail " + level;
								}
							}
						}
						if (f.count[0] == 0) {
							ok = false;
							report.append("CHECK FAIL ").append(model).append(' ').append(anim).append(": no skin\n");
						}
					}
				}
			}
		}
		ok &= worst <= 6;
		report.append(String.format("check %s: %d builds, every vertex finite, furthest outside the boxes %.2f px (%s)%n", ok ? "OK" : "FAIL",
			builds, worst, worstAt));
		return ok;
	}

	/** A foot (the sole's centre) that swings less than this over a walk's or sprint's cycle (pixels, against the hips) reads
	 * as a leg not walking (a full stride is 12..18; walk_9's dead leg was 1.7, walk_7's stiff one 4.7); a duck walk's or
	 * crawl's short kicks less than LEG_MIN_SHORT. */
	static final float LEG_MIN_SWING = 6, LEG_MIN_SHORT = 4;
	/** In a walk or sprint the shorter leg's foot must swing at least this share of the other's (a limp or a dragged leg is
	 * smaller, not still). */
	static final float LEG_MIN_PAIR = 0.45F;
	/** The mesh leg must keep at least this share of the boxes' swing (knee and foot). */
	static final float LEG_MIN_SHARE = 0.75F;

	/**
	 * Leg motion per stepping animation (every walk, sprint, duck walk and crawl of every model): over one cycle, how far
	 * each leg's knee and foot travel against the hips (the root bone's frame), in the boxes (the bones: the shin's pivot,
	 * the foot's sole) and in the mesh body (the leg's own vertices at the knee's and the sole's rows, as drawn). Flags a
	 * style whose mesh leg moves much less than its boxes, or whose foot (either) barely moves at all. Writes a table into
	 * the report (and legs.txt); false on any flag.
	 */
	static boolean legCheck(String root, String out, StringBuilder report) throws Exception {
		boolean ok = true;
		StringBuilder t = new StringBuilder();
		t.append("leg swing over one cycle (px against the hips; R = right leg, L = left): box knee / mesh knee, box foot / mesh foot\n");
		for (String model : new String[] {"zombie", "denizen", "giant", "screamer", "soldier"}) {
			BbModel m = BbModel.read(new FileReader(root + "/" + MODELS + "mz_" + model + ".bbmodel", StandardCharsets.UTF_8));
			ZombieBody.Dims d = ZombieBody.dims(m);
			ZombieBody body = new ZombieBody();
			ZombieBody.Frame f = new ZombieBody.Frame();
			for (String anim : new java.util.TreeSet<>(m.animations.keySet())) {
				if (!(anim.startsWith("walk_") || anim.startsWith("sprint_") || anim.equals("duck_walk") || anim.startsWith("crawl_")
					&& !anim.contains("idle") && !anim.contains("fall") && !anim.contains("death") && !anim.contains("burn")
					&& !anim.contains("attack"))) {
					continue;
				}
				BbModel.Animation a = m.animations.get(anim);
				int steps = 36;
				float[][][] pts = new float[8][steps][]; // per side: box knee, mesh knee, box foot, mesh foot
				boolean legsOn = true;
				for (int k = 0; k < steps; k++) {
					Matrix4f[] bones = pose(m, new String[] {"", anim, String.valueOf(a.length * k / steps)});
					ZombieBody.Look look = new ZombieBody.Look();
					look.detail = ZombieBody.HIGH;
					body.build(m, bones, look, f);
					Matrix4f inv = new Matrix4f(bones[d.root]).invert();
					for (int s = 0; s < 2; s++) {
						if (ZombieBody.hidden(bones[d.shin[s]]) || ZombieBody.hidden(bones[d.foot[s]])) {
							legsOn = false;
							break;
						}
						BbModel.Bone shin = m.bones.get(d.shin[s]);
						float cx = s == 0 ? d.legCx : -d.legCx;
						Vector3f v = new Vector3f();
						bones[d.shin[s]].transformPosition(shin.px, shin.py, shin.pz, v);
						inv.transformPosition(v);
						pts[s * 4][k] = new float[] {v.x, v.y, v.z};
						bones[d.foot[s]].transformPosition(cx, 0, 0, v);
						inv.transformPosition(v);
						pts[s * 4 + 2][k] = new float[] {v.x, v.y, v.z};
						pts[s * 4 + 1][k] = meshRow(f, body.legVerts[s * 2], body.legVerts[s * 2 + 1], 6, inv);
						pts[s * 4 + 3][k] = meshRow(f, body.legVerts[s * 2], body.legVerts[s * 2 + 1], 12, inv);
					}
					if (!legsOn) {
						break;
					}
				}
				if (!legsOn) {
					continue; // a crawler on thigh stumps: no knee or foot to swing
				}
				float[] r = new float[8];
				for (int i = 0; i < 8; i++) {
					r[i] = spread(pts[i]);
				}
				StringBuilder flags = new StringBuilder();
				boolean stepping = anim.startsWith("walk_") || anim.startsWith("sprint_");
				float min = stepping ? LEG_MIN_SWING : LEG_MIN_SHORT;
				for (int s = 0; s < 2; s++) {
					String side = s == 0 ? "R" : "L";
					float bk = r[s * 4], mk = r[s * 4 + 1], bf = r[s * 4 + 2], mf = r[s * 4 + 3];
					if (bf < min || mf < min) {
						flags.append(" ").append(side).append(" foot still");
					} else if (stepping && Math.min(bf, mf) < LEG_MIN_PAIR * Math.max(r[(1 - s) * 4 + 2], r[(1 - s) * 4 + 3])) {
						flags.append(" ").append(side).append(" foot lags the other");
					}
					if (bk > 1 && mk < bk * LEG_MIN_SHARE || bf > 1 && mf < bf * LEG_MIN_SHARE) {
						flags.append(" ").append(side).append(" mesh loses motion");
					}
				}
				t.append(String.format("%-9s %-14s R %5.1f / %5.1f  %5.1f / %5.1f   L %5.1f / %5.1f  %5.1f / %5.1f%s%n", model, anim,
					r[0], r[1], r[2], r[3], r[4], r[5], r[6], r[7], flags.length() > 0 ? "   <<" + flags : ""));
				if (flags.length() > 0) {
					ok = false;
				}
			}
		}
		java.nio.file.Files.writeString(new File(out, "legs.txt").toPath(), t.toString());
		report.append(t);
		report.append("leg check ").append(ok ? "OK" : "FAIL: a leg barely moves (see legs.txt)").append('\n');
		return ok;
	}

	/** The centre of a leg's skin vertices (vertex range from .. to) at one row of the leg (its texture v is 20 + row: the
	 * leg's side faces start 4 below the top face, at v 16), in the frame inv takes them to. */
	static float[] meshRow(ZombieBody.Frame f, int from, int to, float row, Matrix4f inv) {
		float[] d = f.data[ZombieBody.SKIN];
		double x = 0, y = 0, z = 0;
		int n = 0;
		for (int i = from; i < to; i++) {
			int o = i * ZombieBody.STRIDE;
			if (Math.abs(d[o + 7] - 20 - row) < 0.01F) {
				x += d[o];
				y += d[o + 1];
				z += d[o + 2];
				n++;
			}
		}
		if (n == 0) {
			return new float[] {Float.NaN, Float.NaN, Float.NaN};
		}
		Vector3f v = inv.transformPosition((float) (x / n), (float) (y / n), (float) (z / n), new Vector3f());
		return new float[] {v.x, v.y, v.z};
	}

	/** The furthest apart two points of a path are (pixels); NaN in any point: 0. */
	static float spread(float[][] p) {
		float best = 0;
		for (float[] a : p) {
			for (float[] b : p) {
				float dx = a[0] - b[0], dy = a[1] - b[1], dz = a[2] - b[2];
				float dd = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
				if (!Float.isFinite(dd)) {
					return 0;
				}
				best = Math.max(best, dd);
			}
		}
		return best;
	}

	/** Every walk, sprint and the duck walk of the zombie model from the side, through the cycle: the mesh body in four
	 * phases, then the boxes in the same four (walks.png). */
	static void walkSheet(String root, String out, Tex gore, Tex eyes) throws Exception {
		BbModel m = BbModel.read(new FileReader(root + "/" + MODELS + "mz_zombie.bbmodel", StandardCharsets.UTF_8));
		Tex skin = Tex.load(root + "/" + TEX + "zombie_1.png");
		List<BufferedImage> cells = new ArrayList<>();
		List<String> labels = new ArrayList<>();
		List<String> anims = new ArrayList<>();
		for (int i = 1; i <= 11; i++) {
			anims.add("walk_" + i);
		}
		for (int i = 1; i <= 11; i++) {
			anims.add("sprint_" + i);
		}
		anims.add("duck_walk");
		for (String anim : anims) {
			BbModel.Animation a = m.animations.get(anim);
			if (a == null) {
				continue;
			}
			for (int mesh = 1; mesh >= 0; mesh--) {
				for (int k = 0; k < 4; k++) {
					Matrix4f[] bones = pose(m, new String[] {"", anim, String.valueOf(a.length * k / 8)});
					Raster r = new Raster(150, 200, 6, 16);
					r.view(270, 6);
					if (mesh == 1) {
						ZombieBody.Frame f = new ZombieBody.Frame();
						ZombieBody.Look look = new ZombieBody.Look();
						look.detail = ZombieBody.HIGH;
						look.hatRows = ZombieLooks.hatRows(skin.argb, skin.w, skin.h);
						new ZombieBody().build(m, bones, look, f);
						r.mesh(f, skin, gore);
						r.boxes(m, bones, skin, gore, eyes, true);
					} else {
						r.boxes(m, bones, skin, gore, eyes, false);
					}
					cells.add(r.image());
					labels.add(anim + (mesh == 1 ? " mesh " : " boxes ") + k + "/8");
				}
			}
		}
		sheet(cells, labels, 8, out + "/walks.png");
	}

	/** The posed boxes' bounds (pixels): min x, y, z, max x, y, z. */
	static float[] bounds(BbModel m, Matrix4f[] bones) {
		float[] b = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
		Vector3f v = new Vector3f();
		for (int i = 0; i < bones.length; i++) {
			if (ZombieBody.hidden(bones[i])) {
				continue;
			}
			for (BbModel.Cube c : m.bones.get(i).cubes) {
				for (int k = 0; k < 8; k++) {
					bones[i].transformPosition((k & 1) == 0 ? c.x0 : c.x1, (k & 2) == 0 ? c.y0 : c.y1, (k & 4) == 0 ? c.z0 : c.z1, v);
					b[0] = Math.min(b[0], v.x); b[1] = Math.min(b[1], v.y); b[2] = Math.min(b[2], v.z);
					b[3] = Math.max(b[3], v.x); b[4] = Math.max(b[4], v.y); b[5] = Math.max(b[5], v.z);
				}
			}
		}
		return b;
	}

	/** The same 30 zombies built the way the game does it (ZombieFigure.flush): all at once, over the common pool's threads. */
	static void benchParallel(BbModel m, StringBuilder report) {
		String[] anims = {"walk_1", "walk_3", "sprint_2", "idle_2", "crawl_1", "walk_7"};
		ThreadLocal<ZombieBody> bodies = ThreadLocal.withInitial(ZombieBody::new);
		ZombieBody.Frame[] frames = new ZombieBody.Frame[30];
		for (int i = 0; i < 30; i++) {
			frames[i] = new ZombieBody.Frame();
		}
		for (int level = 0; level < 3; level++) {
			final int lv = level;
			long ns = 0;
			int frameCount = 400;
			for (int fr = 0; fr < frameCount; fr++) {
				Matrix4f[][] bones = new Matrix4f[30][];
				for (int z = 0; z < 30; z++) {
					bones[z] = pose(m, new String[] {"", anims[z % anims.length], String.valueOf((fr + z * 7) * 0.016F)});
				}
				final int f0 = fr;
				long t0 = System.nanoTime();
				java.util.stream.IntStream.range(0, 30).parallel().forEach(z -> {
					ZombieBody.Look look = new ZombieBody.Look();
					look.detail = lv;
					look.hatRows = 3;
					look.jaw = (f0 + z) % 20;
					bodies.get().build(m, bones[z], look, frames[z]);
				});
				if (fr >= 100) {
					ns += System.nanoTime() - t0;
				}
			}
			report.append(String.format("bench detail %d, parallel on %d threads: %.3f ms a frame for 30 zombies%n", level,
				java.util.concurrent.ForkJoinPool.getCommonPoolParallelism() + 1, ns / 1.0E6 / (frameCount - 100)));
		}
	}

	static void sheet(List<BufferedImage> cells, List<String> labels, int perRow, String path) throws Exception {
		int w = cells.get(0).getWidth(), h = cells.get(0).getHeight();
		int rows = (cells.size() + perRow - 1) / perRow;
		BufferedImage img = new BufferedImage(perRow * w, rows * (h + 16), BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		g.setColor(new Color(30, 30, 34));
		g.fillRect(0, 0, img.getWidth(), img.getHeight());
		g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
		for (int i = 0; i < cells.size(); i++) {
			int x = i % perRow * w, y = i / perRow * (h + 16);
			g.drawImage(cells.get(i), x, y + 16, null);
			g.setColor(Color.WHITE);
			g.drawString(labels.get(i), x + 4, y + 12);
		}
		g.dispose();
		ImageIO.write(img, "png", new File(path));
	}

	/** A texture's pixels (ARGB). */
	static final class Tex {
		final int w, h;
		final int[] argb;

		Tex(BufferedImage img) {
			w = img.getWidth();
			h = img.getHeight();
			argb = img.getRGB(0, 0, w, h, null, 0, w);
		}

		static Tex load(String path) throws Exception {
			return new Tex(ImageIO.read(new File(path)));
		}

		/** Nearest pixel at texture pixels (u, v) of a texture size wide (the model's uv size). */
		int at(float u, float v, float size) {
			int x = (int) Math.floor(u / size * w), y = (int) Math.floor(v / size * h);
			x = Math.max(0, Math.min(w - 1, x));
			y = Math.max(0, Math.min(h - 1, y));
			return argb[y * w + x];
		}
	}

	/** A small orthographic, z-buffered, textured rasterizer (model pixels in, the model turned by yaw and tilted by pitch). */
	static final class Raster {
		final int w, h;
		final float scale, centreY;
		final int[] color;
		final float[] depth;
		float cy, sy, cp, sp;
		private static final float[] L0 = norm(0.2F, 1F, -0.7F), L1 = norm(-0.2F, 1F, 0.7F);

		Raster(int w, int h, float scale, float centreY) {
			this.w = w;
			this.h = h;
			this.scale = scale;
			this.centreY = centreY;
			color = new int[w * h];
			depth = new float[w * h];
			java.util.Arrays.fill(color, 0xFF4A4E5A);
			java.util.Arrays.fill(depth, Float.MAX_VALUE);
		}

		/** yaw: the view's turn about the model (180: looking at its front, which faces -z); pitch: from above (degrees). */
		void view(float yaw, float pitch) {
			cy = (float) Math.cos(Math.toRadians(yaw));
			sy = (float) Math.sin(Math.toRadians(yaw));
			cp = (float) Math.cos(Math.toRadians(pitch));
			sp = (float) Math.sin(Math.toRadians(pitch));
		}

		private final float[] sx = new float[3], syy = new float[3], sz = new float[3];

		/** Into screen x, y and depth (toward the viewer is smaller). */
		void project(float x, float y, float z, int i) {
			// turn about y: the viewer at +z rotated by yaw
			float rx = x * cy - z * sy, rz = x * sy + z * cy;
			float ry = y - centreY;
			float ty = ry * cp - rz * sp, tz = ry * sp + rz * cp;
			sx[i] = w / 2F + rx * scale;
			syy[i] = h / 2F - ty * scale;
			sz[i] = -tz;
		}

		void mesh(ZombieBody.Frame f, Tex skin, Tex gore) {
			layer(f, ZombieBody.SKIN, skin, 64);
			layer(f, ZombieBody.MOUTH, gore, 16);
		}

		private void layer(ZombieBody.Frame f, int layer, Tex tex, float size) {
			float[] d = f.data[layer];
			for (int q = 0; q + 3 < f.count[layer]; q += 4) {
				tri(d, f.color[layer], q, q + 1, q + 2, tex, size, false);
				tri(d, f.color[layer], q, q + 2, q + 3, tex, size, false);
			}
		}

		/** The model's boxes: all of them, or (extrasOnly) the ones the mesh body does not replace, with their textures. */
		void boxes(BbModel m, Matrix4f[] bones, Tex skin, Tex gore, Tex eyes, boolean extrasOnly) {
			float[] d = new float[4 * ZombieBody.STRIDE];
			int[] c = {-1, -1, -1, -1};
			Vector3f v = new Vector3f(), n = new Vector3f();
			for (int i = 0; i < bones.length; i++) {
				if (ZombieBody.hidden(bones[i])) {
					continue;
				}
				for (BbModel.Cube cube : m.bones.get(i).cubes) {
					if (extrasOnly && cube.replaced) {
						continue;
					}
					float[] xs = {cube.x0, cube.x1}, ys = {cube.y0, cube.y1}, zs = {cube.z0, cube.z1};
					for (int face = 0; face < 6; face++) {
						float[] uv = cube.uv[face];
						if (uv == null) {
							continue;
						}
						int tx = cube.texture[face];
						Tex t = tx == 0 ? skin : tx == 1 ? eyes : gore;
						float size = tx < m.uvSize.length ? m.uvSize[tx] : 64;
						bones[i].transformDirection(NORMALS[face][0], NORMALS[face][1], NORMALS[face][2], n).normalize();
						for (int k = 0; k < 4; k++) {
							int[] cr = ZOMBIE_CORNERS[face][CCW[k]];
							bones[i].transformPosition(xs[cr[0]], ys[cr[1]], zs[cr[2]], v);
							int o = k * ZombieBody.STRIDE;
							d[o] = v.x; d[o + 1] = v.y; d[o + 2] = v.z;
							d[o + 3] = n.x; d[o + 4] = n.y; d[o + 5] = n.z;
							int kk = CCW[k];
							d[o + 6] = kk == 0 || kk == 3 ? uv[0] : uv[2];
							d[o + 7] = kk < 2 ? uv[1] : uv[3];
						}
						tri(d, c, 0, 1, 2, t, size, cube.glowing);
						tri(d, c, 0, 2, 3, t, size, cube.glowing);
					}
				}
			}
		}

		static final int[][][] ZOMBIE_CORNERS = {
			{{1, 1, 0}, {0, 1, 0}, {0, 0, 0}, {1, 0, 0}}, {{1, 1, 1}, {1, 1, 0}, {1, 0, 0}, {1, 0, 1}},
			{{0, 1, 1}, {1, 1, 1}, {1, 0, 1}, {0, 0, 1}}, {{0, 1, 0}, {0, 1, 1}, {0, 0, 1}, {0, 0, 0}},
			{{0, 1, 0}, {1, 1, 0}, {1, 1, 1}, {0, 1, 1}}, {{0, 0, 1}, {1, 0, 1}, {1, 0, 0}, {0, 0, 0}}};
		static final int[] CCW = {0, 3, 2, 1};
		static final float[][] NORMALS = {{0, 0, -1}, {1, 0, 0}, {0, 0, 1}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}};

		private void tri(float[] d, int[] col, int a, int b, int c, Tex tex, float size, boolean glow) {
			int[] ids = {a, b, c};
			for (int i = 0; i < 3; i++) {
				int o = ids[i] * ZombieBody.STRIDE;
				project(d[o], d[o + 1], d[o + 2], i);
			}
			float area = (sx[1] - sx[0]) * (syy[2] - syy[0]) - (sx[2] - sx[0]) * (syy[1] - syy[0]);
			if (Math.abs(area) < 1e-6F) {
				return;
			}
			int x0 = Math.max(0, (int) Math.floor(Math.min(sx[0], Math.min(sx[1], sx[2]))));
			int x1 = Math.min(w - 1, (int) Math.ceil(Math.max(sx[0], Math.max(sx[1], sx[2]))));
			int y0 = Math.max(0, (int) Math.floor(Math.min(syy[0], Math.min(syy[1], syy[2]))));
			int y1 = Math.min(h - 1, (int) Math.ceil(Math.max(syy[0], Math.max(syy[1], syy[2]))));
			for (int y = y0; y <= y1; y++) {
				for (int x = x0; x <= x1; x++) {
					float px = x + 0.5F, py = y + 0.5F;
					float w0 = ((sx[1] - px) * (syy[2] - py) - (sx[2] - px) * (syy[1] - py)) / area;
					float w1 = ((sx[2] - px) * (syy[0] - py) - (sx[0] - px) * (syy[2] - py)) / area;
					float w2 = 1 - w0 - w1;
					if (w0 < 0 || w1 < 0 || w2 < 0) {
						continue;
					}
					float z = w0 * sz[0] + w1 * sz[1] + w2 * sz[2];
					int i = y * w + x;
					if (z >= depth[i]) {
						continue;
					}
					int oa = a * ZombieBody.STRIDE, ob = b * ZombieBody.STRIDE, oc = c * ZombieBody.STRIDE;
					float u = w0 * d[oa + 6] + w1 * d[ob + 6] + w2 * d[oc + 6];
					float v = w0 * d[oa + 7] + w1 * d[ob + 7] + w2 * d[oc + 7];
					int t = tex.at(u, v, size);
					if ((t >>> 24) < 26) {
						continue;
					}
					float nx = w0 * d[oa + 3] + w1 * d[ob + 3] + w2 * d[oc + 3];
					float ny = w0 * d[oa + 4] + w1 * d[ob + 4] + w2 * d[oc + 4];
					float nz = w0 * d[oa + 5] + w1 * d[ob + 5] + w2 * d[oc + 5];
					float nl = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
					if (nl > 0) {
						nx /= nl;
						ny /= nl;
						nz /= nl;
					}
					// the side facing away is seen through (nothing is culled): light it as the side facing us
					float lit = glow ? 1 : Math.min(1, 0.4F + 0.6F * (Math.max(0, nx * L0[0] + ny * L0[1] + nz * L0[2])
						+ Math.max(0, nx * L1[0] + ny * L1[1] + nz * L1[2])));
					int vc = col[a] == -1 ? 0xFFFFFFFF : mixColor(col[a], col[b], col[c], w0, w1, w2);
					int r = (int) ((t >> 16 & 0xFF) * lit * (vc >> 16 & 0xFF) / 255), g = (int) ((t >> 8 & 0xFF) * lit * (vc >> 8 & 0xFF) / 255);
					int bl = (int) ((t & 0xFF) * lit * (vc & 0xFF) / 255);
					color[i] = 0xFF000000 | r << 16 | g << 8 | bl;
					depth[i] = z;
				}
			}
		}

		private static int mixColor(int a, int b, int c, float w0, float w1, float w2) {
			int r = (int) ((a >> 16 & 0xFF) * w0 + (b >> 16 & 0xFF) * w1 + (c >> 16 & 0xFF) * w2);
			int g = (int) ((a >> 8 & 0xFF) * w0 + (b >> 8 & 0xFF) * w1 + (c >> 8 & 0xFF) * w2);
			int bl = (int) ((a & 0xFF) * w0 + (b & 0xFF) * w1 + (c & 0xFF) * w2);
			return 0xFF000000 | Math.min(255, r) << 16 | Math.min(255, g) << 8 | Math.min(255, bl);
		}

		BufferedImage image() {
			BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
			img.setRGB(0, 0, w, h, color, 0, w);
			return img;
		}

		private static float[] norm(float x, float y, float z) {
			float l = (float) Math.sqrt(x * x + y * y + z * z);
			return new float[] {x / l, y / l, z / l};
		}
	}
}
