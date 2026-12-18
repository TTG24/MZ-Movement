package com.mzcod.tacticalmovement.client.cosmetics.physics;

/**
 * Skinned cloth for the bending body's cosmetic shirts and pants: a grid of cols x rows points wrapped around a body
 * part (a 'tube' of the BodyRig), where every point has a REST point on the tube surface (where the rigid garment
 * would be) and an outward normal there. The simulated point follows its rest point with inertia, gravity, air drag
 * and wind, but may stray from it only up to a per-point MAX DISTANCE, is pulled back by a per-point SPRING, and may
 * never sink inside the body: it must stay on the outer side of its rest point's tangent plane. It also damps each
 * point's velocity RELATIVE TO ITS REST POINT'S velocity (see {@link #relativeDamping}), so a garment on a walking
 * body bounces the body instead of keeping world-space momentum and bouncing inside its max-distance spheres. Pure Java
 * on purpose: no Minecraft types, so the self-check in tools/cloth-tests can run it standalone.
 *
 * <p>Units are blocks, time is seconds, +Y up. Point i is row * cols + col; row 0 is the top of the part. When wrap is
 * true the last column is the neighbour of column 0 (a ring around the limb); when false the grid is an open panel
 * (an unfolded shirt front). Call snap() once before the first step() (or after any teleport), write tx/ty/tz,
 * nx/ny/nz, maxDist and spring for every point every frame before step(), then step(dt, forces).
 *
 * <p>Stability choices, documented because the brief leaves them open:
 * <ul>
 * <li>The spring is the acceleration choice: each substep the point accelerates toward its rest point by
 * spring² * (rest - x) (semi-implicit, folded into the verlet step). It is a real force, so air drag damps the
 * oscillation and a garment pressed against its max-distance sphere comes to rest instead of buzzing. The oscillator
 * frequency is at most spring = 60 rad/s, so spring * sub <= 0.5 at the largest substep (1/120 s): well inside the
 * stability limit of 2 for explicit verlet.</li>
 * <li>The max-distance projection moves x AND px by the same delta, which leaves the velocity untouched (the point
 * does not bounce off the invisible sphere); the remaining outward radial velocity is then removed, so the point
 * slides on the sphere instead of bouncing or pressing into it.</li>
 * <li>Glued points (maxDist <= 1e-5) take no share of link corrections (like the pinned row in ClothSim), so free
 * points absorb the whole correction and the glued point ends the substep exactly on its rest point.</li>
 * <li>Non-finite caller inputs are sanitized IN PLACE at the start of step(): non-finite rest points become 0,
 * non-finite normals become (0, 0, 0) (which disables the body constraint for that point), non-finite maxDist becomes
 * 0 (glued), non-finite spring becomes 0. Non-finite drag becomes 0, non-finite gravityScale becomes the default 1,
 * non-finite wind components become 0. If anything still ends up non-finite, the cloth snaps.</li>
 * </ul>
 */
public final class SkinCloth {
	private static final float GRAVITY = -16f;

	/** Structural and shear links are near-rigid and pull only (they correct only when longer than rest, so the cloth
	 * wrinkles freely); bend links are soft and push as well as pull, keeping the drape from creasing into sharp folds. */
	private static final float STRETCH_STIFFNESS = 0.9f;
	private static final float BEND_STIFFNESS = 0.2f;

	/** Link projections per substep: enough that a yanked garment does not visibly rubber-band. */
	private static final int ITERATIONS = 4;

	/** A long frame is clamped and split into substeps of at most 1/120 s, so a stutter cannot fling the garment. */
	private static final float MAX_DT = 0.05f;
	private static final float MAX_SUBSTEP = 1f / 120f;

	/** A rest point that moved further than this between two step() calls means a teleport: snap() instead of stepping. */
	private static final float TELEPORT_DIST = 2f;

	/** At or below this distance from its rest point a point counts as glued. */
	private static final float GLUED_EPS = 1e-5f;

	private static final float MAX_SPRING = 60f;
	/** Wind and gravity-scale clamps: huge but finite, so a silly caller value cannot overflow the arithmetic into NaN. */
	private static final float MAX_WIND = 1000f;
	private static final float MAX_GRAVITY_SCALE = 10f;

