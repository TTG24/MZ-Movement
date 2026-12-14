import com.mzcod.tacticalmovement.client.cosmetics.physics.ClothColliders;
import com.mzcod.tacticalmovement.client.cosmetics.physics.ClothSim;

import java.util.HashSet;
import java.util.Set;

/**
 * Plain-assertion checks for ClothColliders, run against a minimal ClothSim stand-in (tools/cloth-tests/stub-colliders).
 * Each check throws with a message if the collider misbehaves; passing checks print "OK <name>".
 */
public class ClothCollidersCheck {
	static final float EPS = 1e-4f;
	static final float MARGIN = 0.02f;

	public static void main(String[] args) {
		axisAlignedBox();
		rotatedBox();
		capsule();
		sphere();
		solidWithSolidAbove();
		floorFriction();
		pinnedRowNeverMoves();
		clearEmptiesShapes();
		planePushesToMargin();
		planeAllowedSideUntouched();
		planePinnedRowNeverMoves();
		planeCleared();
		tiltedPlane();
		planeFriction();
		zeroNormalPlaneIgnored();
		System.out.println("All checks passed.");
	}

	/** Puts one test point at the middle of a 3x3 grid (index 4, row 1) and leaves the rest far away. */
	static ClothSim onePoint(float px, float py, float pz) {
		ClothSim cloth = new ClothSim(3, 3);
		for (int i = 0; i < cloth.x.length; i++) {
			cloth.x[i] = cloth.px[i] = 100;
			cloth.y[i] = cloth.py[i] = 100;
			cloth.z[i] = cloth.pz[i] = 100;
		}
		cloth.x[4] = cloth.px[4] = px;
		cloth.y[4] = cloth.py[4] = py;
		cloth.z[4] = cloth.pz[4] = pz;
		return cloth;
	}

	static void near(String what, float got, float want) {
		if (Math.abs(got - want) > EPS) {
			throw new AssertionError(what + ": expected " + want + " but got " + got);
		}
	}

	static void ok(String name) {
		System.out.println("OK " + name);
	}

	/** (1) A point inside an axis-aligned box ends outside it, on the nearest face. */
	static void axisAlignedBox() {
		ClothColliders col = new ClothColliders();
		col.addBox(0, 1, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1, 0.5f, 1.0f, 0.5f);
		ClothSim cloth = onePoint(0.3f, 1.0f, 0.0f);
		col.collide(cloth);
		// Penetrations: x 0.5-0.3=0.2, y 1.0-0=1.0, z 0.5-0=0.5 -> least is +X, so x becomes 0.5+margin.
		near("axisAlignedBox x", cloth.x[4], 0.5f + MARGIN);
		near("axisAlignedBox y", cloth.y[4], 1.0f);
		near("axisAlignedBox z", cloth.z[4], 0.0f);
		if (cloth.x[4] < 0.5f) {
			throw new AssertionError("axisAlignedBox: point still inside the box");
		}
		ok("axisAlignedBox");
	}

	/** (2) The same with a box rotated 45 degrees about Y. */
	static void rotatedBox() {
		float s = (float) Math.sqrt(0.5);
		ClothColliders col = new ClothColliders();
		col.addBox(0, 1, 0, s, 0, s, 0, 1, 0, -s, 0, s, 0.5f, 1.0f, 0.5f);
		ClothSim cloth = onePoint(0.3f * s, 1.0f, 0.3f * s); // 0.3 along the a axis
		col.collide(cloth);
		float la = (cloth.x[4]) * s + (cloth.z[4]) * s;
		float lb = cloth.y[4] - 1.0f;
		float lc = (-cloth.x[4]) * s + (cloth.z[4]) * s;
		near("rotatedBox la", la, 0.5f + MARGIN);
		near("rotatedBox lb", lb, 0.0f);
		near("rotatedBox lc", lc, 0.0f);
		ok("rotatedBox");
	}

