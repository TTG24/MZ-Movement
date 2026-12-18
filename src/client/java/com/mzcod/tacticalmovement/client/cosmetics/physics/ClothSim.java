package com.mzcod.tacticalmovement.client.cosmetics.physics;

/**
 * A cloth sheet solved with verlet integration and distance-link projection, for the cloak the wearer sports. The
 * sheet is a grid of cols x rows points; row 0 hangs from the shoulders (pinned), the rest hangs free, falls, catches
 * the wind and is pushed out of the body and the world by the caller's collider. Pure Java on purpose: no Minecraft
 * types, so the self-check in tools/cloth-tests can run it standalone.
 *
 * <p>Units are blocks, time is seconds, positions are world-space around an origin the caller picks (keep the numbers
 * small). Point i is row * cols + col; row 0 is the top, col 0 is the wearer's left side seen from behind. Call
 * reset() once before the first step(), then pin() every column and step() each frame.
 */
public final class ClothSim {
	/**
	 * Cloth-friendly gravity: a bit stronger than the world's 9.8 so the sheet hangs and settles crisply at cloak
	 * scale, multiplied by forces.gravityScale().
	 */
	private static final float GRAVITY = -16f;

	/** Structural and shear links are near-rigid and only ever pull (see solveLinks), so the sheet resists being
	 * stretched but folds freely, like fabric and not like a board; bend links are soft and push as well as pull,
	 * keeping the drape from creasing into sharp folds. */
	private static final float STRETCH_STIFFNESS = 0.95f;
	private static final float BEND_STIFFNESS = 0.2f;

	/** Link projections per substep; enough that a yanked sheet does not visibly rubber-band. */
	private static final int ITERATIONS = 5;

	/** A long frame is clamped and split into substeps, so a stutter cannot fling the cloth across the map. */
	private static final float MAX_DT = 0.05f;
	private static final float MAX_SUBSTEP = 1f / 120f;

	/** A point dragged further than this from its column's anchor means something went wrong (teleport, broken
	 * forces); the sheet re-hangs from the anchors instead of showing garbage. Assumes a cloak shorter than this. */
	private static final float MAX_ANCHOR_DISTANCE = 4f;

	/** Share of the wind that presses on a point no matter which way its surface faces, so edge-on points still
	 * drift instead of the wind feeling like it switches off. */
	private static final float WIND_BASE = 0.4f;
	/** The cloth feels the wind this much stronger than it is: at its real strength a storm barely stirred a cloak on
	 * screen, and weather should read at a glance. */
	private static final float WIND_GAIN = 2.5f;

	/** Cap on how far a point may travel in one substep: last-resort insurance against a blow-up, far above any
	 * real motion. */
	private static final float MAX_SPEED = 60f;

	public final int cols;
	public final int rows;
	/** Current positions, flat: index i = row * cols + col. */
	public final float[] x, y, z;
	/** Positions one substep ago; the difference is the velocity (verlet). */
	public final float[] px, py, pz;

	private final float spacingX, spacingY;
	private final int[] linkA, linkB;
	private final float[] linkRest, linkStiff;
	/** True for the structural and shear links, which correct only when stretched; false for the bend links, which
	 * also push apart when compressed. */
	private final boolean[] linkStretchOnly;
	private final int linkCount;
	/** Where each top-row point is held this step, and where it was last placed (by reset or pin); the anchors are
	 * what a runaway point is measured against. */
	private final float[] pinX, pinY, pinZ;
	private final float[] anchorX, anchorY, anchorZ;
	/** Scratch for the per-point normals the wind needs, kept outside step() so step() allocates nothing. */
	private final float[] scratchN;
	/** False until reset() has laid the sheet out; step() does nothing before then rather than flying from zero. */
	private boolean placed;
	/**
	 * Simulated time owed to the sheet (s), always under one substep after a step(): frames are spent as whole,
	 * fixed 1/120 s substeps, because the solver's sag and stiffness depend on the substep size, and a size that
	 * followed the frame time made a hanging cloak thrust-stroke at every wobble of a 120 fps cap (one 8.3 ms substep, then
	 * two 4.2 ms ones). The sheet therefore runs up to one substep behind the frame: the pins are placed at each
	 * substep's own moment, and the drawn positions (drawX) are carried forward over what is still owed.
	 */
	private float acc;
	/** The pins as of the previous step(), so a substep can place them at its own moment of the frame. */
	private final float[] lastPinX, lastPinY, lastPinZ;
	/** Where the top row is held during the current substep. */
	private final float[] holdX, holdY, holdZ;
	/** Where to DRAW each point this frame: the simulated position carried forward by its velocity over the time the
	 * sheet still owes, with the top row exactly on this frame's pins. Written by reset() and step(). */
	public final float[] drawX, drawY, drawZ;

