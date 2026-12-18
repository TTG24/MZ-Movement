import com.mzcod.tacticalmovement.client.cosmetics.physics.ClothSim;
import com.mzcod.tacticalmovement.client.cosmetics.physics.SkinCloth;

import java.util.Random;

/**
 * Self-check for SkinCloth: package-less, run with a plain main(), throws on any failed assertion and prints
 * 'OK <name>' per passing check. Compile together with the SkinCloth source and the stub ClothSim (which only
 * carries the Forces interface); see the task brief for the exact command.
 */
public class SkinClothCheck {
	static final float DT = 1f / 60f;

	public static void main(String[] args) {
		constructorValidation();
		snapPutsPointsOnRests();
		stillRingSettles();
		neverSinksInsideMovingBox();
		gluedPointsSurviveRotation();
		looseHemLagsSwingsAndDies();
		windPushesLoosePoints();
		walkingLegDoesNotJiggle();
		fuzzNeverNaNsOrEscapes();
		teleportSnaps();
		surfaceNormalSanity();
		System.out.println("ALL CHECKS PASSED");
	}

	// ---------------------------------------------------------------- helpers

	/** Mutable forces for the tests. */
	static final class F implements ClothSim.Forces {
		float gs = 1f, drag = 0.02f, wx = 0f, wy = 0f, wz = 0f;

		public float gravityScale() { return gs; }

		public float drag() { return drag; }

		public float windX() { return wx; }

		public float windY() { return wy; }

		public float windZ() { return wz; }
	}

	/**
	 * Writes rest points and outward normals for a ring (wrap tube) around a square box cross-section: half-extent a
	 * in X and Z, centred at (ox, oz), rows hanging down from yTop+oy with spacing h, optionally rotated around Y by
	 * angle. Normals are the horizontal outward face normals, rotated with the box.
	 */
	static void ringRests(SkinCloth c, double ox, double oy, double oz, double a, double yTop, double h,
			double angle) {
		double cos = Math.cos(angle), sin = Math.sin(angle);
		for (int r = 0; r < c.rows; r++)
			for (int col = 0; col < c.cols; col++) {
				double s = ((double) col / c.cols) * 8 * a; // position around the square perimeter
				double lx, lz, nx, nz;
				if (s < 2 * a) {
					lx = a; lz = -a + s; nx = 1; nz = 0;
				} else if (s < 4 * a) {
					lz = a; lx = a - (s - 2 * a); nx = 0; nz = 1;
				} else if (s < 6 * a) {
					lx = -a; lz = a - (s - 4 * a); nx = -1; nz = 0;
				} else {
					lz = -a; lx = -a + (s - 6 * a); nx = 0; nz = -1;
				}
				int i = r * c.cols + col;
				c.tx[i] = (float) (ox + lx * cos + lz * sin);
				c.ty[i] = (float) (oy + yTop - r * h);
				c.tz[i] = (float) (oz - lx * sin + lz * cos);
				c.nx[i] = (float) (nx * cos + nz * sin);
				c.ny[i] = 0f;
				c.nz[i] = (float) (-nx * sin + nz * cos);
			}
	}

	/**
	 * Writes rest points and outward normals for a vertical leg-like tube: a square cross-section of half-extent a
	 * centred on the leg axis, rows hanging down from the hip at (0, hipY, 0), the whole tube rotated by `angle`
	 * radians about the X axis through the hip (the leg swings forward/back in the sagittal plane, like walking).
	 * The normals rotate with the tube.
	 */
	static void legRests(SkinCloth c, double hipY, double a, double h, double angle) {
		double cos = Math.cos(angle), sin = Math.sin(angle);
		for (int r = 0; r < c.rows; r++)
			for (int col = 0; col < c.cols; col++) {
				double s = ((double) col / c.cols) * 8 * a; // position around the square perimeter
				double lx, lz, nx, nz;
				if (s < 2 * a) {
					lx = a; lz = -a + s; nx = 1; nz = 0;
				} else if (s < 4 * a) {
					lz = a; lx = a - (s - 2 * a); nx = 0; nz = 1;
				} else if (s < 6 * a) {
					lx = -a; lz = a - (s - 4 * a); nx = -1; nz = 0;
				} else {
					lz = -a; lx = -a + (s - 6 * a); nx = 0; nz = -1;
				}
				double ly = -r * h; // hangs below the hip
				int i = r * c.cols + col;
				// rotate (y, z) about the X axis through the hip
				c.tx[i] = (float) lx;
				c.ty[i] = (float) (hipY + ly * cos - lz * sin);
				c.tz[i] = (float) (ly * sin + lz * cos);
				c.nx[i] = (float) nx;
				c.ny[i] = (float) (-nz * sin);
				c.nz[i] = (float) (nz * cos);
			}
	}

