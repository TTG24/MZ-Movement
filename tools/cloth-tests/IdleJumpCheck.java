import com.mzcod.tacticalmovement.client.cosmetics.physics.ClothSim;
import com.mzcod.tacticalmovement.client.cosmetics.physics.ClothWind;
import com.mzcod.tacticalmovement.client.cosmetics.physics.SkinCloth;

import java.util.Arrays;
import java.util.Random;

/**
 * Self-check for the "cloth jumps while idle" bug: ten minutes of standing still outdoors in calm weather, at about
 * 60 fps with realistic frame-time jitter (plus the occasional 1/30 s hitch), for a cloak (ClothSim from still pins)
 * and a garment tube (SkinCloth on a still box), with the world clock at day 0 and starting at 360000 s (a world
 * played for days). Each frame records the wind vector and the max point displacement since the previous frame; the
 * largest frame-to-frame changes are printed with their dt and substep count, so a kick that tracks the frame time
 * or repeats periodically is visible. Asserted over the steady state (after the first 60 s, which is the legitimate
 * settle from the reset pose): no point ever moves more than 0.004 blocks in a frame, no frame jumps more than 3x
 * its neighbours' speed (sustained weather and dt hitches stay near their neighbours; a solver kick stands alone),
 * the drawn cloth's speed (the solvers spend time as whole 1/120 s substeps from a carried budget and draw the
 * points carried forward to the frame's own moment, so what is drawn moves in real time) never changes by
 * more than 0.01 b/s from one frame to the next (a solver that misreads its carried velocity when the substep size
 * changes kicks the speed instantly, by far more), and the wind never changes faster than 1 b/s per second.
 * A fifth scenario runs a fire area with the clock at 0 and at 360000 s side by side: the wind may not depend on
 * the world clock's size or precision, so the two runs must agree every frame.
 */
public class IdleJumpCheck {
	/** Ten minutes at ~60 fps. */
	private static final int FRAMES = 36000;
	/** Stats and thresholds apply from this game time on: the first minute is the settle from the reset pose. */
	private static final double STEADY_FROM = 60.0;
	/** A point may never move more than this per frame in the steady state (4 mm: a calm flutter at 60 fps is a
	 * fraction of a mm per frame, 4 mm is a visible jolt). */
	private static final float MAX_FRAME_MOVE = 0.004f;
	/** A frame may not move a point at more than 3x the larger of its two neighbouring frames' physical speed
	 * (displacement per simulated second — a frame that ran more whole substeps moves proportionally more without
	 * being a jump — floored at the median speed, so a still frame next to a moving one is not flagged): smooth
	 * motion is sustained — a gust lifts the hem for half a second at a similar size every frame — while a solver
	 * kick or a noise step is a single frame far above its neighbours. */
	private static final float MEDIAN_MULTIPLIER = 3f;
	/** The cloth's physical speed (the displacement it just made, per second of SIMULATED time) may never change by
	 * more than this from one frame to the next: smooth motion holds its speed, while a solver that misreads its
	 * carried velocity when the substep size changes kicks the speed instantly. Simulated, not real, time: the
	 * fixed-step accumulator spends a frame as whole 1/120 s substeps, so the simulated time can sit a fraction of
	 * a substep under or over the real dt as its budget fills and drains — that wobble is the clock, not the cloth.
	 * Calibrated: the fixed-step solvers measure at most ~0.002 b/s frame to frame in calm weather, and the
	 * variable-substep code this replaced kicked by an order of magnitude more, so 0.01 catches a regression with
	 * room to spare. */
	private static final float MAX_SPEED_CHANGE = 0.01f;
	/** Calm wind eases over ~0.7 s and its gusts wander at a few tenths of a b/s per second at most, so a wind change
	 * faster than this per second is a step, not the weather: the cap is per second of the frame, so a longer frame is
	 * allowed a proportionally larger change. */
	private static final float MAX_WIND_RATE = 1.0f;
	/** Walking at 4.3 b/s, measured against the body: the cloth may flutter in the headwind, but its median move a
	 * frame stays small when it keeps up with the body. Measured: 1.8.38's solvers 0.019..0.027 (they fell a frame
	 * behind whenever a 120 fps frame ran no substep or the substep size swung), 1.8.39's at most 0.0034. */
	private static final float WALK_MEDIAN_MOVE = 0.006f;
	/** The worst single frame while walking (a 1/30 s hitch included): 1.8.38 0.05..0.21, 1.8.39 at most 0.028. */
	private static final float WALK_FRAME_MOVE = 0.04f;