	public ClothSim(int cols, int rows, float width, float height) {
		if (cols < 2 || rows < 2) throw new IllegalArgumentException("a cloth sheet needs at least 2 x 2 points");
		if (!(width > 0f) || !(height > 0f)) throw new IllegalArgumentException("width and height must be positive");
		this.cols = cols;
		this.rows = rows;
		int n = cols * rows;
		x = new float[n];
		y = new float[n];
		z = new float[n];
		px = new float[n];
		py = new float[n];
		pz = new float[n];
		scratchN = new float[n * 3];
		pinX = new float[cols];
		pinY = new float[cols];
		pinZ = new float[cols];
		anchorX = new float[cols];
		anchorY = new float[cols];
		anchorZ = new float[cols];
		lastPinX = new float[cols];
		lastPinY = new float[cols];
		lastPinZ = new float[cols];
		holdX = new float[cols];
		holdY = new float[cols];
		holdZ = new float[cols];
		drawX = new float[n];
		drawY = new float[n];
		drawZ = new float[n];
		spacingX = width / (cols - 1);
		spacingY = height / (rows - 1);
		int count = cols * (rows - 1) + rows * (cols - 1) // structural
				+ 2 * (cols - 1) * (rows - 1) // shear
				+ cols * Math.max(0, rows - 2) + rows * Math.max(0, cols - 2); // bend
		linkA = new int[count];
		linkB = new int[count];
		linkRest = new float[count];
		linkStiff = new float[count];
		linkStretchOnly = new boolean[count];
		linkCount = buildLinks();
	}
	/** Fills the link arrays: right/down neighbours, both diagonals, and links two apart (right and down) that keep
	 * the sheet from creasing into itself. Rest lengths come from the flat sheet. Returns the link count. */
	private int buildLinks() {
		float hs = spacingX, vs = spacingY;
		float diag = (float) Math.hypot(hs, vs);
		int k = 0;
		for (int r = 0; r < rows; r++) {
			for (int c = 0; c < cols; c++) {
				int i = r * cols + c;
				if (c + 1 < cols) k = addLink(k, i, i + 1, hs, STRETCH_STIFFNESS, true);
				if (r + 1 < rows) k = addLink(k, i, i + cols, vs, STRETCH_STIFFNESS, true);
				if (c + 1 < cols && r + 1 < rows) k = addLink(k, i, i + cols + 1, diag, STRETCH_STIFFNESS, true);
				if (c > 0 && r + 1 < rows) k = addLink(k, i, i + cols - 1, diag, STRETCH_STIFFNESS, true);
				if (c + 2 < cols) k = addLink(k, i, i + 2, 2 * hs, BEND_STIFFNESS, false);
				if (r + 2 < rows) k = addLink(k, i, i + 2 * cols, 2 * vs, BEND_STIFFNESS, false);
			}
		}
		return k;
	}

	/**
	 * How much the sheet resists bending, 0..1 (default 0.2, a cloak's drape): garments set it from their item (a stiff
	 * jacket hem flaps less than a limp one). Only the bend links change; stretching stays as stiff as ever.
	 */
	public void bendStiffness(float stiffness) {
		float s = Float.isFinite(stiffness) ? Math.max(0f, Math.min(1f, stiffness)) : BEND_STIFFNESS;
		for (int k = 0; k < linkStiff.length; k++)
			if (!linkStretchOnly[k]) linkStiff[k] = s;
	}