	public final int cols, rows;
	public final boolean wrap;
	/** Current positions, flat: index i = row * cols + col. */
	public final float[] x, y, z;
	/** Positions one substep ago; the difference is the velocity (verlet). */
	public final float[] px, py, pz;
	/** REST points on the body surface, written by the caller every frame before step(). */
	public final float[] tx, ty, tz;
	/** Outward unit normal of the body surface at the rest point, written by the caller. */
	public final float[] nx, ny, nz;
	/** Per point: how far (blocks) it may be from its rest point; 0 (or <= 1e-5) = glued to it. */
	public final float[] maxDist;
	/** Per point: pull toward the rest point, in 1/s (0..60); higher = snappier. */
	public final float[] spring;
	/**
	 * Damps each point's velocity RELATIVE TO ITS REST POINT'S velocity, in 1/s: every substep the point's sway
	 * away from the body decays like exp(-relativeDamping * t), so a garment bounces a walking body instead of keeping
	 * world-space momentum and bouncing inside its max-distance spheres (the walking-leg jiggle). 0 = off;
	 * non-finite values are treated as 0. Wind, gravity and the spring still act normally, so a loose hem still
	 * trails and swings, just without the high-frequency bounce. The rest points are written once per frame; they
	 * are interpolated across the substeps (from the previous step's rest points to this frame's), so every substep
	 * sees smooth body motion from the first substep on instead of a one-frame jump.
	 */
	public float relativeDamping = 10f;

	private final int[] linkA, linkB;
	private final float[] linkRest, linkStiff;
	/** True for structural and shear links (correct only when stretched); false for bend links (also push apart). */
	private final boolean[] linkStretchOnly;
	private final int linkCount;
	/** The rest points as of the last step(), so the teleport guard can tell how far they moved since. */
	private final float[] prevX, prevY, prevZ;
	/** The rest points as of the PREVIOUS step(), kept through the substeps of this one for the relative damping's
	 * rest velocity (prevX is overwritten with this frame's rest points before the substeps run). */
	private final float[] prevRestX, prevRestY, prevRestZ;
	private boolean restSeen;
	/** Simulated time owed to the garment (s), under one substep after a step(): whole fixed 1/120 s substeps, as
	 * in ClothSim (see its acc), with the rest points placed at each substep's own moment and the drawn positions
	 * carried forward over what is still owed. */
	private float acc;
	/** The rest points at the current substep's moment, between the previous step's and this frame's. */
	private final float[] rx, ry, rz;
	/** Where to DRAW each point this frame: the simulated position carried forward over the time still owed, then
	 * held to this frame's rest points (glued points on them, none inside the body or outside its sphere). */
	public final float[] drawX, drawY, drawZ;

	public SkinCloth(int cols, int rows, boolean wrap) {
		if (rows < 2) throw new IllegalArgumentException("a garment tube needs at least 2 rows");
		if (cols < 2 || (wrap && cols < 3))
			throw new IllegalArgumentException("a garment tube needs at least 2 columns (3 when wrapped)");
		this.cols = cols;
		this.rows = rows;
		this.wrap = wrap;
		int n = cols * rows;
		x = new float[n];
		y = new float[n];
		z = new float[n];
		px = new float[n];
		py = new float[n];
		pz = new float[n];
		tx = new float[n];
		ty = new float[n];
		tz = new float[n];
		nx = new float[n];
		ny = new float[n];
		nz = new float[n];
		maxDist = new float[n];
		spring = new float[n];
		prevX = new float[n];
		prevY = new float[n];
		prevZ = new float[n];
		prevRestX = new float[n];
		rx = new float[n];
		ry = new float[n];
		rz = new float[n];
		drawX = new float[n];
		drawY = new float[n];
		drawZ = new float[n];
		prevRestY = new float[n];
		prevRestZ = new float[n];
		linkCount = countLinks();
		linkA = new int[linkCount];
		linkB = new int[linkCount];
		linkRest = new float[linkCount];
		linkStiff = new float[linkCount];
		linkStretchOnly = new boolean[linkCount];
		buildLinks();
	}