	static void fill(SkinCloth c, float maxDist, float spring) {
		for (int i = 0; i < c.maxDist.length; i++) {
			c.maxDist[i] = maxDist;
			c.spring[i] = spring;
		}
	}

	static void assertFinite(SkinCloth c, String tag) {
		for (int i = 0; i < c.x.length; i++)
			if (!Float.isFinite(c.x[i]) || !Float.isFinite(c.y[i]) || !Float.isFinite(c.z[i])
					|| !Float.isFinite(c.px[i]) || !Float.isFinite(c.py[i]) || !Float.isFinite(c.pz[i]))
				throw new AssertionError(tag + ": non-finite position at point " + i);
	}

	/** No DRAWN point may leave its (sanitized) max-distance sphere around this frame's rest point (the simulated
	 * points sit at the substep's own moment, a fraction of a substep behind the frame). */
	static void assertSphere(SkinCloth c, String tag) {
		for (int i = 0; i < c.x.length; i++) {
			float dx = c.drawX[i] - c.tx[i], dy = c.drawY[i] - c.ty[i], dz = c.drawZ[i] - c.tz[i];
			float d2 = dx * dx + dy * dy + dz * dz;
			float md = c.maxDist[i];
			if (!(d2 <= (md + 1e-4f) * (md + 1e-4f)))
				throw new AssertionError(tag + ": point " + i + " escaped its sphere: " + Math.sqrt(d2) + " > " + md);
		}
	}

	/** No DRAWN point may be inside its rest point's tangent plane (rest normals are unit). */
	static void assertOutsideBody(SkinCloth c, String tag) {
		for (int i = 0; i < c.x.length; i++) {
			float dx = c.drawX[i] - c.tx[i], dy = c.drawY[i] - c.ty[i], dz = c.drawZ[i] - c.tz[i];
			float dot = dx * c.nx[i] + dy * c.ny[i] + dz * c.nz[i];
			if (dot < -0.001f)
				throw new AssertionError(tag + ": point " + i + " sank inside the body by " + (-dot));
		}
	}

	static void ok(String name) {
		System.out.println("OK " + name);
	}

	// ---------------------------------------------------------------- checks

	/** Constructor arguments: rows >= 2 always, cols >= 2, and cols >= 3 when the columns wrap. */
	static void constructorValidation() {
		boolean threw = false;
		try {
			new SkinCloth(2, 2, true);
		} catch (IllegalArgumentException e) {
			threw = true;
		}
		if (!threw) throw new AssertionError("wrap with 2 columns must throw");
		threw = false;
		try {
			new SkinCloth(3, 1, false);
		} catch (IllegalArgumentException e) {
			threw = true;
		}
		if (!threw) throw new AssertionError("1 row must throw");
		new SkinCloth(3, 2, true); // must not throw
		new SkinCloth(2, 2, false); // must not throw
		ok("constructor-validation");
	}