	public static void main(String[] args) {
		attempt(() -> runCloak(0f, "cloak/day0"));
		attempt(() -> runCloak(360000f, "cloak/day4.2"));
		attempt(() -> runTube(0f, "tube/day0"));
		attempt(() -> runTube(360000f, "tube/day4.2"));
		attempt(() -> fireClockIndependence());
		// a 120 fps cap (the owner's setting): frame times a few percent either side of one 1/120 s substep
		fps = 120f;
		jitter = 0.12f;
		attempt(() -> runCloak(0f, "cloak/120fps"));
		attempt(() -> runTube(0f, "tube/120fps"));
		// walking at 120 and 60 fps: measured against the body, the cloth must bounce along without a frame-to-frame
		// jolt (a solver that skips a frame leaves the cloth a whole frame of walking behind)
		walk = 4.3f;
		attempt(() -> runCloak(0f, "cloak/walk120"));
		attempt(() -> runTube(0f, "tube/walk120"));
		fps = 60f;
		jitter = 0.5f;
		attempt(() -> runCloak(0f, "cloak/walk60"));
		attempt(() -> runTube(0f, "tube/walk60"));
		if (failures > 0) {
			System.out.println(failures + " SCENARIO(S) FAILED");
			System.exit(1);
		}
		System.out.println("IDLE JUMP CHECK PASSED");
	}

	private static int failures;

	/** Runs one scenario; a failed one is printed and counted, and the others still run. */
	private static void attempt(Runnable scenario) {
		try {
			scenario.run();
		} catch (AssertionError e) {
			failures++;
			System.out.println(e.getMessage());
		}
	}

	// ---------------------------------------------------------------- scenarios

	/** (a) The cloak: ClothSim(7, 10, 0.75, 1.1) hanging from still pins at y = 1.5, no collider, calm outdoors. */
	private static void runCloak(float tsOrigin, String tag) {
		ClothSim cloth = new ClothSim(7, 10, 0.75f, 1.1f);
		float[] ax = new float[7], ay = new float[7], az = new float[7];
		for (int c = 0; c < 7; c++) {
			ax[c] = -0.375f + c * 0.125f;
			ay[c] = 1.5f;
			az[c] = 0f;
		}
		cloth.reset(ax, ay, az, 0f, -1f, 0f);

		ClothWind wind = new ClothWind();
		ClothWind.Inputs in = new ClothWind.Inputs();
		in.outdoors = 1f; // calm outdoors: everything else 0

		Random rnd = new Random(20261214L);
		float[] prev = new float[cloth.x.length * 3];
		snapshot(cloth.drawX, cloth.drawY, cloth.drawZ, prev);
		float prevWx = 0f, prevWy = 0f, prevWz = 0f;
		float[] disp = new float[FRAMES];
		float[] fdt = new float[FRAMES];
		float[] windD = new float[FRAMES];
		float[] windX = new float[FRAMES];
		float[] windY = new float[FRAMES];
		float[] windZ = new float[FRAMES];
		float[] speed = new float[FRAMES];
		float[] speedD = new float[FRAMES];
		int[] subs = new int[FRAMES];
		float[] acc = { 0f }; // the solver's time budget, mirrored for the report
		double gameTime = 0;

		for (int f = 0; f < FRAMES; f++) {
			float dt = nextDt(rnd);
			gameTime += dt;
			wind.update(dt, clock(tsOrigin, gameTime), in);
			for (int c = 0; c < 7; c++)
				cloth.pin(c, ax[c] + (float) (walk * gameTime), ay[c], az[c]);
			cloth.step(dt, wind, null);
			subs[f] = consumeAcc(acc, dt);

			// measured against the body: a walking wearer carries the whole cloth along, which is not a jump
			disp[f] = maxMove(cloth.drawX, cloth.drawY, cloth.drawZ, prev, walk * dt);
			// speed of what is drawn: the drawn positions are carried to the frame's own moment, so real time
			speed[f] = disp[f] / Math.min(dt, 0.05f);
			speedD[f] = f > 0 ? Math.abs(speed[f] - speed[f - 1]) : 0f;
			fdt[f] = dt;
			windD[f] = delta(wind.windX(), prevWx, wind.windY(), prevWy, wind.windZ(), prevWz);
			windX[f] = wind.windX();
			windY[f] = wind.windY();
			windZ[f] = wind.windZ();
			prevWx = wind.windX();
			prevWy = wind.windY();
			prevWz = wind.windZ();
			snapshot(cloth.drawX, cloth.drawY, cloth.drawZ, prev);
		}
		report(tag, disp, fdt, subs, windD, windX, windY, windZ, speed, speedD);
	}