	private int countLinks() {
		int k = 0;
		for (int r = 0; r < rows; r++)
			for (int c = 0; c < cols; c++) {
				if (wrap || c + 1 < cols) k++; // structural right (wraps)
				if (r + 1 < rows) {
					k++; // structural down
					k += 2; // both shear diagonals (wrap)
				}
				if (wrap || c + 2 < cols) k++; // bend right (two apart, wraps)
				if (r + 2 < rows) k++; // bend down
			}
		return k;
	}

	/** Fills the link arrays: structural (right with wrap, down), shear (both diagonals, wrapping), bend (two apart,
	 * right with wrap and down). Rest lengths are NOT known here: they are recomputed from tx/ty/tz once per step(),
	 * because the body bends and stretches and a fixed rest length would fight it. */
	private void buildLinks() {
		int k = 0;
		for (int r = 0; r < rows; r++)
			for (int c = 0; c < cols; c++) {
				int i = r * cols + c;
				if (wrap || c + 1 < cols) addLink(k++, i, r * cols + right(c), STRETCH_STIFFNESS, true);
				if (r + 1 < rows) {
					addLink(k++, i, (r + 1) * cols + c, STRETCH_STIFFNESS, true);
					if (wrap || c + 1 < cols)
						addLink(k++, i, (r + 1) * cols + right(c), STRETCH_STIFFNESS, true);
					if (wrap || c > 0)
						addLink(k++, i, (r + 1) * cols + left(c), STRETCH_STIFFNESS, true);
				}
				if (wrap || c + 2 < cols) addLink(k++, i, r * cols + right2(c), BEND_STIFFNESS, false);
				if (r + 2 < rows) addLink(k++, i, (r + 2) * cols + c, BEND_STIFFNESS, false);
			}
	}

	private int right(int c) {
		return wrap ? (c + 1) % cols : c + 1;
	}

	private int left(int c) {
		return wrap ? (c - 1 + cols) % cols : c - 1;
	}

	private int right2(int c) {
		return wrap ? (c + 2) % cols : c + 2;
	}

	private void addLink(int k, int a, int b, float stiff, boolean stretchOnly) {
		linkA[k] = a;
		linkB[k] = b;
		linkStiff[k] = stiff;
		linkStretchOnly[k] = stretchOnly;
	}

	/** Rest lengths follow the REST points of this frame: the body bends and stretches under the garment, and a
	 * fixed rest length would fight every pose. */
	private void refreshLinkRests() {
		for (int k = 0; k < linkCount; k++) {
			int a = linkA[k], b = linkB[k];
			float dx = tx[b] - tx[a], dy = ty[b] - ty[a], dz = tz[b] - tz[a];
			linkRest[k] = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
		}
	}

	/**
	 * Puts every point exactly on its rest point with zero velocity: the first frame, and any teleport. Non-finite
	 * rest components are sanitized to 0 first, so a snap can never plant a NaN.
	 */
	public void snap() {
		sanitizeRests();
		for (int i = 0; i < x.length; i++) {
			x[i] = tx[i];
			y[i] = ty[i];
			z[i] = tz[i];
			px[i] = x[i];
			py[i] = y[i];
			pz[i] = z[i];
		}
		acc = 0f;
		System.arraycopy(tx, 0, rx, 0, x.length);
		System.arraycopy(ty, 0, ry, 0, x.length);
		System.arraycopy(tz, 0, rz, 0, x.length);
		updateDraw();
	}