	private int addLink(int k, int a, int b, float rest, float stiff, boolean stretchOnly) {
		linkA[k] = a;
		linkB[k] = b;
		linkRest[k] = rest;
		linkStiff[k] = stiff;
		linkStretchOnly[k] = stretchOnly;
		return k + 1;
	}

	/**
	 * Lays the whole sheet flat, hanging from the top-row anchors along the given direction, at rest. The caller
	 * calls this when the wearer appears or teleports, so the cloak does not stretch across the map from its last
	 * life. The direction is normalised; a zero or non-finite one falls back to straight down.
	 */
	public void reset(float[] ax, float[] ay, float[] az, float downX, float downY, float downZ) {
		if (ax == null || ay == null || az == null || ax.length < cols || ay.length < cols || az.length < cols)
			throw new IllegalArgumentException("anchor arrays must hold at least cols entries");
		float len = (float) Math.sqrt(downX * downX + downY * downY + downZ * downZ);
		if (!Float.isFinite(len) || len < 1e-6f) {
			downX = 0f;
			downY = -1f;
			downZ = 0f;
		} else {
			float inv = 1f / len;
			downX *= inv;
			downY *= inv;
			downZ *= inv;
		}
		for (int c = 0; c < cols; c++) {
			anchorX[c] = ax[c];
			anchorY[c] = ay[c];
			anchorZ[c] = az[c];
			pinX[c] = ax[c];
			pinY[c] = ay[c];
			pinZ[c] = az[c];
			lastPinX[c] = ax[c];
			lastPinY[c] = ay[c];
			lastPinZ[c] = az[c];
		}
		for (int r = 0; r < rows; r++) {
			float d = r * spacingY;
			for (int c = 0; c < cols; c++) {
				int i = r * cols + c;
				x[i] = anchorX[c] + downX * d;
				y[i] = anchorY[c] + downY * d;
				z[i] = anchorZ[c] + downZ * d;
				px[i] = x[i];
				py[i] = y[i];
				pz[i] = z[i];
			}
		}
		placed = true;
		acc = 0f;
		updateDraw();
	}

	/**
	 * Says where the top-row point at col is held at the end of this frame. The caller calls this for every column
	 * before each step, with the shoulder positions from the current pose; row 0 never moves on its own. The
	 * substeps move it there over the frame (from the previous step's pins), so the cloth sees the shoulders move
	 * smoothly rather than jump once a frame.
	 */
	public void pin(int col, float ax, float ay, float az) {
		if (col < 0 || col >= cols) throw new IndexOutOfBoundsException("col " + col + " not in 0.." + (cols - 1));
		pinX[col] = ax;
		pinY[col] = ay;
		pinZ[col] = az;
		anchorX[col] = ax;
		anchorY[col] = ay;
		anchorZ[col] = az;
	}
	/**
	 * Advances the sheet by dt seconds: verlet flight with gravity, drag and wind, then link projection with the
	 * collider pushing points out after every iteration. Time is spent as whole 1/120 s substeps from a carried
	 * budget (see acc), with the pins placed at each substep's own moment; a frame too short for a substep only
	 * carries the drawn positions forward. Long frames are clamped to 50 ms, so a stutter cannot fling the cloth.
	 * Allocates nothing; a non-positive or non-finite dt is a no-op, and so is a null forces (the sheet simply waits
	 * for a real one).
	 */
	public void step(float dt, Forces forces, Collider collider) {
		if (!placed || forces == null || !(dt > 0f)) return;
		float t = Math.min(dt, MAX_DT);
		float owed = acc; // the substeps start this far before the frame began
		acc += t;
		int substeps = (int) (acc / MAX_SUBSTEP);
		acc = Math.max(0f, acc - substeps * MAX_SUBSTEP);
		float drag = forces.drag();
		if (!Float.isFinite(drag) || drag < 0f) drag = 0f;
		else if (drag > 1f) drag = 1f;
		// drag is the share of speed lost per 1/120 s, and every substep is exactly 1/120 s
		float damp = 1f - drag;
		for (int s = 0; s < substeps; s++) {
			// how far through this frame the end of the substep falls (just below 0 = still in the previous one)
			float u = ((s + 1) * MAX_SUBSTEP - owed) / t;
			for (int c = 0; c < cols; c++) {
				holdX[c] = lastPinX[c] + (pinX[c] - lastPinX[c]) * u;
				holdY[c] = lastPinY[c] + (pinY[c] - lastPinY[c]) * u;
				holdZ[c] = lastPinZ[c] + (pinZ[c] - lastPinZ[c]) * u;
			}
			substep(MAX_SUBSTEP, MAX_SUBSTEP * MAX_SUBSTEP, damp, forces, collider);
		}
		System.arraycopy(pinX, 0, lastPinX, 0, cols);
		System.arraycopy(pinY, 0, lastPinY, 0, cols);
		System.arraycopy(pinZ, 0, lastPinZ, 0, cols);
		if (substeps > 0) recoverIfRunaway();
		updateDraw();
	}

