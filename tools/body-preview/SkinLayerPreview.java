import com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile;
import com.mzcod.tacticalmovement.client.cosmetics.physics.PartMesh;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;

/**
 * Offline look at a skin on the mesh body with its outer layer in 3D (PartMesh.emitVoxelWalls), as the game draws it: every
 * quad takes its texel's colour (unpainted texels cut out, as the cutout render type does) and faces turned away from the
 * camera are culled by their winding, as the game culls them -- so a wall wound the wrong way shows as missing. The parts
 * stand apart-free in the standing pose (no joins, no figure), at the game's offsets (BodyRig.VOXEL_*).
 *
 *   java -cp OUT SkinLayerPreview skin.png outDir [slim 0|1] [human 0|1] [flat]
 *
 * Writes view_<yaw>_<pitch>.png and sheet.png (front, sides, back, from below and above; the head's underside shows its
 * own bottom face, never the face). "flat" draws the old flat shell (no walls) to compare.
 */
public final class SkinLayerPreview {
	static final float VOXEL_BODY = 0.3F, VOXEL_HAT = 0.45F, VOXEL_IN = -0.05F;
	static int[] skin;
	static final List<float[]> QUADS = new ArrayList<>(); // 4 x (x y z nx ny nz) + rgb
	static final List<Integer> RGB = new ArrayList<>();
	static int walls;

	/** Collects quads in world pixels: part-local (x right, row down, z back) at (ox, top, oz). */
	static final class Collect implements PartMesh.Sink, PartMesh.Placer {
		float ox, top, oz;
		boolean mirror;
		final float[] q = new float[24];
		final float[] uv = new float[8];
		int n;

		@Override
		public void place(float x, float row, float z, float nx, float ny, float nz, float[] out) {
			float sx = mirror ? -x : x, snx = mirror ? -nx : nx;
			// world: x to the wearer's right is -X seen from the front (camera at -Z looks at the front)... keep it simple:
			// X = x, Y = top - row, Z = z (the front faces -Z)
			out[0] = ox + sx;
			out[1] = top - row;
			out[2] = oz + z;
			out[3] = snx;
			out[4] = -ny;
			out[5] = nz;
		}

		@Override
		public void vertex(float x, float y, float z, float nx, float ny, float nz, float u, float v) {
			int o = n * 6;
			q[o] = x;
			q[o + 1] = y;
			q[o + 2] = z;
			q[o + 3] = nx;
			q[o + 4] = ny;
			q[o + 5] = nz;
			uv[n * 2] = u;
			uv[n * 2 + 1] = v;
			if (++n == 4) {
				n = 0;
				float u0 = (uv[0] + uv[2] + uv[4] + uv[6]) * 0.25F, v0 = (uv[1] + uv[3] + uv[5] + uv[7]) * 0.25F;
				int tu = (int) Math.floor(u0), tv = (int) Math.floor(v0);
				if (tu < 0 || tu > 63 || tv < 0 || tv > 63) {
					return;
				}
				int c = skin[tv * 64 + tu];
				if (c >>> 24 == 0) {
					return;
				}
				float[] f = q.clone();
				if (mirror) {
					// mirroring flips the winding (the game's MIRRORED_SINK reverses the corners)
					float[] r = new float[24];
					for (int i = 0; i < 4; i++) {
						System.arraycopy(f, (3 - i) * 6, r, i * 6, 6);
					}
					f = r;
				}
				QUADS.add(f);
				RGB.add(c & 0xFFFFFF);
			}
		}
	}

	static final PartMesh.Opacity OP = (u, v) -> u >= 0 && u < 64 && v >= 0 && v < 64 && skin[v * 64 + u] >>> 24 != 0;

	static void part(PartMesh m, float ox, float top, float oz, float[] skinUv, float[] layerUv, float tw, float voxel, boolean flat,
		boolean mirror) {
		Collect c = new Collect();
		c.ox = ox;
		c.top = top;
		c.oz = oz;
		c.mirror = mirror;
		m.emitPlaced(0, true, true, skinUv[0], skinUv[1], tw, c, c);
		float off = flat ? 0.06F : voxel;
		m.emitPlaced(off, true, true, layerUv[0], layerUv[1], tw, c, c);
		if (!flat) {
			int before = QUADS.size();
			m.emitVoxelWalls(VOXEL_IN, off, layerUv[0], layerUv[1], tw, OP, c, c);
			walls += QUADS.size() - before;
		}
	}