	/** (1) After snap() every point is exactly on its rest point, with zero velocity. */
	static void snapPutsPointsOnRests() {
		SkinCloth c = new SkinCloth(8, 4, true);
		ringRests(c, 0, 0, 0, 0.3, 1.2, 0.12, 0);
		fill(c, 0.05f, 10f);
		c.x[0] = 9f; // dirty state on purpose
		c.py[3] = -9f;
		c.snap();
		for (int i = 0; i < c.x.length; i++) {
			if (c.x[i] != c.tx[i] || c.y[i] != c.ty[i] || c.z[i] != c.tz[i])
				throw new AssertionError("snap: point " + i + " not on its rest point");
			if (c.px[i] != c.x[i] || c.py[i] != c.y[i] || c.pz[i] != c.z[i])
				throw new AssertionError("snap: point " + i + " has velocity");
		}
		// and a snap after garbage (NaN rest) still lands on finite points
		c.tx[2] = Float.NaN;
		c.snap();
		assertFinite(c, "snap");
		if (c.x[2] != 0f || c.y[2] != c.ty[2] || c.z[2] != c.tz[2])
			throw new AssertionError("snap with NaN rest must fall back to 0");
		ok("snap-puts-points-on-rests");
	}

	/** (2) A ring tube on a still vertical box, all maxDist 0.05, settles within 3 s and never leaves its spheres. */
	static void stillRingSettles() {
		SkinCloth c = new SkinCloth(8, 4, true);
		ringRests(c, 0, 0, 0, 0.3, 1.2, 0.12, 0);
		fill(c, 0.05f, 12f);
		c.snap();
		F f = new F();
		f.drag = 0.05f;
		float settledMax = 0f;
		float[] prev = new float[c.x.length * 3];
		System.arraycopy(c.x, 0, prev, 0, c.x.length);
		System.arraycopy(c.y, 0, prev, c.x.length, c.x.length);
		System.arraycopy(c.z, 0, prev, 2 * c.x.length, c.x.length);
		for (int frame = 0; frame < 180; frame++) { // 3 s
			c.step(DT, f);
			assertFinite(c, "still-ring");
			assertSphere(c, "still-ring");
			float t = (frame + 1) * DT;
			if (t >= 2.5f) { // the last half second: the garment must have come to rest
				float maxMove = 0f;
				for (int i = 0; i < c.x.length; i++) {
					float dx = c.x[i] - prev[i], dy = c.y[i] - prev[c.x.length + i],
							dz = c.z[i] - prev[2 * c.x.length + i];
					maxMove = Math.max(maxMove, dx * dx + dy * dy + dz * dz);
				}
				settledMax = Math.max(settledMax, (float) Math.sqrt(maxMove));
			}
			System.arraycopy(c.x, 0, prev, 0, c.x.length);
			System.arraycopy(c.y, 0, prev, c.x.length, c.x.length);
			System.arraycopy(c.z, 0, prev, 2 * c.x.length, c.x.length);
		}
		if (settledMax >= 0.001f)
			throw new AssertionError("still-ring: not settled, last frames moved up to " + settledMax);
		ok("still-ring-settles");
	}

	/** (3) The box moves sideways at 6 b/s and stops suddenly: no point ever sinks inside the body. */
	static void neverSinksInsideMovingBox() {
		SkinCloth c = new SkinCloth(8, 4, true);
		ringRests(c, 0, 0, 0, 0.3, 1.2, 0.12, 0);
		fill(c, 0.25f, 8f);
		c.snap();
		F f = new F();
		f.drag = 0.05f;
		for (int frame = 0; frame < 150; frame++) { // 2.5 s
			double t = frame * DT;
			double ox = t < 0.4 ? 6.0 * t : 2.4; // 6 b/s for 0.4 s, then stopped dead
			ringRests(c, ox, 0, 0, 0.3, 1.2, 0.12, 0);
			c.step(DT, f);
			assertFinite(c, "moving-box");
			assertSphere(c, "moving-box");
			assertOutsideBody(c, "moving-box");
		}
		ok("never-sinks-inside-moving-box");
	}