	/** Gives every free point the velocity (blocks per second), as if the sheet were already moving with the wearer. */
	public void setVelocity(float vx, float vy, float vz) {
		if (!Float.isFinite(vx) || !Float.isFinite(vy) || !Float.isFinite(vz)) return;
		for (int i = cols; i < x.length; i++) {
			px[i] = x[i] - vx * MAX_SUBSTEP;
			py[i] = y[i] - vy * MAX_SUBSTEP;
			pz[i] = z[i] - vz * MAX_SUBSTEP;
		}
		updateDraw();
	}

	/** drawX/Y/Z: each point carried forward by its last substep's motion over the time still owed (a fraction of a
	 * substep), the top row on this frame's pins, so what is drawn keeps up with the body every frame. */
	private void updateDraw() {
		float a = acc / MAX_SUBSTEP;
		if (!(a >= 0f)) a = 0f;
		else if (a > 1f) a = 1f;
		for (int c = 0; c < cols; c++) {
			drawX[c] = pinX[c];
			drawY[c] = pinY[c];
			drawZ[c] = pinZ[c];
		}
		for (int i = cols; i < x.length; i++) {
			drawX[i] = x[i] + (x[i] - px[i]) * a;
			drawY[i] = y[i] + (y[i] - py[i]) * a;
			drawZ[i] = z[i] + (z[i] - pz[i]) * a;
		}
	}