	public static void main(String[] a) throws Exception {
		BufferedImage im = ImageIO.read(new File(a[0]));
		skin = new int[64 * 64];
		im.getRGB(0, 0, 64, 64, skin, 0, 64);
		// as the game loads a skin (SkinTextureDownloader.setNoAlpha): the base layer is opaque
		for (int[] r : new int[][] {{0, 0, 32, 16}, {0, 16, 64, 32}, {16, 48, 48, 64}}) {
			for (int y = r[1]; y < r[3]; y++) {
				for (int x = r[0]; x < r[2]; x++) {
					skin[y * 64 + x] |= 0xFF000000;
				}
			}
		}
		String out = a[1];
		new File(out).mkdirs();
		boolean slim = a.length > 2 && a[2].equals("1");
		boolean human = a.length > 3 && a[3].equals("1");
		boolean flat = a.length > 4 && a[4].equals("flat");
		float aw = slim ? 3 : 4;
		PartMesh head = new PartMesh(8, 8, 8, 0.5F);
		head.build(BodyProfile.head(human), null);
		PartMesh torso = new PartMesh(8, 4, 12, 0.25F, 0.5F);
		torso.bottomOnFront = true;
		torso.build(BodyProfile.torso(human), null);
		PartMesh armR = new PartMesh(aw, 4, 12, 0.5F), armL = new PartMesh(aw, 4, 12, 0.5F);
		armR.build(BodyProfile.arm(human, true), null);
		armL.build(BodyProfile.arm(human, false), null);
		PartMesh legR = new PartMesh(4, 4, 12, 0.25F, 0.5F), legL = new PartMesh(4, 4, 12, 0.25F, 0.5F);
		legR.build(BodyProfile.leg(human, true), null);
		legL.build(BodyProfile.leg(human, false), null);
		part(head, 0, 32, 0, new float[] {0, 0}, new float[] {32, 0}, 8, VOXEL_HAT, flat, false);
		part(torso, 0, 24, 0, new float[] {16, 16}, new float[] {16, 32}, 8, VOXEL_BODY, flat, false);
		part(armR, 4 + aw / 2, 24, 0, new float[] {40, 16}, new float[] {40, 32}, aw, VOXEL_BODY, flat, false);
		part(armL, -4 - aw / 2, 24, 0, new float[] {32, 48}, new float[] {48, 48}, aw, VOXEL_BODY, flat, false);
		part(legR, 2, 12, 0, new float[] {0, 16}, new float[] {0, 32}, 4, VOXEL_BODY, flat, false);
		part(legL, -2, 12, 0, new float[] {16, 48}, new float[] {0, 48}, 4, VOXEL_BODY, flat, false);
		System.out.println("quads " + QUADS.size() + ", wall quads " + walls);

		// which winding faces the camera: calibrated on the torso's front (its quads face -Z)
		int[][] views = {{180, 0}, {150, 25}, {210, -35}, {90, 0}, {270, 0}, {0, 0}, {30, 30}, {180, -70}, {180, 60}};
		List<String> shots = new ArrayList<>();
		MeshRaster mr = new MeshRaster(420, 640, 0x2B2F36);
		float sign = calibrate();
		for (int[] v : views) {
			mr.clear();
			float ty = 17, dist = 62;
			mr.camera(0, ty, 0, dist, v[0], v[1], 40);
			double yaw = Math.toRadians(v[0]), pitch = Math.toRadians(v[1]);
			float ex = (float) (Math.sin(yaw) * Math.cos(pitch) * dist), ey = ty + (float) (Math.sin(pitch) * dist),
				ez = (float) (Math.cos(yaw) * Math.cos(pitch) * dist);
			int culled = 0;
			for (int i = 0; i < QUADS.size(); i++) {
				float[] q = QUADS.get(i);
				float ax = q[6] - q[0], ay = q[7] - q[1], az = q[8] - q[2];
				float bx = q[18] - q[0], by = q[19] - q[1], bz = q[20] - q[2];
				float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
				float cx = (q[0] + q[12]) * 0.5F, cy = (q[1] + q[13]) * 0.5F, cz = (q[2] + q[14]) * 0.5F;
				if (sign * (nx * (ex - cx) + ny * (ey - cy) + nz * (ez - cz)) < 0) {
					culled++;
					continue;
				}
				float[] p0 = {q[0], q[1], q[2]}, p1 = {q[6], q[7], q[8]}, p2 = {q[12], q[13], q[14]}, p3 = {q[18], q[19], q[20]};
				float[] n0 = {q[3], q[4], q[5]}, n1 = {q[9], q[10], q[11]}, n2 = {q[15], q[16], q[17]}, n3 = {q[21], q[22], q[23]};
				mr.quad(p0, p1, p2, p3, n0, n1, n2, n3, RGB.get(i), i);
			}
			String f = out + "/view_" + v[0] + "_" + v[1] + ".png";
			mr.writePng(f);
			shots.add(f);
		}
		MeshRaster.contactSheet(shots, 5, 1F, out + "/sheet.png");
		// a close look at the head, from the front and from below
		List<String> heads = new ArrayList<>();
		int[][] hv = {{180, 0}, {150, 20}, {180, -60}, {120, -30}, {0, 30}};
		for (int[] v : hv) {
			mr.clear();
			float ty = 28, dist = 22;
			mr.camera(0, ty, 0, dist, v[0], v[1], 40);
			double yaw = Math.toRadians(v[0]), pitch = Math.toRadians(v[1]);
			float ex = (float) (Math.sin(yaw) * Math.cos(pitch) * dist), ey = ty + (float) (Math.sin(pitch) * dist),
				ez = (float) (Math.cos(yaw) * Math.cos(pitch) * dist);
			for (int i = 0; i < QUADS.size(); i++) {
				float[] q = QUADS.get(i);
				if (q[1] < 23.5F) {
					continue;
				}
				float ax = q[6] - q[0], ay = q[7] - q[1], az = q[8] - q[2];
				float bx = q[18] - q[0], by = q[19] - q[1], bz = q[20] - q[2];
				float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
				float cx = (q[0] + q[12]) * 0.5F, cy = (q[1] + q[13]) * 0.5F, cz = (q[2] + q[14]) * 0.5F;
				if (sign * (nx * (ex - cx) + ny * (ey - cy) + nz * (ez - cz)) < 0) {
					continue;
				}
				mr.quad(new float[] {q[0], q[1], q[2]}, new float[] {q[6], q[7], q[8]}, new float[] {q[12], q[13], q[14]},
					new float[] {q[18], q[19], q[20]}, new float[] {q[3], q[4], q[5]}, new float[] {q[9], q[10], q[11]},
					new float[] {q[15], q[16], q[17]}, new float[] {q[21], q[22], q[23]}, RGB.get(i), i);
			}
			String f = out + "/head_" + v[0] + "_" + v[1] + ".png";
			mr.writePng(f);
			heads.add(f);
		}
		MeshRaster.contactSheet(heads, 5, 1F, out + "/head_sheet.png");
	}

	/** The winding sign that makes the torso skin's front quads (normal -Z, the first front quads emitted) face a camera
	 * in front: +1 or -1. */
	static float calibrate() {
		int plus = 0, minus = 0;
		for (float[] q : QUADS) {
			if (q[5] < -0.99F && q[23] < -0.99F) {
				float ax = q[6] - q[0], ay = q[7] - q[1], az = q[8] - q[2];
				float bx = q[18] - q[0], by = q[19] - q[1], bz = q[20] - q[2];
				float nz = ax * by - ay * bx;
				if (nz < 0) {
					plus++;
				} else {
					minus++;
				}
			}
		}
		System.out.println("calibration: front quads agreeing " + plus + " / against " + minus);
		return plus >= minus ? 1F : -1F;
	}
}
