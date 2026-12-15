import com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile;
import com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSurface;
import com.mzcod.tacticalmovement.client.cosmetics.physics.TorsoMesh;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Offline preview and clipping test of the player body model, in seconds and without the game: builds the same TorsoMesh the
 * game draws (same profile, same female figure shape, same layer offsets as BodyRig) plus simple arms, legs and a head from
 * BodyProfile, and
 *   1. writes contact sheets (bare and dressed; front, three-quarter, side, back, from slightly above and below) to compare
 *      the shape with the reference, and
 *   2. counts, over 36 camera angles, how many pixels of an inner layer (skin, pants) show through the shirt: any is a clip.
 * Exit code 1 if anything clips.
 *
 * Compile (from the repo root) with the mesh's pure classes and MeshRaster:
 *   javac -d OUT src/client/java/com/mzcod/tacticalmovement/client/cosmetics/physics/{TorsoMesh,BodyProfile,FigureSurface}.java
 *         tools/body-preview/MeshRaster.java tools/body-preview/BodyPreview.java
 *   java -cp OUT BodyPreview [outDir] [human 0|1] [size 0..1]
 */
public class BodyPreview {
	/** The layer offsets the game uses (BodyRig.JACKET_OFFSET is skipped under clothes; PANTS_OFFSET, SHIRT_OFFSET). */
	static final float PANTS = 0.5F, SHIRT = 0.75F;
	static final int SKIN_RGB = 0xE8C09A, PANTS_RGB = 0x5A6B3A, SHIRT_RGB = 0xA8322E, LIMB_RGB = 0xD9B08C;
	static final int ID_SKIN = 1, ID_PANTS = 2, ID_SHIRT = 3, ID_LIMB = 4;

	public static void main(String[] args) throws Exception {
		String out = args.length > 0 ? args[0] : "body-preview-out";
		boolean human = args.length <= 1 || !args[1].equals("0");
		float size = args.length > 2 ? Float.parseFloat(args[2]) : 1;
		new File(out).mkdirs();
		TorsoMesh mesh = new TorsoMesh();
		long t0 = System.nanoTime();
		mesh.build(new TorsoMesh.Shape() {
			public float front(float s, float row) {
				return FigureSurface.bust(s, row, size, 0, 0, 1);
			}

			public float back(float s, float row) {
				return FigureSurface.seat(s, row, size, 0, 0, 1);
			}
		}, human);
		System.out.printf("mesh: %d points in %.2f ms%n", TorsoMesh.ROWS * TorsoMesh.RING, (System.nanoTime() - t0) / 1e6);

		// 1. contact sheets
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
		if (total > 0) {
			System.exit(1);
		}
	}

	/** World: x right, y up (= -row), z toward the back; pixels. */
	static void drawLayer(MeshRaster r, TorsoMesh mesh, float offset, int rgb, int id) {
		List<float[]> quad = new ArrayList<>();
		mesh.emit(offset, true, (x, row, z, nx, ny, nz, u, v) -> {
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

	static void drawBody(MeshRaster r, TorsoMesh mesh, boolean human, boolean dressed) {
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