	/** (4) Glued points (maxDist 0) stay exactly on their rest points while the box rotates 90 degrees in 0.2 s. */
	static void gluedPointsSurviveRotation() {
		SkinCloth c = new SkinCloth(8, 3, true);
		ringRests(c, 0, 0, 0, 0.3, 1.2, 0.15, 0);
		for (int i = 0; i < c.maxDist.length; i++) {
			c.maxDist[i] = (i < c.cols) ? 0f : 0.1f; // the waistband row is glued
			c.spring[i] = (i < c.cols) ? 0f : 10f;
		}
		c.snap();
		F f = new F();
		f.drag = 0.02f;
		for (int frame = 0; frame < 30; frame++) { // 0.5 s: 0.2 s of rotation, then still
			double t = frame * DT;
			double angle = t < 0.2 ? (t / 0.2) * (Math.PI / 2) : Math.PI / 2;
			ringRests(c, 0, 0, 0, 0.3, 1.2, 0.15, angle);
			c.step(DT, f);
			assertFinite(c, "rotation");
			assertSphere(c, "rotation");
			for (int i = 0; i < c.cols; i++) {
				float dx = c.x[i] - c.tx[i], dy = c.y[i] - c.ty[i], dz = c.z[i] - c.tz[i];
				float d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
				if (d > 1e-6f)
					throw new AssertionError("rotation: glued point " + i + " drifted " + d + " off its rest point");
			}
		}
		ok("glued-points-survive-rotation");
	}

	/** (5) A loose bottom row (maxDist 0.15) trails while the box moves sideways at 6 b/s, swings back through its
	 * rest point after the box stops, and the swing dies out within ~2 s. The trailing is measured on the hem's
	 * trailing-capable columns only: points on the leading (+X) face are pressed flat against the body by the
	 * tangent-plane constraint and physically cannot trail, so including them would only dilute the signal. */
	static void looseHemLagsSwingsAndDies() {
		SkinCloth c = new SkinCloth(8, 3, true);
		ringRests(c, 0, 0, 0, 0.3, 1.2, 0.2, 0);
		for (int i = 0; i < c.maxDist.length; i++) {
			int r = i / c.cols;
			c.maxDist[i] = r == 0 ? 0f : (r == 1 ? 0.05f : 0.15f);
			c.spring[i] = r == 0 ? 0f : (r == 1 ? 8f : 4f);
		}
		c.snap();
		F f = new F();
		f.drag = 0.02f;
		float moveMs = 0.3f; // the box moves for 0.3 s, then stops dead
		int stopFrame = (int) Math.round(moveMs / DT); // last frame the box is still moving
		float lagAtStop = 0f, overshoot = 0f;
		float lateMaxOffset = 0f, lateMaxMove = 0f;
		float[] prevX = new float[c.x.length];
		System.arraycopy(c.x, 0, prevX, 0, c.x.length);
		for (int frame = 0; frame < 180; frame++) { // 3 s total
			double t = frame * DT;
			double ox = t < moveMs ? 6.0 * t : 6.0 * moveMs;
			ringRests(c, ox, 0, 0, 0.3, 1.2, 0.2, 0);
			c.step(DT, f);
			assertFinite(c, "hem");
			assertSphere(c, "hem");
			int base = 2 * c.cols; // bottom row
			if (frame == stopFrame) { // while the box is still moving at full speed
				float sum = 0f;
				int n = 0;
				for (int col = 0; col < c.cols; col++) {
					if (c.nx[base + col] > 0.5f)
						continue; // leading face: pinned against the body, cannot trail
					sum += c.x[base + col] - c.tx[base + col];
					n++;
				}
				lagAtStop = sum / n;
			}
			if (t > moveMs) {
				for (int i = base; i < base + c.cols; i++)
					overshoot = Math.max(overshoot, c.x[i] - c.tx[i]);
				if (t >= 2.6f) { // the last 0.4 s: the swing must be dead
					for (int i = base; i < base + c.cols; i++) {
						lateMaxOffset = Math.max(lateMaxOffset, Math.abs(c.x[i] - c.tx[i]));
						float dx = c.x[i] - prevX[i];
						lateMaxMove = Math.max(lateMaxMove, Math.abs(dx));
					}
				}
			}
			System.arraycopy(c.x, 0, prevX, 0, c.x.length);
		}
		if (!(lagAtStop < -0.01f))
			throw new AssertionError("hem: bottom row did not trail while the box moved (lag " + lagAtStop + ")");
		if (!(overshoot > 0.01f))
			throw new AssertionError("hem: bottom row never swung back past its rest point (overshoot " + overshoot
					+ ")");
		if (lateMaxOffset >= 0.02f)
			throw new AssertionError("hem: swing still alive at the end, offsets up to " + lateMaxOffset);
		if (lateMaxMove >= 0.001f)
			throw new AssertionError("hem: still moving at the end, up to " + lateMaxMove + " per frame");
		ok("loose-hem-lags-swings-and-dies");
	}