	private void substep(float sub, float sub2, float damp, Forces forces, Collider collider) {
		float gs = forces.gravityScale();
		if (!Float.isFinite(gs)) gs = 1f;
		float gy = GRAVITY * gs;
		float wx = forces.windX(), wy = forces.windY(), wz = forces.windZ();
		if (!Float.isFinite(wx)) wx = 0f;
		if (!Float.isFinite(wy)) wy = 0f;
		if (!Float.isFinite(wz)) wz = 0f;
		float wind2 = wx * wx + wy * wy + wz * wz;
		boolean windy = Float.isFinite(wind2) && wind2 > 0f;
		float wlen = 0f;
		if (windy) {
			wlen = (float) Math.sqrt(wind2);
			for (int i = 0; i < x.length; i++)
				writeNormal(i, scratchN, i * 3);
		}
		float maxStep = MAX_SPEED * sub, maxStep2 = maxStep * maxStep;
		// the pinned row bounces the anchors exactly, with no velocity of its own
		for (int c = 0; c < cols; c++) {
			x[c] = holdX[c];
			y[c] = holdY[c];
			z[c] = holdZ[c];
			px[c] = x[c];
			py[c] = y[c];
			pz[c] = z[c];
		}
		for (int i = cols; i < x.length; i++) {
			// Air drag pulls a point's speed toward the air's speed, not toward zero: in still air that is the old drag (the
			// cloak trails behind a running wearer), and in wind the cloth is carried along with it. Wind is a speed
			// (blocks/s); how much of it a point takes depends on how squarely its surface faces the wind, with a base
			// share so edge-on points still drift.
			float ex = 0f, ey = 0f, ez = 0f;
			if (windy) {
				float face = Math.abs(scratchN[i * 3] * wx + scratchN[i * 3 + 1] * wy + scratchN[i * 3 + 2] * wz)
						/ wlen;
				float k = (WIND_BASE + (1f - WIND_BASE) * face) * WIND_GAIN * sub;
				ex = wx * k;
				ey = wy * k;
				ez = wz * k;
			}
			float vx = ex + (x[i] - px[i] - ex) * damp, vy = ey + (y[i] - py[i] - ey) * damp, vz = ez + (z[i] - pz[i] - ez) * damp;
			float ax = 0f, ay = gy, az = 0f;
			float dx = vx + ax * sub2, dy = vy + ay * sub2, dz = vz + az * sub2;
			float d2 = dx * dx + dy * dy + dz * dz;
			if (d2 > maxStep2) {
				float f = maxStep / (float) Math.sqrt(d2);
				dx *= f;
				dy *= f;
				dz *= f;
			}
			px[i] = x[i];
			py[i] = y[i];
			pz[i] = z[i];
			x[i] += dx;
			y[i] += dy;
			z[i] += dz;
		}
		for (int it = 0; it < ITERATIONS; it++) {
			solveLinks();
			if (collider != null) collider.collide(this);
			// a collider must not drag the shoulders off their anchors: pinned points never move
			for (int c = 0; c < cols; c++) {
				x[c] = holdX[c];
				y[c] = holdY[c];
				z[c] = holdZ[c];
				px[c] = x[c];
				py[c] = y[c];
				pz[c] = z[c];
			}
		}
	}

	/** One pass of distance-link projection; pinned endpoints take no share, so free points absorb the whole
	 * correction. Structural and shear links correct only while stretched: fabric resists being pulled apart but not
	 * being folded, and pushing compressed links apart too jams a violently folded sheet into a local minimum where
	 * the geometry props itself up and gravity can no longer unfold it. */
	private void solveLinks() {
		for (int l = 0; l < linkCount; l++) {
			int a = linkA[l], b = linkB[l];
			boolean pa = a < cols, pb = b < cols;
			if (pa && pb) continue;
			float dx = x[b] - x[a], dy = y[b] - y[a], dz = z[b] - z[a];
			float d2 = dx * dx + dy * dy + dz * dz;
			if (d2 < 1e-12f) continue;
			float d = (float) Math.sqrt(d2);
			if (linkStretchOnly[l] && d <= linkRest[l]) continue;
			float diff = (d - linkRest[l]) / d * linkStiff[l];
			if (pa) {
				x[b] -= dx * diff;
				y[b] -= dy * diff;
				z[b] -= dz * diff;
			} else if (pb) {
				x[a] += dx * diff;
				y[a] += dy * diff;
				z[a] += dz * diff;
			} else {
				float h = diff * 0.5f;
				x[a] += dx * h;
				y[a] += dy * h;
				z[a] += dz * h;
				x[b] -= dx * h;
				y[b] -= dy * h;
				z[b] -= dz * h;
			}
		}
	}
	/** If anything went non-finite, or a point ended up more than 4 blocks from its anchor column's target (the
	 * sheet is only ~1 block tall, so that means the solver blew up), hang the sheet straight down from the pins
	 * again. Cheaper and calmer than trying to rescue a shredded state. */
	private void recoverIfRunaway() {
		boolean bad = false;
		for (int i = 0; i < x.length; i++)
			if (!Float.isFinite(x[i]) || !Float.isFinite(y[i]) || !Float.isFinite(z[i])) {
				bad = true;
				break;
			}
		if (!bad) {
			float lim = MAX_ANCHOR_DISTANCE * MAX_ANCHOR_DISTANCE;
			for (int i = 0; i < x.length; i++) {
				int c = i % cols;
				float dx = x[i] - anchorX[c], dy = y[i] - anchorY[c], dz = z[i] - anchorZ[c];
				if (dx * dx + dy * dy + dz * dz > lim) {
					bad = true;
					break;
				}
			}
		}
		if (bad) hangFromPins();
	}