	/**
	 * Advances the garment by dt seconds: verlet flight with gravity, drag and wind, the positional spring pull, link
	 * projection with rest lengths from this frame's REST points, then the per-point constraints (glued, body tangent
	 * plane, max-distance sphere). Time is spent as whole 1/120 s substeps from a carried budget (see acc), with the
	 * rest points placed at each substep's own moment; a frame too short for a substep only updates the drawn
	 * positions (drawX). Long frames are clamped to 50 ms, so a stutter
	 * cannot fling the garment. If any rest point moved more than 2 blocks since the last step() (a teleport), the cloth
	 * snaps instead of stepping. Allocates nothing; a null forces is a no-op. A non-positive dt does not fly the
	 * cloth, but the per-point constraints are still re-enforced, so the garment always ends a step() inside its
	 * spheres around the current REST points even if the caller moved them without a real step.
	 */
	public void step(float dt, ClothSim.Forces forces) {
		if (forces == null) return;
		sanitizeRests();
		sanitizePerPoint();
		boolean teleported = false;
		if (restSeen) {
			float lim = TELEPORT_DIST * TELEPORT_DIST;
			for (int i = 0; i < x.length; i++) {
				float dx = tx[i] - prevX[i], dy = ty[i] - prevY[i], dz = tz[i] - prevZ[i];
				if (dx * dx + dy * dy + dz * dz > lim) {
					teleported = true;
					break;
				}
			}
		}
		boolean hadPrevRest = restSeen;
		if (hadPrevRest) { // keep the previous step's rest points for the relative damping (prevX is about to be
			System.arraycopy(prevX, 0, prevRestX, 0, x.length); // overwritten with this frame's rest points)
			System.arraycopy(prevY, 0, prevRestY, 0, x.length);
			System.arraycopy(prevZ, 0, prevRestZ, 0, x.length);
		}
		System.arraycopy(tx, 0, prevX, 0, x.length);
		System.arraycopy(ty, 0, prevY, 0, x.length);
		System.arraycopy(tz, 0, prevZ, 0, x.length);
		restSeen = true;
		if (teleported || anyNonFinite()) {
			snap();
			return;
		}
		if (!(dt > 0f)) { // a paused or degenerate frame: constrain to this frame's rest points, do not fly
			System.arraycopy(tx, 0, rx, 0, x.length);
			System.arraycopy(ty, 0, ry, 0, x.length);
			System.arraycopy(tz, 0, rz, 0, x.length);
			project();
			updateDraw();
			return;
		}
		// Whole fixed 1/120 s substeps from the carried budget (see acc); the rest points are placed at each
		// substep's own moment of the frame, between the previous step's and this frame's.
		float t = Math.min(dt, MAX_DT);
		float owed = acc;
		acc += t;
		int substeps = (int) (acc / MAX_SUBSTEP);
		acc = Math.max(0f, acc - substeps * MAX_SUBSTEP);
		float sub = MAX_SUBSTEP;
		if (substeps == 0) {
			updateDraw();
			return;
		}
		refreshLinkRests();
		float drag = forces.drag();
		if (!Float.isFinite(drag) || drag < 0f) drag = 0f;
		else if (drag > 1f) drag = 1f;
		// drag is the share of the speed difference to the air lost per 1/120 s; scale it to the substep so the feel
		// does not depend on the frame rate
		float damp = (float) Math.pow(1f - drag, sub * 120f);
		float gs = forces.gravityScale();
		if (!Float.isFinite(gs)) gs = 1f;
		gs = Math.max(-MAX_GRAVITY_SCALE, Math.min(MAX_GRAVITY_SCALE, gs));
		float gy = GRAVITY * gs;
		float wx = clampWind(forces.windX()), wy = clampWind(forces.windY()), wz = clampWind(forces.windZ());
		// Relative damping: the share of the velocity RELATIVE TO THE REST POINT that survives one substep. The
		// exponential makes it frame-rate independent, like the air drag above.
		float relDamp = 1f;
		float rd = relativeDamping;
		if (Float.isFinite(rd) && rd > 0f)
			relDamp = (float) Math.exp(-rd * sub);
		// The rest points are written once per frame; they move at a steady speed across it, so every substep sees
		// smooth body motion instead of a one-frame jump. rvScale turns (rest - prevRest) into one substep's share.
		float rvScale = hadPrevRest ? sub / t : 0f;
		for (int s = 0; s < substeps; s++) {
			float u = hadPrevRest ? ((s + 1) * sub - owed) / t : 1f;
			for (int i = 0; i < x.length; i++) {
				rx[i] = hadPrevRest ? prevRestX[i] + (tx[i] - prevRestX[i]) * u : tx[i];
				ry[i] = hadPrevRest ? prevRestY[i] + (ty[i] - prevRestY[i]) * u : ty[i];
				rz[i] = hadPrevRest ? prevRestZ[i] + (tz[i] - prevRestZ[i]) * u : tz[i];
			}
			substep(sub, sub * sub, damp, gy, wx, wy, wz, relDamp, rvScale);
		}
		if (anyNonFinite()) snap();
		else updateDraw();
	}