	/** (6) Wind along +X pushes loose points toward +X, and they stay within their max distance. */
	static void windPushesLoosePoints() {
		SkinCloth c = new SkinCloth(8, 3, true);
		ringRests(c, 0, 0, 0, 0.3, 1.2, 0.15, 0);
		for (int i = 0; i < c.maxDist.length; i++) {
			c.maxDist[i] = (i < c.cols) ? 0f : 0.2f; // waistband glued, the rest loose
			c.spring[i] = (i < c.cols) ? 0f : (i < 2 * c.cols ? 3f : 1f);
		}
		c.snap();
		F f = new F();
		f.gs = 0f; // no gravity: the wind is the only story here
		f.drag = 0.02f;
		f.wx = 30f; // a strong gust
		for (int frame = 0; frame < 120; frame++) { // 2 s
			c.step(DT, f);
			assertFinite(c, "wind");
			assertSphere(c, "wind");
		}
		// Measure the columns the wind can actually push: a point whose outward rest normal faces away from the
		// wind is pressed flat against the body by the tangent-plane constraint and cannot move downwind.
		int base = 2 * c.cols;
		float sum = 0f;
		int n = 0;
		for (int i = base; i < base + c.cols; i++) {
			if (c.nx[i] * f.wx < 0f)
				continue;
			sum += c.x[i] - c.tx[i];
			n++;
		}
		float mean = sum / n;
		if (!(mean > 0.015f))
			throw new AssertionError("wind: bottom row not pushed toward +X (mean offset " + mean + ")");
		ok("wind-pushes-loose-points");
	}

	/** (7) A walking leg jiggles less with relative damping. A vertical leg-like tube (4x4 pixel box, 12 pixels
	 * long) whose rest points swing about the hip like a walking leg (angle = 0.5 rad * sin(2*pi*1.0*t), 60 fps for
	 * 4 s): the jiggle is the mean over points and frames of |second difference over frames of (p - rest)|, the
	 * high-frequency motion relative to the body. With relativeDamping 0 (the old behaviour) the points keep their
	 * world momentum, overshoot inside their max-distance spheres and bounce; with the default (10) the sway
	 * relative to the body dies out. The default must be at most 40% of the old jiggle, and the loose bottom row
	 * must still lag its rest points at peak swing (the garment still moves, it is not glued).
	 *
	 * <p>The run uses no gravity and no air drag on purpose: this check isolates the stride-driven bounce (the
	 * bug). Gravity sags the hem onto the link network, which holds it ~0.02 off the 0.08-block spheres so the
	 * spheres are barely touched, and air drag damps the bounce itself; with the defaults of the other checks the
	 * old behaviour hardly jiggles at all in this setup and the metric would measure nothing. Here the steady-state
	 * jiggle drops to ~22% of the old; with gravity and drag on the old setup jiggles less to begin with and the
	 * relative damping still helps, but less dramatically. */
	static void walkingLegDoesNotJiggle() {
		float[] oldRun = runWalkingLeg(0f);
		float[] newRun = runWalkingLeg(10f); // the default
		float ratio = newRun[0] / oldRun[0];
		System.out.println("walking-leg jiggle: relativeDamping 0 = " + oldRun[0] + ", default 10 = " + newRun[0]
				+ " (" + Math.round(ratio * 100) + "% of old); steady-state (after the 0.5 s start-up): "
				+ oldRun[2] + " -> " + newRun[2] + " (" + Math.round(newRun[2] / oldRun[2] * 100)
				+ "% of old); bottom-row lag at peak swing " + newRun[1]);
		if (!(ratio <= 0.4f))
			throw new AssertionError("walking-leg: relative damping barely helped, new jiggle is "
					+ Math.round(ratio * 100) + "% of the old");
		if (!(newRun[1] > 0.01f))
			throw new AssertionError("walking-leg: bottom row glued to its rest points at peak swing (lag "
					+ newRun[1] + ")");
		ok("walking-leg-does-not-jiggle");
	}

