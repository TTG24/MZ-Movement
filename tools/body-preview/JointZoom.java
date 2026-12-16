import com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile;
import com.mzcod.tacticalmovement.client.cosmetics.physics.PartMesh;
import com.mzcod.tacticalmovement.client.cosmetics.physics.SectionMapper;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Close-ups of one knee and one elbow bent from straight to deep (0..160 degrees), seen from the side, from the outside of the
 * bend and three-quarter: the figure's mesh limb (PartMesh through SectionMapper on BodyRig's limb() sections, skin and its
 * overlay layer) and the plain body's box limb (BodyRig.box lofted through the same sections). Writes joint_*.png sheets.
 *
 * <p>Checks, exit code 1 on failure: (a) the lower bone's frame is the upper one's turned by the bend (its front within 1
 * degree of the true front at every bend: past 90 degrees limb() used to flip it 180 degrees about the bone, which twisted
 * the joint through itself, a crack across the outside of the bend); (b) the mesh joints show at most INSIDE_MAX inside
 * pixels (a part's back side seen through a crack) over all their views.
 *
 * <pre>
 * javac -d OUT .../physics/{PartMesh,SectionMapper,LimbBlend,BodyProfile,MaleSurface,FigureSurface}.java \
 *       tools/body-preview/{MeshRaster,BodyPreview,JointZoom}.java
 * java -cp OUT JointZoom outDir
 * </pre>
 */
public final class JointZoom {
	static final float[] BENDS = {0, 60, 90, 120, 140, 160};
	/** yaw, pitch of the views: the side (the bend in profile), the outside of the bend three-quarter, and from below. */
	static final float[][] VIEWS = {{90, 0}, {130, 20}, {50, -30}};

	/** Inside pixels the mesh knee and elbow may show over all their views (a few edge-on pixels in the inside crease). */
	static final int INSIDE_MAX = 30;

	public static void main(String[] args) throws Exception {
		String out = args.length > 0 ? args[0] : "joint-zoom-out";
		new File(out).mkdirs();
		boolean ok = true;
		// (a) the lower bone's frame against the true one (the upper frame turned about the hinge, +x here), 0..180 degrees
		double worstFront = 0;
		for (int bend = 0; bend <= 180; bend += 5) {
			for (int part = 0; part < 2; part++) {
				boolean isLeg = part == 0;
				BodyPreview.Section[] s = sections(isLeg, bend, new BodyPreview.V(0, 0, 0));
				double a = Math.toRadians(bend) * (isLeg ? -1 : 1);
				// front (0, 0, -1) turned about +x by a: the shin's back swing (leg) or the forearm's forward one (arm)
				double ty = Math.sin(a), tz = -Math.cos(a);
				BodyPreview.V f2 = s[4].f().normalize();
				double err = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, f2.y * ty + f2.z * tz))));
				worstFront = Math.max(worstFront, err);
			}
		}
		boolean aOk = worstFront < 1;
		ok &= aOk;
		System.out.printf("joint (a) lower bone's front off the true one by at most %.2f deg over 0..180 %s%n", worstFront, aOk ? "OK" : "FAIL");
		int meshInside = 0;
		boolean human = true;
		PartMesh leg = new PartMesh(4, 4, 12, 0.25F);
		leg.seal(true, false);
		leg.build(BodyProfile.leg(human, true), null);
		PartMesh arm = new PartMesh(3, 4, 12, 0.5F);
		arm.build(BodyProfile.arm(human, true), null);
		for (int part = 0; part < 2; part++) {
			boolean isLeg = part == 0;
			for (int kind = 0; kind < 3; kind++) { // 0 mesh skin, 1 mesh skin + overlay, 2 box (plain body) + overlay
				List<String> files = new ArrayList<>();
				int inside = 0;
				for (float[] v : VIEWS) {
					for (float bend : BENDS) {
						MeshRaster r = new MeshRaster(220, 260, 0x8FB8F0);
						BodyPreview.V joint = new BodyPreview.V(0, 0, 0);
						r.camera(0, 0, 0, 1.25F, v[0], v[1], 30);
						BodyPreview.EYE[0] = 1.25F * (float) (Math.sin(Math.toRadians(v[0])) * Math.cos(Math.toRadians(v[1])));
						BodyPreview.EYE[1] = 1.25F * (float) Math.sin(Math.toRadians(v[1]));
						BodyPreview.EYE[2] = 1.25F * (float) (Math.cos(Math.toRadians(v[0])) * Math.cos(Math.toRadians(v[1])));
						r.clear();
						BodyPreview.Section[] s = sections(isLeg, bend, joint);
						PartMesh m = isLeg ? leg : arm;
						float w = isLeg ? 4 : 3;
						if (kind < 2) {
							draw(r, s, m, 0, isLeg ? BodyPreview.LEG_RGB : BodyPreview.LIMB_RGB, BodyPreview.ID_SKIN);
							if (kind == 1) {
								draw(r, s, m, 0.25F, isLeg ? BodyPreview.PANTS_RGB : BodyPreview.SHIRT_RGB, BodyPreview.ID_PANTS);
							}
						} else {
							box(r, s, w, 4, 0, isLeg ? BodyPreview.LEG_RGB : BodyPreview.LIMB_RGB, BodyPreview.ID_SKIN);
							box(r, s, w, 4, 0.25F, isLeg ? BodyPreview.PANTS_RGB : BodyPreview.SHIRT_RGB, BodyPreview.ID_PANTS);
						}
						inside += r.count(BodyPreview.ID_INSIDE);
						String f = out + "/j_" + (isLeg ? "knee" : "elbow") + "_" + kind + "_" + (int) v[0] + "_" + (int) bend + ".png";
						r.writePng(f);
						files.add(f);
					}
				}
				String name = (isLeg ? "knee" : "elbow") + "_" + (kind == 0 ? "mesh" : kind == 1 ? "mesh_layer" : "box");
				MeshRaster.contactSheet(files, BENDS.length, 1F, out + "/joint_" + name + ".png");
				System.out.printf("joint sheet %-17s inside %5d px over %d views%n", name, inside, files.size());
				if (kind < 2) {
					meshInside += inside;
				}
			}
		}
		boolean bOk = meshInside <= INSIDE_MAX;
		ok &= bOk;
		System.out.printf("joint (b) mesh knee and elbow: %d inside pixels (at most %d) %s; sheets in %s%n", meshInside, INSIDE_MAX,
			bOk ? "OK" : "FAIL", new File(out).getAbsolutePath());
		if (!ok) {
			System.exit(1);
		}
	}

	/** A limb 12 px long, its joint at the origin, the top bone straight up; the lower one bent `bend` degrees: a leg's shin back
	 * (+z, the outside of the bend at its front), an arm's forearm forward (-z, the elbow at its back). */
	static BodyPreview.Section[] sections(boolean isLeg, float bend, BodyPreview.V joint) {
		double a = Math.toRadians(bend);
		BodyPreview.V top = new BodyPreview.V(0, 0.375F, 0);
		double sz = isLeg ? 1 : -1;
		BodyPreview.V end = new BodyPreview.V(0, (float) (-0.375 * Math.cos(a)), (float) (sz * 0.375 * Math.sin(a)));
		BodyPreview.V front = new BodyPreview.V(0, 0, -1);
		return BodyPreview.limb(top, joint, end, front);
	}

	static final SectionMapper MAPPER = new SectionMapper();

	static void draw(MeshRaster r, BodyPreview.Section[] s, PartMesh mesh, float offset, int rgb, int id) {
		BodyPreview.drawMapped(r, MAPPER, null, s, mesh, offset, true, true, rgb, id);
	}

	/** BodyRig.box: four sides lofted through the sections' corners (w x d, inflated by inf), no caps. */
	static void box(MeshRaster r, BodyPreview.Section[] s, float w, float d, float inf, int rgb, int id) {
		float hw = (w / 2 + inf) / 16, hd = (d / 2 + inf) / 16;
		float[][][] q = new float[s.length][4][];
		for (int i = 0; i < s.length; i++) {
			BodyPreview.Section x = s[i];
			BodyPreview.V c = x.c(), rr = x.r().normalize().scale(hw), ff = x.f().normalize().scale(hd);
			BodyPreview.V[] k = {c.add(rr).add(ff), c.subtract(rr).add(ff), c.subtract(rr).subtract(ff), c.add(rr).subtract(ff)};
			for (int j = 0; j < 4; j++) {
				q[i][j] = new float[] {(float) k[j].x, (float) k[j].y, (float) k[j].z};
			}
		}
		for (int i = 0; i + 1 < s.length; i++) {
			float[][] t = q[i], b = q[i + 1];
			int[][] faces = {{0, 1}, {2, 3}, {3, 0}, {1, 2}};
			for (int[] fc : faces) {
				quad(r, t[fc[0]], t[fc[1]], b[fc[1]], b[fc[0]], rgb, id);
			}
		}
	}

	static void quad(MeshRaster r, float[] a, float[] b, float[] c, float[] d, int rgb, int id) {
		float ax = c[0] - a[0], ay = c[1] - a[1], az = c[2] - a[2], bx = d[0] - b[0], by = d[1] - b[1], bz = d[2] - b[2];
		float[] n = {ay * bz - az * by, az * bx - ax * bz, ax * by - ay * bx};
		float l = (float) Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
		if (l < 1e-12F) {
			return;
		}
		n[0] /= l;
		n[1] /= l;
		n[2] /= l;
		// the box's quads wind outward one way or the other: light both sides, flag none as inside
		float[] m = {-n[0], -n[1], -n[2]};
		float cx = (a[0] + c[0]) / 2, cy = (a[1] + c[1]) / 2, cz = (a[2] + c[2]) / 2;
		float dx = BodyPreview.EYE[0] - cx, dy = BodyPreview.EYE[1] - cy, dz = BodyPreview.EYE[2] - cz;
		float[] nn = n[0] * dx + n[1] * dy + n[2] * dz >= 0 ? n : m;
		r.quad(a, b, c, d, nn, nn, nn, nn, rgb, id);
	}
}