	/** (3) A point inside a capsule ends at radius+margin from its axis segment. */
	static void capsule() {
		ClothColliders col = new ClothColliders();
		col.addCapsule(0, 0, 0, 0, 2, 0, 0.3f);
		ClothSim cloth = onePoint(0.2f, 1.0f, 0.0f);
		col.collide(cloth);
		near("capsule x", cloth.x[4], 0.3f + MARGIN);
		near("capsule y", cloth.y[4], 1.0f);
		near("capsule z", cloth.z[4], 0.0f);
		float dist = (float) Math.sqrt(cloth.x[4] * cloth.x[4] + cloth.z[4] * cloth.z[4]);
		near("capsule distance to axis", dist, 0.3f + MARGIN);
		ok("capsule");
	}

	/** Bonus: a sphere behaves like a zero-length capsule. */
	static void sphere() {
		ClothColliders col = new ClothColliders();
		col.addSphere(0, 0, 0, 0.3f);
		ClothSim cloth = onePoint(0.25f, 0.0f, 0.0f);
		col.collide(cloth);
		float dist = (float) Math.sqrt(cloth.x[4] * cloth.x[4] + cloth.y[4] * cloth.y[4] + cloth.z[4] * cloth.z[4]);
		near("sphere distance", dist, 0.3f + MARGIN);
		ok("sphere");
	}

	/** (4) A point inside a solid block whose upper neighbour is also solid goes sideways or down, never up into it. */
	static void solidWithSolidAbove() {
		Set<Long> solid = new HashSet<>();
		solid.add(key(0, 0, 0));
		solid.add(key(0, 1, 0));
		ClothColliders col = new ClothColliders();
		col.setBlocks((bx, by, bz) -> solid.contains(key(bx, by, bz)), 0, 0, 0);
		ClothSim cloth = onePoint(0.5f, 0.5f, 0.5f);
		col.collide(cloth);
		float x = cloth.x[4], y = cloth.y[4], z = cloth.z[4];
		boolean outsideOriginal = x < 0 || x > 1 || y < 0 || y > 1 || z < 0 || z > 1;
		if (!outsideOriginal) {
			throw new AssertionError("solidWithSolidAbove: point still inside the original block");
		}
		if (y > 0.5f + EPS) {
			throw new AssertionError("solidWithSolidAbove: pushed up towards the solid block above (y=" + y + ")");
		}
		int pbx = (int) Math.floor(x), pby = (int) Math.floor(y), pbz = (int) Math.floor(z);
		if (solid.contains(key(pbx, pby, pbz))) {
			throw new AssertionError("solidWithSolidAbove: ended inside another solid block");
		}
		ok("solidWithSolidAbove");
	}

	/**
	 * (5) A point pushed out of a floor block ends resting on the floor face (its y stays at floor level, `margin`
	 * clear) and loses its tangential speed to friction.
	 */
	static void floorFriction() {
		Set<Long> solid = new HashSet<>();
		solid.add(key(0, -1, 0)); // the floor: block spans y in [-1, 0)
		ClothColliders col = new ClothColliders();
		col.setBlocks((bx, by, bz) -> solid.contains(key(bx, by, bz)), 0, 0, 0);
		ClothSim cloth = onePoint(0.5f, -0.1f, 0.5f); // sunk 0.1 into the floor, sliding along +x
		cloth.px[4] = 0.4f; // tangential speed 0.1 along x, none along z
		col.collide(cloth);
		near("floorFriction y (resting on the floor face)", cloth.y[4], 0.0f + MARGIN);
		near("floorFriction x unchanged", cloth.x[4], 0.5f);
		near("floorFriction z unchanged", cloth.z[4], 0.5f);
		// Friction 0.3 keeps 70% of the tangential speed: 0.1 -> 0.07.
		near("floorFriction tangential speed kept", cloth.x[4] - cloth.px[4], 0.07f);
		near("floorFriction no z drift", cloth.z[4] - cloth.pz[4], 0.0f);
		ok("floorFriction");
	}