	/** One 4 s walking-leg run; returns {mean jiggle over all frames, bottom-row lag at the first peak swing,
	 * mean jiggle over the steady-state frames only (from 0.5 s on)}. */
	static float[] runWalkingLeg(float relDamp) {
		SkinCloth c = new SkinCloth(4, 4, true); // 4x4 pixel box (a = 1/8 block), 12 pixels long (0.75 blocks)
		for (int i = 0; i < c.maxDist.length; i++) {
			int r = i / c.cols;
			float fr = (float) r / (c.rows - 1); // 0 at the hip, 1 at the ankle
			c.maxDist[i] = 0.02f + 0.06f * fr; // 0.02 at the top .. 0.08 at the bottom
			c.spring[i] = 45f - 35f * fr; // 45 at the top .. 10 at the bottom
		}
		c.relativeDamping = relDamp;
		c.snap();
		F f = new F();
		f.gs = 0f; // isolate the stride-driven bounce: see the check's javadoc
		f.drag = 0f;
		int frames = 240; // 4 s at 60 fps
		int n = c.x.length;
		double[] o2 = new double[n * 3], o1 = new double[n * 3]; // (p - rest) two and one frames ago
		double jiggleSum = 0;
		int jiggleCount = 0;
		double jiggleLate = 0;
		int jiggleLateCount = 0;
		float peakLag = 0f;
		int peakFrame = (int) Math.round(0.25 / DT); // t = 0.25 s: the first peak of the swing
		int lateFrame = 30; // from 0.5 s on: past the start-up transient of the snapped, suddenly-moving leg
		for (int frame = 0; frame < frames; frame++) {
			double t = frame * DT;
			double angle = 0.5 * Math.sin(2 * Math.PI * 1.0 * t);
			legRests(c, 0.9, 0.125, 0.25, angle);
			c.step(DT, f);
			assertFinite(c, "walking-leg");
			assertSphere(c, "walking-leg");
			assertOutsideBody(c, "walking-leg");
			int base = (c.rows - 1) * c.cols; // the loose bottom row
			for (int i = 0; i < n; i++) {
				double ox = c.x[i] - c.tx[i], oy = c.y[i] - c.ty[i], oz = c.z[i] - c.tz[i];
				if (frame == peakFrame && i >= base)
					peakLag = Math.max(peakLag, (float) Math.sqrt(ox * ox + oy * oy + oz * oz));
				int j = i * 3;
				if (frame >= 2) {
					// second difference over frames of (p - rest): the high-frequency motion relative to the body
					double ax = ox - 2 * o1[j] + o2[j];
					double ay = oy - 2 * o1[j + 1] + o2[j + 1];
					double az = oz - 2 * o1[j + 2] + o2[j + 2];
					double m2 = Math.sqrt(ax * ax + ay * ay + az * az);
					jiggleSum += m2;
					jiggleCount++;
					if (frame >= lateFrame) {
						jiggleLate += m2;
						jiggleLateCount++;
					}
				}
				o2[j] = o1[j];
				o2[j + 1] = o1[j + 1];
				o2[j + 2] = o1[j + 2];
				o1[j] = ox;
				o1[j + 1] = oy;
				o1[j + 2] = oz;
			}
		}
		return new float[] { (float) (jiggleSum / jiggleCount), peakLag, (float) (jiggleLate / jiggleLateCount) };
	}