	private float clampWind(float w) {
		if (!Float.isFinite(w)) return 0f;
		return Math.max(-MAX_WIND, Math.min(MAX_WIND, w));
	}

	private void substep(float sub, float sub2, float damp, float gy, float wx, float wy, float wz, float relDamp,
			float rvScale) {
		float wsubx = wx * sub, wsuby = wy * sub, wsubz = wz * sub;
		for (int i = 0; i < x.length; i++) {
			// Air drag pulls a point's velocity toward the air's velocity, not toward zero: in still air that is the
			// old drag (the garment trails a running wearer), in wind the cloth is carried along with it.
			float vx = wsubx + (x[i] - px[i] - wsubx) * damp;
			float vy = wsuby + (y[i] - py[i] - wsuby) * damp;
			float vz = wsubz + (z[i] - pz[i] - wsubz) * damp;
			if (relDamp < 1f) {
				// Relative damping: kill the point's sway RELATIVE TO THE BODY, not its world velocity. A point on
				// a walking leg keeps its share of the body's motion (the rest point's, interpolated across the
				// frame: rvScale * (rest - prevRest) is the rest point's displacement over this substep) and only
				// the sway relative to that dies out, so the leg's stride no longer bounces the garment around.
				float rdx = (tx[i] - prevRestX[i]) * rvScale;
				float rdy = (ty[i] - prevRestY[i]) * rvScale;
				float rdz = (tz[i] - prevRestZ[i]) * rvScale;
				vx = rdx + (vx - rdx) * relDamp;
				vy = rdy + (vy - rdy) * relDamp;
				vz = rdz + (vz - rdz) * relDamp;
			}
			// The spring is a real force toward the rest point (spring² * distance, so the pull rate in 1/s equals
			// the spring value); drag damps it and the sphere contact stays inelastic, so the garment settles.
			float s = spring[i];
			float ax = 0f, ay = gy, az = 0f;
			if (s > 0f) {
				float k = s * s;
				ax += k * (rx[i] - x[i]);
				ay += k * (ry[i] - y[i]);
				az += k * (rz[i] - z[i]);
			}
			float dx = vx + ax * sub2, dy = vy + ay * sub2, dz = vz + az * sub2;
			px[i] = x[i];
			py[i] = y[i];
			pz[i] = z[i];
			x[i] += dx;
			y[i] += dy;
			z[i] += dz;
		}
		solveLinks();
		project();
	}

