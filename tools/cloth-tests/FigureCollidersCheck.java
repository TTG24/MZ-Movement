import com.mzcod.tacticalmovement.client.cosmetics.physics.ClothColliders;
import com.mzcod.tacticalmovement.client.cosmetics.physics.ClothSim;
import com.mzcod.tacticalmovement.client.cosmetics.physics.FigureColliders;
import com.mzcod.tacticalmovement.client.cosmetics.physics.FigureShape;
import com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSurface;

import java.lang.reflect.Field;

/**
 * Plain-assertion checks for FigureColliders, run against the minimal ClothSim stand-in (stub-colliders).
 * The figure matrix is the identity-like scale-1/16 (world = local px / 16); points are given in torso-local
 * pixels and compared back in local pixels. Each check throws with a message if the shapes misbehave; passing
 * checks print "OK &lt;name&gt;".
 *
 * <p>Face x maps to local x mirrored (local x = -face x), on both faces: FigureShape's face x runs toward the
 * body's +R axis (the wearer's right), and the torso-local frame has -x as the wearer's right. The mirror test
 * below pins that down with an off-centre seat: with seatDx = +0.6 the peaks sit at face x = 2.5 and -1.3, i.e.
 * local x = -2.6 and +1.4, and a point 0.35 px inside the surface at a TRUE peak must still be cleared.
 */
public class FigureCollidersCheck {
	static final float S = 1.0f / 16.0f; // the check matrix: 1 px = 1/16 block
	static final float TOL = 0.15f;      // px, the task's coverage tolerance

	public static void main(String[] args) throws Exception {
		seatSurfaceAndJustInsideCovered();
		flatBackOnePixelOutsideUntouched();
		bustSurfaceAndJustInsideCovered();
		zeroSizesAddNothing();
		shapeBudget();
		mirroredPeakMapping();
		badMatrixAddsNothing();
		rotatedMatrixTransforms();
		System.out.println("All checks passed.");
	}

	/** Column-major 4x4, scale S on the diagonal, no translation: world = local * S. */
	static float[] scaleMatrix() {
		float[] m = new float[16];
		m[0] = m[5] = m[10] = m[15] = S;
		return m;
	}

	/**
	 * Adds the figure shapes for the given sizes/offsets and collides one row of torso-local-px points against
	 * them; returns the final WORLD coordinates. The points sit in row 1 of a two-row cloth: row 0 is pinned and
	 * ClothColliders.collide never touches it.
	 */
	static float[][] collide(float[] m, float bust, float hips, float bdx, float bdy, float blift, float sdx,
			float sdy, float slift, float[][] ptsLocal) {
		ClothColliders col = new ClothColliders();
		FigureColliders.add(col, m, bust, hips, bdx, bdy, blift, sdx, sdy, slift);
		ClothSim cloth = new ClothSim(ptsLocal.length, 2);
		for (int i = 0; i < cloth.cols; i++) {
			cloth.x[i] = cloth.px[i] = 100;
			cloth.y[i] = cloth.py[i] = 100;
			cloth.z[i] = cloth.pz[i] = 100;
		}
		for (int i = 0; i < ptsLocal.length; i++) {
			float[] p = ptsLocal[i];
			int j = cloth.cols + i;
			cloth.x[j] = cloth.px[j] = m[12] + m[0] * p[0] + m[4] * p[1] + m[8] * p[2];
			cloth.y[j] = cloth.py[j] = m[13] + m[1] * p[0] + m[5] * p[1] + m[9] * p[2];
			cloth.z[j] = cloth.pz[j] = m[14] + m[2] * p[0] + m[6] * p[1] + m[10] * p[2];
		}
		col.collide(cloth);
		float[][] out = new float[ptsLocal.length][3];
		for (int i = 0; i < ptsLocal.length; i++) {
			int j = cloth.cols + i;
			out[i][0] = cloth.x[j];
			out[i][1] = cloth.y[j];
			out[i][2] = cloth.z[j];
		}
		return out;
	}

	/** count is private with no getter; the task allows reflection for the check. */
	static int shapeCount(ClothColliders col) throws Exception {
		Field f = ClothColliders.class.getDeclaredField("count");
		f.setAccessible(true);
		return (int) f.get(col);
	}