	/** (8) 20,000 random steps (random dt 0..0.1, random box jumps up to 1 block, random springs 0..60, plus
	 * corrupted normals/distances/springs/forces and occasional teleports) never give NaN and never leave a point
	 * outside its sphere by more than 0.001. */
	static void fuzzNeverNaNsOrEscapes() {
		SkinCloth c = new SkinCloth(6, 5, true);
		Random rnd = new Random(20261214L);
		F f = new F();
		float[] out3 = new float[3];
		double bx = 0, by = 0, bz = 0; // the box's wandering centre
		for (int step = 0; step < 20000; step++) {
			// random box position: a slow random walk, kept near the origin so floats stay precise
			bx += (rnd.nextDouble() - 0.5) * 0.02;
			by += (rnd.nextDouble() - 0.5) * 0.02;
			bz += (rnd.nextDouble() - 0.5) * 0.02;
			double r = rnd.nextDouble();
			if (r < 0.02) { // a jump of up to 1 block (never trips the teleport guard)
				double ang = rnd.nextDouble() * 2 * Math.PI, mag = rnd.nextDouble();
				bx += Math.cos(ang) * mag;
				bz += Math.sin(ang) * mag;
				by += (rnd.nextDouble() - 0.5) * mag;
			} else if (r < 0.025) { // an occasional real teleport: the guard must snap
				bx += (rnd.nextDouble() < 0.5 ? -1 : 1) * (2.5 + rnd.nextDouble());
			}
			bx = Math.max(-5, Math.min(5, bx));
			by = Math.max(-5, Math.min(5, by));
			bz = Math.max(-5, Math.min(5, bz));
			ringRests(c, bx, by, bz, 0.35, 1.0, 0.1, 0);
			// random per-point settings
			for (int i = 0; i < c.maxDist.length; i++) {
				int row = i / c.cols;
				c.maxDist[i] = row == 0 ? 0f : new float[] { 0.02f, 0.08f, 0.15f, 0.3f }[rnd.nextInt(4)];
				c.spring[i] = rnd.nextFloat() * 60f;
			}
			if (rnd.nextDouble() < 0.03) // corrupt a few points
				for (int k = 0; k < 1 + rnd.nextInt(3); k++) {
					int i = rnd.nextInt(c.maxDist.length);
					c.maxDist[i] = new float[] { Float.NaN, -0.5f, 1e6f, Float.MAX_VALUE }[rnd.nextInt(4)];
					c.spring[i] = new float[] { Float.NaN, -10f, 100f, 1e9f }[rnd.nextInt(4)];
				}
			if (rnd.nextDouble() < 0.03) {
				int i = rnd.nextInt(c.maxDist.length);
				c.nx[i] = rnd.nextBoolean() ? Float.NaN : (float) (rnd.nextGaussian() * 3);
				c.ny[i] = Float.isNaN(c.nx[i]) ? Float.POSITIVE_INFINITY : (float) rnd.nextDouble();
				c.nz[i] = c.ny[i];
			}
			// random forces, occasionally garbage
			f.gs = rnd.nextDouble() < 0.01 ? Float.NaN : (float) (rnd.nextDouble() * 4 - 2);
			f.drag = rnd.nextDouble() < 0.01 ? Float.NaN : (rnd.nextDouble() < 0.05 ? 5f : (float) rnd.nextDouble() * 0.3f);
			f.wx = rnd.nextDouble() < 0.005 ? Float.POSITIVE_INFINITY : (float) (rnd.nextDouble() * 60 - 30);
			f.wy = (float) (rnd.nextDouble() * 60 - 30);
			f.wz = rnd.nextDouble() < 0.005 ? Float.NaN : (float) (rnd.nextDouble() * 60 - 30);
			float dt = rnd.nextDouble() < 0.02 ? 0f
					: (rnd.nextDouble() < 0.01 ? 0.2f : (float) rnd.nextDouble() * 0.1f);
			c.step(dt, f);
			assertFinite(c, "fuzz");
			assertSphereFuzz(c);
			if (step % 50 == 0) { // the normal query must not blow up either
				c.normal(rnd.nextInt(c.x.length), out3);
				if (!Float.isFinite(out3[0]) || !Float.isFinite(out3[1]) || !Float.isFinite(out3[2]))
					throw new AssertionError("fuzz: normal() returned non-finite values");
			}
		}
		ok("fuzz-never-nans-or-escapes");
	}