	/** (b) The garment tube: SkinCloth(12, 9, wrap) on a still box (8 px wide, 4 px deep, 12 px tall below y = 1.5),
	 * rest normals outward, maxDist growing 0 (glued waistband row) .. 0.08 and spring 45 .. 10 down the rows. */
	private static void runTube(float tsOrigin, String tag) {
		SkinCloth cloth = new SkinCloth(12, 9, true);
		tubeRests(cloth);
		for (int r = 0; r < cloth.rows; r++) {
			float fr = (float) r / (cloth.rows - 1);
			for (int c = 0; c < cloth.cols; c++) {
				int i = r * cloth.cols + c;
				cloth.maxDist[i] = 0.08f * fr; // row 0 glued, the hem loosest
				cloth.spring[i] = 45f - 35f * fr;
			}
		}
		cloth.snap();

		ClothWind wind = new ClothWind();
		ClothWind.Inputs in = new ClothWind.Inputs();
		in.outdoors = 1f;

		Random rnd = new Random(31337L);
		float[] prev = new float[cloth.x.length * 3];
		snapshot(cloth.drawX, cloth.drawY, cloth.drawZ, prev);
		float prevWx = 0f, prevWy = 0f, prevWz = 0f;
		float[] disp = new float[FRAMES];
		float[] fdt = new float[FRAMES];
		float[] windD = new float[FRAMES];
		float[] windX = new float[FRAMES];
		float[] windY = new float[FRAMES];
		float[] windZ = new float[FRAMES];
		float[] speed = new float[FRAMES];
		float[] speedD = new float[FRAMES];
		int[] subs = new int[FRAMES];
		float[] acc = { 0f }; // the solver's time budget, mirrored for the report
		double gameTime = 0;

		for (int f = 0; f < FRAMES; f++) {
			float dt = nextDt(rnd);
			gameTime += dt;
			wind.update(dt, clock(tsOrigin, gameTime), in);
			for (int i = 0; i < cloth.x.length; i++) // the body walks along +x
				cloth.tx[i] += walk * dt;
			cloth.step(dt, wind);
			subs[f] = consumeAcc(acc, dt);

			// measured against the body: a walking wearer carries the whole cloth along, which is not a jump
			disp[f] = maxMove(cloth.drawX, cloth.drawY, cloth.drawZ, prev, walk * dt);
			// speed of what is drawn: the drawn positions are carried to the frame's own moment, so real time
			speed[f] = disp[f] / Math.min(dt, 0.05f);
			speedD[f] = f > 0 ? Math.abs(speed[f] - speed[f - 1]) : 0f;
			fdt[f] = dt;
			windD[f] = delta(wind.windX(), prevWx, wind.windY(), prevWy, wind.windZ(), prevWz);
			windX[f] = wind.windX();
			windY[f] = wind.windY();
			windZ[f] = wind.windZ();
			prevWx = wind.windX();
			prevWy = wind.windY();
			prevWz = wind.windZ();
			snapshot(cloth.drawX, cloth.drawY, cloth.drawZ, prev);
		}
		report(tag, disp, fdt, subs, windD, windX, windY, windZ, speed, speedD);
	}