	static void ok(String name) {
		System.out.println("OK " + name);
	}

	/**
	 * (1) hips=1: points on the seat surface (z = 2 + bump) and 0.1 px just inside it, over a 0.5 px grid of the
	 * whole back face, all end at or outside the surface (within 0.15 px).
	 */
	static void seatSurfaceAndJustInsideCovered() {
		float[] m = scaleMatrix();
		int nx = 17, ny = 25; // local x -4..4, rows 0..12, step 0.5
		float[][] pts = new float[nx * ny * 2][3];
		float[] surf = new float[nx * ny];
		int k = 0;
		for (int iy = 0; iy < ny; iy++) {
			for (int ix = 0; ix < nx; ix++) {
				float lx = -4 + ix * 0.5f;
				float ly = iy * 0.5f;
				float b = FigureShape.bump(FigureShape.Face.BACK, -lx, ly, 0, 1, 0, 0, 1, 0, 0, 1);
				float s = 2 + b;
				surf[k] = s;
				pts[2 * k][0] = lx;
				pts[2 * k][1] = ly;
				pts[2 * k][2] = s;
				pts[2 * k + 1][0] = lx;
				pts[2 * k + 1][1] = ly;
				pts[2 * k + 1][2] = s - 0.1f;
				k++;
			}
		}
		float[][] fin = collide(m, 0, 1, 0, 0, 1, 0, 0, 1, pts);
		for (int i = 0; i < surf.length; i++) {
			float zf = fin[2 * i][2] / S;
			float zi = fin[2 * i + 1][2] / S;
			if (zf < surf[i] - TOL || zi < surf[i] - TOL) {
				throw new AssertionError("seat coverage: sample " + i + " ended inside (z=" + zf + "/" + zi
						+ ", surface " + surf[i] + ")");
			}
		}
		ok("seatSurfaceAndJustInsideCovered");
	}

	/**
	 * (2) Points 1 px outside the surface over the flat parts of the back (x = +/-3.8 or rows 1..5, z = 3) are
	 * untouched: collide writes only on a hit, so an untouched point is bit-identical.
	 */
	static void flatBackOnePixelOutsideUntouched() {
		float[] m = scaleMatrix();
		float[][] pts = new float[35][3];
		int k = 0;
		for (float lx : new float[] { -3.8f, 3.8f }) {
			for (float ly = 1; ly <= 5; ly++) {
				pts[k][0] = lx;
				pts[k][1] = ly;
				pts[k][2] = 3.0f;
				k++;
			}
		}
		for (float lx = -3; lx <= 3; lx += 1.5f) {
			for (float ly = 1; ly <= 5; ly++) {
				pts[k][0] = lx;
				pts[k][1] = ly;
				pts[k][2] = 3.0f;
				k++;
			}
		}
		float[][] fin = collide(m, 0, 1, 0, 0, 1, 0, 0, 1, pts);
		for (int i = 0; i < pts.length; i++) {
			if (fin[i][0] != pts[i][0] * S || fin[i][1] != pts[i][1] * S || fin[i][2] != pts[i][2] * S) {
				throw new AssertionError("flat back point " + i + " moved: " + fin[i][0] + "," + fin[i][1] + ","
						+ fin[i][2]);
			}
		}
		ok("flatBackOnePixelOutsideUntouched");
	}

	/** (3) bust=1: the same coverage on the FRONT face (surface z = -2 - bump, just-inside towards the body);
	 *  outside is more negative, so the final z must stay at or below surface + 0.15. */
	static void bustSurfaceAndJustInsideCovered() {
		float[] m = scaleMatrix();
		int nx = 17, ny = 25;
		float[][] pts = new float[nx * ny * 2][3];
		float[] surf = new float[nx * ny];
		int k = 0;
		for (int iy = 0; iy < ny; iy++) {
			for (int ix = 0; ix < nx; ix++) {
				float lx = -4 + ix * 0.5f;
				float ly = iy * 0.5f;
				float b = FigureShape.bump(FigureShape.Face.FRONT, -lx, ly, 1, 0, 0, 0, 1, 0, 0, 1);
				float s = -2 - b;
				surf[k] = s;
				pts[2 * k][0] = lx;
				pts[2 * k][1] = ly;
				pts[2 * k][2] = s;
				pts[2 * k + 1][0] = lx;
				pts[2 * k + 1][1] = ly;
				pts[2 * k + 1][2] = s + 0.1f;
				k++;
			}
		}
		float[][] fin = collide(m, 1, 0, 0, 0, 1, 0, 0, 1, pts);
		for (int i = 0; i < surf.length; i++) {
			float zf = fin[2 * i][2] / S;
			if (zf > surf[i] + TOL) {
				throw new AssertionError("bust coverage: sample " + i + " ended inside (z=" + zf + ", surface "
						+ surf[i] + ")");
			}
		}
		ok("bustSurfaceAndJustInsideCovered");
	}