	/** Distance-link projection. Glued endpoints take no share, so free points absorb the whole correction and the
	 * glued point stays exactly on its rest point. Structural and shear links correct only while stretched (fabric
	 * resists being pulled apart but not being folded, so the cloth can wrinkle); bend links push apart as well. */
	private void solveLinks() {
		for (int it = 0; it < ITERATIONS; it++)
			for (int k = 0; k < linkCount; k++) {
				int a = linkA[k], b = linkB[k];
				boolean ga = maxDist[a] <= GLUED_EPS, gb = maxDist[b] <= GLUED_EPS;
				if (ga && gb) continue;
				float dx = x[b] - x[a], dy = y[b] - y[a], dz = z[b] - z[a];
				float d2 = dx * dx + dy * dy + dz * dz;
				if (d2 < 1e-12f) continue;
				float d = (float) Math.sqrt(d2);
				if (linkStretchOnly[k] && d <= linkRest[k]) continue;
				float diff = (d - linkRest[k]) / d * linkStiff[k];
				if (ga) {
					x[b] -= dx * diff;
					y[b] -= dy * diff;
					z[b] -= dz * diff;
				} else if (gb) {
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

	/** The per-point constraints, in the brief's order: glued points bounce their rest point exactly; points never sink
	 * inside the body (they stay on the outer side of the rest point's tangent plane); and no point leaves its
	 * max-distance sphere. */
	private void project() {
		for (int i = 0; i < x.length; i++) {
			float md = maxDist[i];
			if (md <= GLUED_EPS) {
				x[i] = rx[i];
				y[i] = ry[i];
				z[i] = rz[i];
				px[i] = x[i];
				py[i] = y[i];
				pz[i] = z[i];
				continue;
			}
			float ox = x[i] - rx[i], oy = y[i] - ry[i], oz = z[i] - rz[i];
			boolean moved = false;
			// The body: if the point is inside the rest point's tangent plane, push it back onto the plane. The
			// normal is normalized so a sloppy caller normal still projects exactly onto the plane.
			float nnx = nx[i], nny = ny[i], nnz = nz[i];
			float len2 = nnx * nnx + nny * nny + nnz * nnz;
			if (Float.isFinite(len2) && len2 > 1e-12f) {
				float dot = ox * nnx + oy * nny + oz * nnz;
				if (dot < 0f) {
					// o' = o - n_hat * dot, with n_hat = n / |n|
					float k = dot / (float) Math.sqrt(len2);
					ox -= nnx * k;
					oy -= nny * k;
					oz -= nnz * k;
					moved = true;
				}
			}
			// The sphere: if the point is further than maxDist from its rest point, pull it back onto the sphere.
			// (Uniformly scaling the offset keeps it on the plane: the plane is a subspace through the rest point.)
			float d2 = ox * ox + oy * oy + oz * oz;
			boolean onSphere = d2 > md * md;
			if (onSphere) {
				float scale = md / (float) Math.sqrt(d2);
				ox *= scale;
				oy *= scale;
				oz *= scale;
				moved = true;
			}
			if (!moved) continue;
			// Write the corrected offset back. x AND px move by the same delta, so the projections themselves do not
			// change the velocity (the point does not bounce off the plane or the sphere); then the remaining
			// outward radial velocity is removed, so the point slides on the sphere instead of pressing into it.
			float mx = rx[i] + ox - x[i], my = ry[i] + oy - y[i], mz = rz[i] + oz - z[i];
			x[i] += mx;
			y[i] += my;
			z[i] += mz;
			px[i] += mx;
			py[i] += my;
			pz[i] += mz;
			if (onSphere) {
				float d = (float) Math.sqrt(ox * ox + oy * oy + oz * oz);
				if (d > 1e-12f) {
					float ux = ox / d, uy = oy / d, uz = oz / d;
					float vout = (x[i] - px[i]) * ux + (y[i] - py[i]) * uy + (z[i] - pz[i]) * uz;
					if (vout > 0f) {
						px[i] += ux * vout;
						py[i] += uy * vout;
						pz[i] += uz * vout;
					}
				}
			}
		}
	}

	/** drawX/Y/Z: each point carried forward by its last substep's motion over the time still owed, then held to this
	 * frame's rest points by the per-point constraints (glued on the rest point, outside the body's tangent plane,
	 * inside the max-distance sphere), so the drawn garment keeps up with the body and never shows inside it. */
	private void updateDraw() {
		float a = acc / MAX_SUBSTEP;
		if (!(a >= 0f)) a = 0f;
		else if (a > 1f) a = 1f;
		for (int i = 0; i < x.length; i++) {
			float md = maxDist[i];
			if (md <= GLUED_EPS) {
				drawX[i] = tx[i];
				drawY[i] = ty[i];
				drawZ[i] = tz[i];
				continue;
			}
			float ox = x[i] + (x[i] - px[i]) * a - tx[i];
			float oy = y[i] + (y[i] - py[i]) * a - ty[i];
			float oz = z[i] + (z[i] - pz[i]) * a - tz[i];
			float nnx = nx[i], nny = ny[i], nnz = nz[i];
			float len2 = nnx * nnx + nny * nny + nnz * nnz;
			if (Float.isFinite(len2) && len2 > 1e-12f) {
				float dot = ox * nnx + oy * nny + oz * nnz;
				if (dot < 0f) {
					float q = dot / len2;
					ox -= nnx * q;
					oy -= nny * q;
					oz -= nnz * q;
				}
			}
			float d2 = ox * ox + oy * oy + oz * oz;
			if (d2 > md * md) {
				float scale = md / (float) Math.sqrt(d2);
				ox *= scale;
				oy *= scale;
				oz *= scale;
			}
			drawX[i] = tx[i] + ox;
			drawY[i] = ty[i] + oy;
			drawZ[i] = tz[i] + oz;
		}
	}

	/**
	 * The cloth's own surface normal at point i, written as three floats into out3: a central difference over the
	 * grid neighbours (columns wrap when the tube wraps, rows are clamped at the top and bottom), oriented the same
	 * way as the rest normal at i (flipped if it points against it). A fully folded point (degenerate cross product)
	 * falls back to the rest normal; a caller-written non-finite rest normal falls back to (0, 0, 0).
	 */
	public void normal(int i, float[] out3) {
		if (out3 == null || out3.length < 3) throw new IllegalArgumentException("out3 must hold 3 floats");
		if (i < 0 || i >= x.length) throw new IndexOutOfBoundsException("point " + i + " out of range");
		int r = i / cols, c = i - r * cols;
		int c0 = wrap ? (c - 1 + cols) % cols : (c > 0 ? c - 1 : c);
		int c1 = wrap ? (c + 1) % cols : (c < cols - 1 ? c + 1 : c);
		int r0 = r > 0 ? r - 1 : r, r1 = r < rows - 1 ? r + 1 : r;
		int iu0 = r * cols + c0, iu1 = r * cols + c1, iv0 = r0 * cols + c, iv1 = r1 * cols + c;
		// from the drawn positions, so the lighting matches the surface that is drawn
		float ux = drawX[iu1] - drawX[iu0], uy = drawY[iu1] - drawY[iu0], uz = drawZ[iu1] - drawZ[iu0];
		float vx = drawX[iv1] - drawX[iv0], vy = drawY[iv1] - drawY[iv0], vz = drawZ[iv1] - drawZ[iv0];
		float nxv = uy * vz - uz * vy, nyv = uz * vx - ux * vz, nzv = ux * vy - uy * vx;
		float len2 = nxv * nxv + nyv * nyv + nzv * nzv;
		float rx = nx[i], ry = ny[i], rz = nz[i];
		if (!Float.isFinite(rx) || !Float.isFinite(ry) || !Float.isFinite(rz)) {
			rx = 0f;
			ry = 0f;
			rz = 0f;
		}
		if (len2 < 1e-16f) {
			// Degenerate (folded flat): fall back to the rest normal rather than reporting (0, 0, 0).
			out3[0] = rx;
			out3[1] = ry;
			out3[2] = rz;
			return;
		}
		float inv = 1f / (float) Math.sqrt(len2);
		nxv *= inv;
		nyv *= inv;
		nzv *= inv;
		if (nxv * rx + nyv * ry + nzv * rz < 0f) {
			nxv = -nxv;
			nyv = -nyv;
			nzv = -nzv;
		}
		out3[0] = nxv;
		out3[1] = nyv;
		out3[2] = nzv;
	}

	/** Non-finite rest components become 0, in place: the caller rewrites these arrays every frame anyway, and a
	 * NaN rest point would otherwise poison the links, the spring and the sphere constraint. */
	private void sanitizeRests() {
		for (int i = 0; i < tx.length; i++) {
			if (!Float.isFinite(tx[i])) tx[i] = 0f;
			if (!Float.isFinite(ty[i])) ty[i] = 0f;
			if (!Float.isFinite(tz[i])) tz[i] = 0f;
		}
	}

	/** Non-finite maxDist becomes 0 (glued), non-finite spring becomes 0, non-finite normals become (0, 0, 0); all
	 * in place. Also clamps spring into 0..60 and maxDist at 0 (a negative distance is meaningless). */
	private void sanitizePerPoint() {
		for (int i = 0; i < maxDist.length; i++) {
			float md = maxDist[i];
			maxDist[i] = (!Float.isFinite(md) || md < 0f) ? 0f : md;
			float s = spring[i];
			spring[i] = !Float.isFinite(s) ? 0f : Math.min(MAX_SPRING, Math.max(0f, s));
			if (!Float.isFinite(nx[i])) nx[i] = 0f;
			if (!Float.isFinite(ny[i])) ny[i] = 0f;
			if (!Float.isFinite(nz[i])) nz[i] = 0f;
		}
	}

	private boolean anyNonFinite() {
		for (int i = 0; i < x.length; i++)
			if (!Float.isFinite(x[i]) || !Float.isFinite(y[i]) || !Float.isFinite(z[i])
					|| !Float.isFinite(px[i]) || !Float.isFinite(py[i]) || !Float.isFinite(pz[i]))
				return true;
		return false;
	}
}