	/** (c) The world clock must not leak into the wind: the same idle run with a fire area, once with the clock at 0
	 * and once at 360000 s, must produce the same wind every frame. Before the fix the fire flicker sampled the raw
	 * clock (the noise froze or stair-stepped at a large float), so the two diverged by up to the flicker
	 * amplitude. */
	private static void fireClockIndependence() {
		Random rnd = new Random(777L);
		ClothWind a = new ClothWind();
		ClothWind b = new ClothWind();
		ClothWind.Inputs in = new ClothWind.Inputs();
		in.outdoors = 1f;
		in.fire = 6f;
		float maxDiff = 0f;
		double gameTime = 0;
		for (int f = 0; f < FRAMES; f++) {
			float dt = nextDt(rnd);
			gameTime += dt;
			float ts = clock(0, gameTime);
			a.update(dt, ts, in);
			b.update(dt, clock(360000, gameTime), in);
			maxDiff = Math.max(maxDiff, delta(a.windX(), b.windX(), a.windY(), b.windY(), a.windZ(), b.windZ()));
		}
		if (maxDiff > 1e-4f)
			throw new AssertionError("FAIL fire-at-large-clock: the wind depends on the world clock's size or "
					+ "precision; the day-0 and day-4.2 runs differ by up to " + maxDiff + " b/s in a frame");
		System.out.println("OK fire flicker no longer depends on the world clock (day0 vs day4.2 differ by "
				+ maxDiff + " b/s over 10 min)");
	}

	// ---------------------------------------------------------------- helpers

	/** The world clock the way a client hands it over: ticks of 1/20 s plus the partial tick, as a float. At a large
	 * origin consecutive frames can land on the same float (ulp 0.03125 s at 360000 s), which is the precision loss
	 * a long-played world really has. */
	private static float clock(float originSeconds, double gameTime) {
		return (float) ((long) (originSeconds * 20) + (long) (gameTime * 20)) / 20f;
	}

	/** Frame rate the scenarios run at, how much the frame times wobble around it (share, +-half each way) and how
	 * fast the wearer walks along +x (blocks per second). */
	private static float fps = 60f, jitter = 0.5f, walk = 0f;

	/** fps with jitter (at 60 fps +-25%: about 1/80..1/48 s) and ~0.7% of frames a 1/30 s hitch: the way real frame
	 * times fall. At a 120 fps cap the frames wobble a few percent around 1/120 s, which is the case that made the
	 * cloth jump before 1.8.39 (one 8.3 ms substep, then two 4.2 ms ones, then one...). */
	private static float nextDt(Random rnd) {
		if (rnd.nextFloat() < 0.007f)
			return 1f / 30f;
		return (1f / fps) * (1f + (rnd.nextFloat() - 0.5f) * jitter);
	}

	private static void snapshot(float[] x, float[] y, float[] z, float[] prev) {
		System.arraycopy(x, 0, prev, 0, x.length);
		System.arraycopy(y, 0, prev, x.length, y.length);
		System.arraycopy(z, 0, prev, x.length * 2, z.length);
	}

	/** The largest move of any point since prev, less the body's own move shiftX along x this frame. */
	private static float maxMove(float[] x, float[] y, float[] z, float[] prev, float shiftX) {
		float d2 = 0f;
		for (int i = 0; i < x.length; i++) {
			float dx = x[i] - prev[i] - shiftX;
			float dy = y[i] - prev[x.length + i];
			float dz = z[i] - prev[x.length * 2 + i];
			d2 = Math.max(d2, dx * dx + dy * dy + dz * dz);
		}
		return (float) Math.sqrt(d2);
	}