	/** Sphere check for the fuzz: the solver sanitizes maxDist in place (NaN/negative become 0 = glued), so the
	 * array holds the effective distance by the time we look. */
	static void assertSphereFuzz(SkinCloth c) {
		for (int i = 0; i < c.x.length; i++) {
			float dx = c.drawX[i] - c.tx[i], dy = c.drawY[i] - c.ty[i], dz = c.drawZ[i] - c.tz[i];
			float d2 = dx * dx + dy * dy + dz * dz;
			float md = c.maxDist[i];
			if (!(d2 <= (md + 0.001f) * (md + 0.001f)))
				throw new AssertionError("fuzz: point " + i + " escaped its sphere: " + Math.sqrt(d2) + " > " + md);
		}
	}

	/** (9) A teleport of 5 blocks between steps snaps the cloth onto its rest points. */
	static void teleportSnaps() {
		SkinCloth c = new SkinCloth(8, 3, true);
		ringRests(c, 0, 0, 0, 0.3, 1.2, 0.15, 0);
		fill(c, 0.1f, 5f);
		for (int i = 0; i < c.cols; i++) { // a glued waistband row, so the after-snap assertion has a teeth
			c.maxDist[i] = 0f;
			c.spring[i] = 0f;
		}
		c.snap();
		F f = new F();
		for (int i = 0; i < 10; i++) {
			ringRests(c, 0, 0, 0, 0.3, 1.2, 0.15, 0);
			c.step(DT, f);
		}
		// the wearer blinks 5 blocks away
		ringRests(c, 5, 0, 0, 0.3, 1.2, 0.15, 0);
		c.step(DT, f);
		for (int i = 0; i < c.x.length; i++) {
			float dx = c.x[i] - c.tx[i], dy = c.y[i] - c.ty[i], dz = c.z[i] - c.tz[i];
			float d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
			if (d > 1e-6f) throw new AssertionError("teleport: point " + i + " left " + d + " from its rest point");
			if (c.px[i] != c.x[i] || c.py[i] != c.y[i] || c.pz[i] != c.z[i])
				throw new AssertionError("teleport: point " + i + " kept a velocity after the snap");
		}
		// and the next normal step (rest points only 0.05 further) must run, not snap again: the guard compares
		// against the rest points of the LAST step
		ringRests(c, 5.05, 0, 0, 0.3, 1.2, 0.15, 0);
		c.step(DT, f);
		assertFinite(c, "teleport-after");
		for (int i = 0; i < c.cols; i++) { // the glued waistband still bounces its rest point exactly
			float dx = c.x[i] - c.tx[i], dy = c.y[i] - c.ty[i], dz = c.z[i] - c.tz[i];
			if (dx * dx + dy * dy + dz * dz > 1e-12f)
				throw new AssertionError("teleport-after: glued point " + i + " not on its rest point");
		}
		ok("teleport-snaps");
	}

	/** Bonus: normal() returns unit vectors oriented like the rest normals on a settled garment. */
	static void surfaceNormalSanity() {
		SkinCloth c = new SkinCloth(8, 4, true);
		ringRests(c, 0, 0, 0, 0.3, 1.2, 0.12, 0);
		fill(c, 0.05f, 12f);
		c.snap();
		F f = new F();
		f.drag = 0.05f;
		for (int i = 0; i < 120; i++) {
			ringRests(c, 0, 0, 0, 0.3, 1.2, 0.12, 0);
			c.step(DT, f);
		}
		float[] out3 = new float[3];
		for (int i = 0; i < c.x.length; i++) {
			c.normal(i, out3);
			float len = (float) Math.sqrt(out3[0] * out3[0] + out3[1] * out3[1] + out3[2] * out3[2]);
			if (Math.abs(len - 1f) > 0.01f) throw new AssertionError("normal: not unit at " + i + " (" + len + ")");
			float dot = out3[0] * c.nx[i] + out3[1] * c.ny[i] + out3[2] * c.nz[i];
			if (dot < 0.5f) throw new AssertionError("normal: points against the rest normal at " + i + " (" + dot
					+ ")");
		}
		ok("surface-normal-sanity");
	}
}