	/** (4) Zero sizes add nothing: no shapes, and probes where the lobes would be pass straight through.
	 *  NaN sizes also add nothing. */
	static void zeroSizesAddNothing() throws Exception {
		float[] m = scaleMatrix();
		ClothColliders col = new ClothColliders();
		FigureColliders.add(col, m, 0, 0, 0, 0, 1, 0, 0, 1);
		if (shapeCount(col) != 0) {
			throw new AssertionError("zero sizes added " + shapeCount(col) + " shapes");
		}
		float[][] pts = { { 2, 10.3f, 3.0f }, { -2, 10.3f, 3.0f }, { 2, 5, -3.0f } };
		float[][] fin = collide(m, 0, 0, 0, 0, 0, 0, 0, 0, pts);
		for (int i = 0; i < pts.length; i++) {
			if (fin[i][0] != pts[i][0] * S || fin[i][1] != pts[i][1] * S || fin[i][2] != pts[i][2] * S) {
				throw new AssertionError("zero-size probe moved: " + i);
			}
		}
		ClothColliders col2 = new ClothColliders();
		FigureColliders.add(col2, m, Float.NaN, Float.NaN, 0, 0, 1, 0, 0, 1);
		if (shapeCount(col2) != 0) {
			throw new AssertionError("NaN sizes added shapes");
		}
		ok("zeroSizesAddNothing");
	}

	/** (5) Shape budget: four spheres with both sizes, two with either one alone, never more than four. */
	static void shapeBudget() throws Exception {
		ClothColliders col = new ClothColliders();
		FigureColliders.add(col, scaleMatrix(), 1, 1, 0, 0, 1, 0, 0, 1);
		int n = shapeCount(col);
		if (n > 4) {
			throw new AssertionError("added more than four shapes: " + n);
		}
		if (n != 4) {
			throw new AssertionError("expected four spheres with bust=hips=1, got " + n);
		}
		ClothColliders col2 = new ClothColliders();
		FigureColliders.add(col2, scaleMatrix(), 1, 0, 0, 0, 1, 0, 0, 1);
		if (shapeCount(col2) != 2) {
			throw new AssertionError("expected two spheres with bust=1 only, got " + shapeCount(col2));
		}
		ClothColliders col3 = new ClothColliders();
		FigureColliders.add(col3, scaleMatrix(), 0, 1, 0, 0, 1, 0, 0, 1);
		if (shapeCount(col3) != 2) {
			throw new AssertionError("expected two spheres with hips=1 only, got " + shapeCount(col3));
		}
		ok("shapeBudget");
	}