	/** (6) Pinned row 0 never moves, even when every pinned point sits inside a box and a solid block. */
	static void pinnedRowNeverMoves() {
		Set<Long> solid = new HashSet<>();
		solid.add(key(0, 0, 0));
		ClothColliders col = new ClothColliders();
		col.addBox(0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1, 2.0f, 2.0f, 2.0f);
		col.setBlocks((bx, by, bz) -> solid.contains(key(bx, by, bz)), 0, 0, 0);
		ClothSim cloth = new ClothSim(3, 3);
		for (int i = 0; i < cloth.x.length; i++) {
			cloth.x[i] = cloth.px[i] = 0.1f * i;
			cloth.y[i] = cloth.py[i] = 0.2f * i;
			cloth.z[i] = cloth.pz[i] = 0.3f * i;
		}
		float[] bx = cloth.x.clone(), by = cloth.y.clone(), bz = cloth.z.clone();
		col.collide(cloth);
		for (int i = 0; i < cloth.cols; i++) {
			if (cloth.x[i] != bx[i] || cloth.y[i] != by[i] || cloth.z[i] != bz[i]) {
				throw new AssertionError("pinnedRowNeverMoves: pinned point " + i + " moved");
			}
		}
		// And the unpinned points did move (the box and the block really were hit).
		boolean anyMoved = false;
		for (int i = cloth.cols; i < cloth.x.length; i++) {
			if (cloth.x[i] != bx[i] || cloth.y[i] != by[i] || cloth.z[i] != bz[i]) {
				anyMoved = true;
			}
		}
		if (!anyMoved) {
			throw new AssertionError("pinnedRowNeverMoves: nothing moved, the test proves nothing");
		}
		ok("pinnedRowNeverMoves");
	}

	/** (7) clear() empties the shapes: after it, points pass straight through where a box used to be. */
	static void clearEmptiesShapes() {
		ClothColliders col = new ClothColliders();
		col.addBox(0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1, 1.0f, 1.0f, 1.0f);
		ClothSim cloth = onePoint(0.3f, 0.0f, 0.0f);
		col.collide(cloth);
		if (cloth.x[4] == 0.3f) {
			throw new AssertionError("clearEmptiesShapes: box did not collide before clear()");
		}
		col.clear();
		ClothSim cloth2 = onePoint(0.3f, 0.0f, 0.0f);
		col.collide(cloth2);
		if (cloth2.x[4] != 0.3f || cloth2.y[4] != 0.0f || cloth2.z[4] != 0.0f) {
			throw new AssertionError("clearEmptiesShapes: point moved after clear(), shapes not emptied");
		}
		ok("clearEmptiesShapes");
	}

	/** (8) A point behind a chest plane is pushed along the normal to plane + margin; x and y are untouched. */
	static void planePushesToMargin() {
		ClothColliders col = new ClothColliders();
		col.addPlane(0, 0, 0, 0, 0, 1); // plane z = 0, allowed side is +z
		ClothSim cloth = onePoint(0.3f, 1.0f, -0.1f);
		col.collide(cloth);
		near("planePushesToMargin x", cloth.x[4], 0.3f);
		near("planePushesToMargin y", cloth.y[4], 1.0f);
		near("planePushesToMargin z", cloth.z[4], 0.0f + MARGIN);
		ok("planePushesToMargin");
	}

	/** (9) A point already on the allowed side, more than `margin` away, is not touched. */
	static void planeAllowedSideUntouched() {
		ClothColliders col = new ClothColliders();
		col.addPlane(0, 0, 0, 0, 0, 1);
		ClothSim cloth = onePoint(0.3f, 1.0f, 0.5f);
		col.collide(cloth);
		near("planeAllowedSide x", cloth.x[4], 0.3f);
		near("planeAllowedSide y", cloth.y[4], 1.0f);
		near("planeAllowedSide z", cloth.z[4], 0.5f);
		ok("planeAllowedSideUntouched");
	}

	/** (10) Pinned row 0 never moves even when every pinned point sits behind the plane. */
	static void planePinnedRowNeverMoves() {
		ClothColliders col = new ClothColliders();
		col.addPlane(0, 0, 0, 0, 0, 1);
		ClothSim cloth = new ClothSim(3, 3);
		for (int i = 0; i < cloth.x.length; i++) {
			cloth.x[i] = cloth.px[i] = 0.1f * i;
			cloth.y[i] = cloth.py[i] = 1.0f;
			cloth.z[i] = cloth.pz[i] = -0.5f; // the whole cloth is behind the plane
		}
		float[] bx = cloth.x.clone(), by = cloth.y.clone(), bz = cloth.z.clone();
		col.collide(cloth);
		for (int i = 0; i < cloth.cols; i++) {
			if (cloth.x[i] != bx[i] || cloth.y[i] != by[i] || cloth.z[i] != bz[i]) {
				throw new AssertionError("planePinnedRowNeverMoves: pinned point " + i + " moved");
			}
		}
		boolean anyMoved = false;
		for (int i = cloth.cols; i < cloth.x.length; i++) {
			if (cloth.x[i] != bx[i] || cloth.y[i] != by[i] || cloth.z[i] != bz[i]) {
				anyMoved = true;
			}
		}
		if (!anyMoved) {
			throw new AssertionError("planePinnedRowNeverMoves: nothing moved, the test proves nothing");
		}
		ok("planePinnedRowNeverMoves");
	}