	private void hangFromPins() {
		for (int r = 0; r < rows; r++) {
			float d = r * spacingY;
			for (int c = 0; c < cols; c++) {
				int i = r * cols + c;
				x[i] = anchorX[c];
				y[i] = anchorY[c] - d;
				z[i] = anchorZ[c];
				px[i] = x[i];
				py[i] = y[i];
				pz[i] = z[i];
			}
		}
	}

	/**
	 * Smooth surface normal at point i, written as three floats into out3. For a sheet hanging in the world
	 * (columns increasing along +X, rows hanging down -Y) this points toward -Z; flip it if your lighting assumes
	 * the opposite. Degenerate points (fully folded) come out as (0, 0, 0).
	 */
	public void normal(int i, float[] out3) {
		if (out3 == null || out3.length < 3) throw new IllegalArgumentException("out3 must hold 3 floats");
		if (i < 0 || i >= x.length) throw new IndexOutOfBoundsException("point " + i + " out of range");
		writeNormal(i, out3, 0);
	}

	/** Central-difference normal over the grid neighbours, clamped at the edges; shared with the wind code so
	 * both agree. */
	private void writeNormal(int i, float[] out, int off) {
		int r = i / cols, c = i - r * cols;
		int c0 = c > 0 ? c - 1 : c, c1 = c < cols - 1 ? c + 1 : c;
		int r0 = r > 0 ? r - 1 : r, r1 = r < rows - 1 ? r + 1 : r;
		int iu0 = r * cols + c0, iu1 = r * cols + c1, iv0 = r0 * cols + c, iv1 = r1 * cols + c;
		float ux = x[iu1] - x[iu0], uy = y[iu1] - y[iu0], uz = z[iu1] - z[iu0];
		float vx = x[iv1] - x[iv0], vy = y[iv1] - y[iv0], vz = z[iv1] - z[iv0];
		float nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
		float len2 = nx * nx + ny * ny + nz * nz;
		if (len2 < 1e-16f) {
			out[off] = 0f;
			out[off + 1] = 0f;
			out[off + 2] = 0f;
			return;
		}
		float inv = 1f / (float) Math.sqrt(len2);
		out[off] = nx * inv;
		out[off + 1] = ny * inv;
		out[off + 2] = nz * inv;
	}

	/** Forces for a cape in dead calm: normal gravity, a little air drag, no wind. Good starting point for the
	 * no-wind case; callers usually wrap this and add wind. */
	public static Forces still() {
		return new Forces() {
			public float gravityScale() { return 1f; }
			public float drag() { return 0.02f; }
			public float windX() { return 0f; }
			public float windY() { return 0f; }
			public float windZ() { return 0f; }
		};
	}

	/** Wind and gravity inputs, read fresh on every substep. Units: gravityScale multiplies the base gravity
	 * (-16 blocks/s²); wind is the air's speed in blocks/s, which drag pulls the cloth toward; drag is the share of the
	 * speed difference to the air lost per 1/120 s. Non-finite
	 * values are treated as the safe defaults (scale 1, no wind, no drag). */
	public interface Forces {
		float gravityScale();

		float drag();

		float windX();

		float windY();

		float windZ();
	}

	/** Called once per solver iteration after the links are projected, so the collider can push points back out of
	 * geometry. Keep it cheap and allocation-free; a no-op collider is fine for a day with no obstacles. Row 0 is
	 * re-snapped to the pins after every call, so colliders do not need to protect the shoulders. */
	public interface Collider {
		void collide(ClothSim cloth);
	}
}