	/**
	 * (6) The face-x to local-x mirror, pinned with an off-centre seat: seatDx = +0.6 puts the lobe peaks at face
	 * x = 2.5 and -1.3, so local x = -2.5 and +1.3. A point 0.35 px inside the surface at a TRUE peak must be
	 * cleared; with the mirror backwards the spheres sit at +2.6/-1.4 and these points stay 0.35 px inside, past
	 * the 0.15 px tolerance.
	 */
	static void mirroredPeakMapping() {
		float[] m = scaleMatrix();
		float bR = FigureShape.bump(FigureShape.Face.BACK, 2.5f, 9.8f, 0, 1, 0, 0, 1, 0.6f, 0, 1);
		float bL = FigureShape.bump(FigureShape.Face.BACK, -1.3f, 9.8f, 0, 1, 0, 0, 1, 0.6f, 0, 1);
		float[][] pts = {
				{ -2.5f, 9.8f, 2 + bR - 0.35f }, // just inside the surface at the right-lobe peak (local -2.5)
				{ 1.3f, 9.8f, 2 + bL - 0.35f },  // just inside the surface at the left-lobe peak (local +1.3)
				{ -2.5f, 9.8f, 2 + bR },         // on the surface at the right-lobe peak
				{ 1.3f, 9.8f, 2 + bL },          // on the surface at the left-lobe peak
		};
		float[][] fin = collide(m, 0, 1, 0, 0, 1, 0.6f, 0, 1, pts);
		if (fin[0][2] / S < 2 + bR - TOL || fin[1][2] / S < 2 + bL - TOL) {
			throw new AssertionError("mirroredPeakMapping: shifted peak not cleared (z=" + (fin[0][2] / S) + "/"
					+ (fin[1][2] / S) + ", surfaces " + (2 + bR) + "/" + (2 + bL) + ")");
		}
		if (fin[2][2] / S < 2 + bR - TOL || fin[3][2] / S < 2 + bL - TOL) {
			throw new AssertionError("mirroredPeakMapping: surface point at shifted peak not covered");
		}
		ok("mirroredPeakMapping");
	}

	/** (7) A non-finite matrix entry or an all-zero matrix adds nothing rather than poisoning the collider. */
	static void badMatrixAddsNothing() throws Exception {
		ClothColliders col = new ClothColliders();
		float[] nan = scaleMatrix();
		nan[5] = Float.NaN;
		FigureColliders.add(col, nan, 1, 1, 0, 0, 1, 0, 0, 1);
		if (shapeCount(col) != 0) {
			throw new AssertionError("NaN matrix added shapes");
		}
		ClothColliders col2 = new ClothColliders();
		FigureColliders.add(col2, new float[16], 1, 1, 0, 0, 1, 0, 0, 1);
		if (shapeCount(col2) != 0) {
			throw new AssertionError("zero matrix added shapes");
		}
		ok("badMatrixAddsNothing");
	}

	/**
	 * (8) The column-major convention, with a 90-degree rotation about Y at scale S (JOML rotationY(PI/2): local
	 * +x maps to world -z, local +z to world +x, so world = (S*lz, S*ly, -S*lx)). The seat peak at local (2, 10.3)
	 * has its surface at local z = 4.0; a point 0.35 px inside it must end at local z >= 3.85, i.e. world x >=
	 * 3.85/16. A row-major misreading of the matrix would leave the point untouched at world x = 3.65/16.
	 */
	static void rotatedMatrixTransforms() {
		float[] m = new float[16];
		m[2] = -S;  // col0 = S * (0, 0, -1): local +x goes to world -z
		m[5] = S;   // col1 = S * (0, 1, 0)
		m[8] = S;   // col2 = S * (1, 0, 0): local +z goes to world +x
		m[15] = 1;
		float b = FigureShape.bump(FigureShape.Face.BACK, -1.85f, 9.9f, 0, 1, 0, 0, 1, 0, 0, 1);
		if (Math.abs(b - FigureSurface.seat(1.85f, 9.9f, 1, 0, 0, 1)) > 0.05f) {
			throw new AssertionError("rotatedMatrixTransforms: expected the seat at its peak, got " + b);
		}
		float[][] pts = { { 1.85f, 9.9f, 2 + b }, { 1.85f, 9.9f, 2 + b - 0.35f } };
		float[][] fin = collide(m, 0, 1, 0, 0, 1, 0, 0, 1, pts);
		// world x = S * local z: both points must end at the surface (2 + b) less the 0.15 tolerance.
		if (fin[0][0] < (2 + b - TOL) * S || fin[1][0] < (2 + b - 0.35f) * S + (0.35f - TOL) * S) {
			throw new AssertionError("rotatedMatrixTransforms: not transformed or not cleared (x=" + fin[0][0]
					+ "/" + fin[1][0] + ", want >= " + ((2 + b - TOL) * S) + ")");
		}
		// And the rotation really happened: world z = -S * local x = -1.8S for both, unchanged by the radial push
		// being mostly along world +x.
		if (Math.abs(fin[1][2] - (-1.85f * S)) > 0.1f * S) {
			throw new AssertionError("rotatedMatrixTransforms: wrong axis mapping (z=" + fin[1][2] + ")");
		}
		ok("rotatedMatrixTransforms");
	}
}