	/** (11) clear() removes the plane: points pass straight through afterwards. */
	static void planeCleared() {
		ClothColliders col = new ClothColliders();
		col.addPlane(0, 0, 0, 0, 0, 1);
		ClothSim cloth = onePoint(0.3f, 1.0f, -0.1f);
		col.collide(cloth);
		if (cloth.z[4] == -0.1f) {
			throw new AssertionError("planeCleared: plane did not collide before clear()");
		}
		col.clear();
		ClothSim cloth2 = onePoint(0.3f, 1.0f, -0.1f);
		col.collide(cloth2);
		if (cloth2.x[4] != 0.3f || cloth2.y[4] != 1.0f || cloth2.z[4] != -0.1f) {
			throw new AssertionError("planeCleared: point moved after clear(), plane not removed");
		}
		ok("planeCleared");
	}

	/** (12) A plane whose normal is not axis-aligned: the push is along the unit normal, distance to the plane is margin. */
	static void tiltedPlane() {
		float s = (float) Math.sqrt(0.5);
		ClothColliders col = new ClothColliders();
		// Plane through the origin with normal (s, 0, s). A non-unit normal must still work: addPlane normalises.
		col.addPlane(0, 0, 0, s * 2, 0, s * 2);
		ClothSim cloth = onePoint(0.3f, 1.0f, -0.3f); // signed distance 0: exactly on the plane
		col.collide(cloth);
		float d = cloth.x[4] * s + cloth.z[4] * s; // distance along the unit normal
		near("tiltedPlane distance to plane", d, 0.0f + MARGIN);
		near("tiltedPlane y", cloth.y[4], 1.0f);
		// The push is purely along the normal: x and z move by equal amounts.
		near("tiltedPlane x", cloth.x[4], 0.3f + s * MARGIN);
		near("tiltedPlane z", cloth.z[4], -0.3f + s * MARGIN);
		ok("tiltedPlane");
	}

	/** (13) Friction applies to plane contacts: tangential speed along the surface is reduced by `friction`. */
	static void planeFriction() {
		ClothColliders col = new ClothColliders();
		col.addPlane(0, 0, 0, 0, 0, 1);
		ClothSim cloth = onePoint(0.5f, 1.0f, -0.1f); // behind the plane, sliding along +x
		cloth.px[4] = 0.4f; // tangential speed 0.1 along x, none along y
		col.collide(cloth);
		near("planeFriction z (resting on the plane + margin)", cloth.z[4], 0.0f + MARGIN);
		near("planeFriction x unchanged", cloth.x[4], 0.5f);
		near("planeFriction y unchanged", cloth.y[4], 1.0f);
		// Friction 0.3 keeps 70% of the tangential speed: 0.1 -> 0.07.
		near("planeFriction tangential speed kept", cloth.x[4] - cloth.px[4], 0.07f);
		near("planeFriction no y drift", cloth.y[4] - cloth.py[4], 0.0f);
		ok("planeFriction");
	}

	/** (14) A zero-length normal adds no plane: points pass through where it would have been. */
	static void zeroNormalPlaneIgnored() {
		ClothColliders col = new ClothColliders();
		col.addPlane(0, 0, 0, 0, 0, 0);
		ClothSim cloth = onePoint(0.3f, 1.0f, -0.5f);
		col.collide(cloth);
		if (cloth.z[4] != -0.5f) {
			throw new AssertionError("zeroNormalPlaneIgnored: degenerate plane collided (z=" + cloth.z[4] + ")");
		}
		ok("zeroNormalPlaneIgnored");
	}

	static long key(int x, int y, int z) {
		return ((long) x << 32) | ((long) y << 16) | (long) z;
	}
}