	private static float delta(float ax, float bx, float ay, float by, float az, float bz) {
		float dx = ax - bx, dy = ay - by, dz = az - bz;
		return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	/** Mirrors the solvers' time budget for the report only: whole 1/120 s substeps out of the carried budget, as
	 * step() spends them; returns how many this frame ran. */
	private static int consumeAcc(float[] acc, float dt) {
		acc[0] += Math.min(dt, 0.05f);
		int n = (int) (acc[0] / (1f / 120f));
		acc[0] = Math.max(0f, acc[0] - n * (1f / 120f));
		return n;
	}

	/** Rest points and outward normals of a still box cross-section: 8 px wide (half 0.25), 4 px deep (half 0.125),
	 * rows hanging from y = 1.5 down 12 px (0.75 blocks). */
	private static void tubeRests(SkinCloth c) {
		float hx = 0.25f, hz = 0.125f, yTop = 1.5f, h = 0.75f / (c.rows - 1);
		float per = 4f * (hx + hz);
		for (int r = 0; r < c.rows; r++)
			for (int col = 0; col < c.cols; col++) {
				float s = (float) col / c.cols * per; // distance around the perimeter
				float lx, lz, nx, nz;
				if (s < 2 * hx) {
					lx = hx; lz = -hz + s; nx = 1; nz = 0;
				} else if (s < 2 * hx + 2 * hz) {
					lz = hz; lx = hx - (s - 2 * hx); nx = 0; nz = 1;
				} else if (s < 4 * hx + 2 * hz) {
					lx = -hx; lz = hz - (s - 2 * hx - 2 * hz); nx = -1; nz = 0;
				} else {
					lz = -hz; lx = -hx + (s - 4 * hx - 2 * hz); nx = 0; nz = -1;
				}
				int i = r * c.cols + col;
				c.tx[i] = lx;
				c.ty[i] = yTop - r * h;
				c.tz[i] = lz;
				c.nx[i] = nx;
				c.ny[i] = 0f;
				c.nz[i] = nz;
			}
	}

	/** Prints the statistics and the ten largest frame-to-frame changes, then asserts the idle-still thresholds over
	 * the steady state (frames from STEADY_FROM s on; the first minute is the legitimate settle from the reset
	 * pose). */
	private static void report(String tag, float[] disp, float[] fdt, int[] subs, float[] windD, float[] windX,
			float[] windY, float[] windZ, float[] speed, float[] speedD) {
		int from = 0;
		double t = 0;
		for (int f = 0; f < FRAMES; f++) {
			t += fdt[f];
			if (t >= STEADY_FROM) {
				from = f;
				break;
			}
		}
		int n = FRAMES - from;
		float[] sorted = Arrays.copyOfRange(disp, from, FRAMES);
		Arrays.sort(sorted);
		float median = sorted[n / 2];
		float p99 = sorted[(int) (n * 0.99)];
		float mean = 0f;
		for (int f = from; f < FRAMES; f++)
			mean += disp[f];
		mean /= n;

		// the ten largest frames by displacement
		float[] worst = new float[10];
		int[] worstF = new int[10];
		Arrays.fill(worst, -1f);
		for (int f = from; f < FRAMES; f++) {
			for (int k = 0; k < 10; k++) {
				if (disp[f] > worst[k]) {
					for (int j = 9; j > k; j--) {
						worst[j] = worst[j - 1];
						worstF[j] = worstF[j - 1];
					}
					worst[k] = disp[f];
					worstF[k] = f;
					break;
				}
			}
		}
		float maxWindRate = 0f;
		int maxWindF = from;
		for (int f = from; f < FRAMES; f++) {
			float rate = windD[f] / fdt[f];
			if (rate > maxWindRate) {
				maxWindRate = rate;
				maxWindF = f;
			}
		}
		float maxSpeedD = 0f;
		int maxSpeedF = from;
		for (int f = from; f < FRAMES; f++) {
			if (speedD[f] > maxSpeedD) {
				maxSpeedD = speedD[f];
				maxSpeedF = f;
			}
		}
		// the largest single-frame jump in physical speed relative to its neighbours (floored at the median speed):
		// compared per simulated second, because a frame that ran more whole substeps moves proportionally more
		// without being a jump; sustained weather and dt hitches stay near their neighbours, a solver kick stands
		// alone far above them
		float[] ssorted = Arrays.copyOfRange(speed, from, FRAMES);
		Arrays.sort(ssorted);
		float medSpeed = ssorted[ssorted.length / 2];
		float worstRatio = 0f;
		int worstRatioF = from;
		for (int f = from + 1; f < FRAMES - 1; f++) {
			float nb = Math.max(Math.max(speed[f - 1], speed[f + 1]), medSpeed);
			float ratio = speed[f] / nb;
			if (ratio > worstRatio) {
				worstRatio = ratio;
				worstRatioF = f;
			}
		}
		System.out.println("--- " + tag + " ---");
		System.out.printf("frames %d..%d (steady from %.0f s): median %.6f  mean %.6f  p99 %.6f  max %.6f blocks/frame%n",
				from, FRAMES, STEADY_FROM, median, mean, p99, worst[0]);
		System.out.printf("speed: max frame-to-frame change %.6f b/s (frame %d, dt %.5f, substeps %d)%n", maxSpeedD,
				maxSpeedF, fdt[maxSpeedF], subs[maxSpeedF]);
		System.out.printf("wind: max change %.6f b/s per second (frame %d, dt %.5f)%n", maxWindRate, maxWindF,
				fdt[maxWindF]);
		System.out.printf("jump: worst frame %.2fx the larger of its two neighbours' speed (frame %d, dt %.5f, "
				+ "substeps %d)%n", worstRatio, worstRatioF, fdt[worstRatioF], subs[worstRatioF]);
		System.out.println("largest frame-to-frame point movements:");
		System.out.println("  frame      t(s)      dt       substeps   move(blocks)   speed(b/s)   wind(x, y, z)");
		for (int k = 0; k < 10; k++) {
			int f = worstF[k];
			double tt = 0;
			for (int i = from; i < f; i++)
				tt += fdt[i];
			System.out.printf("  %6d  %8.2f  %.5f  %3d      %.6f    %8.5f    (%.4f, %.4f, %.4f)%n", f, tt, fdt[f],
					subs[f], disp[f], speed[f], windX[f], windY[f], windZ[f]);
		}

		if (walk > 0f) { // walking: the cloth flutters in the headwind, so only the solver's own jolts are judged
			if (median > WALK_MEDIAN_MOVE)
				throw new AssertionError("FAIL " + tag + ": the cloth moved a median " + median + " blocks a frame against "
						+ "the walking body (cap " + WALK_MEDIAN_MOVE + "): it does not keep up with the body");
			if (worst[0] > WALK_FRAME_MOVE)
				throw new AssertionError("FAIL " + tag + ": a point moved " + worst[0] + " blocks against the walking body in "
						+ "one frame (cap " + WALK_FRAME_MOVE + "), at frame " + worstF[0] + " (dt " + fdt[worstF[0]] + ")");
			if (worstRatio > MEDIAN_MULTIPLIER)
				throw new AssertionError("FAIL " + tag + ": frame " + worstRatioF + " moved " + worstRatio
						+ "x its neighbours' speed while walking (a kick, not sustained motion)");
			System.out.println("OK " + tag + " bounces the walking body (median " + String.format("%.6f", median)
					+ ", max " + String.format("%.6f", worst[0]) + " blocks/frame against it, worst jump "
					+ String.format("%.2f", worstRatio) + "x)");
			return;
		}
		if (worst[0] > MAX_FRAME_MOVE)
			throw new AssertionError("FAIL " + tag + ": a point moved " + worst[0] + " blocks in one frame (cap "
					+ MAX_FRAME_MOVE + "), at frame " + worstF[0] + " (dt " + fdt[worstF[0]] + ")");
		if (worstRatio > MEDIAN_MULTIPLIER)
			throw new AssertionError("FAIL " + tag + ": frame " + worstRatioF + " moved at " + speed[worstRatioF]
					+ " b/s, more than " + MEDIAN_MULTIPLIER + "x its neighbours' " + speed[worstRatioF - 1] + "/"
					+ speed[worstRatioF + 1] + " b/s (a kick, not sustained motion)");
		if (maxSpeedD > MAX_SPEED_CHANGE)
			throw new AssertionError("FAIL " + tag + ": the cloth's speed changed " + maxSpeedD + " b/s between frames "
					+ (maxSpeedF - 1) + " and " + maxSpeedF + " (cap " + MAX_SPEED_CHANGE + ", dt " + fdt[maxSpeedF]
					+ "): the solver kicked its carried velocity");
		if (maxWindRate > MAX_WIND_RATE)
			throw new AssertionError("FAIL " + tag + ": the wind changed " + maxWindRate + " b/s per second at frame "
					+ maxWindF + " (cap " + MAX_WIND_RATE + ")");
		System.out.println("OK " + tag + " idle still (max " + String.format("%.6f", worst[0]) + " blocks/frame <= "
				+ String.format("%.6f", MAX_FRAME_MOVE) + ", worst jump " + String.format("%.2f", worstRatio) + "x, "
				+ "speed change <= " + String.format("%.6f", maxSpeedD) + ", wind <= " + String.format("%.6f",
				maxWindRate) + " b/s per s)");
	}
}