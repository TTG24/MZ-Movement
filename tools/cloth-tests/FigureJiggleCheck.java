import com.mzcod.tacticalmovement.client.cosmetics.physics.FigureJiggle;
import com.mzcod.tacticalmovement.client.cosmetics.physics.FigureJiggle.Part;

/**
 * Self-check for FigureJiggle. Package-less on purpose: run with the physics sources on the source path.
 * Every check throws on failure and prints "OK <name>" when it passes.
 */
public class FigureJiggleCheck {

	// Torso frame used by every test: R = +X, U = +Y, F = +Z, world in blocks.
	private static final float RX = 1, RY = 0, RZ = 0;
	private static final float UX = 0, UY = 1, UZ = 0;
	private static final float FX = 0, FY = 0, FZ = 1;

	// Jump profile: rise at 4 b/s until 0.3 s, brake to a stop over 0.15 s (the landing kick), then rest.
	private static final float JUMP_RISE_END = 0.3f;
	private static final float JUMP_BRAKE = 0.15f;
	private static final float JUMP_LAND = JUMP_RISE_END + JUMP_BRAKE;

	public static void main(String[] args) {
		restStaysZero();
		jumpOscillatesAndSettles();
		seatSettlesSoonerThanBust();
		boundsHoldUnderViolence();
		sidewaysRunGivesDx();
		walkingGivesGentleDy();
		teleportGivesNoKick();
		strengthZeroGivesNoMotion();
		randomNeverNaNs();
		frameRateIndependent();
		System.out.println("ALL " + 10 + " CHECKS PASSED");
	}

	// --- the jump: y(t) as described above ---

	private static float jumpY(float t) {
		if (t < JUMP_RISE_END) {
			return 4.0f * t;
		}
		float s = t - JUMP_RISE_END;
		if (s < JUMP_BRAKE) {
			return 1.2f + 4.0f * s - 2.0f * s * s / JUMP_BRAKE;
		}
		return 1.5f;
	}

	/** Runs the jump at the given fps; returns peak |dy| of BUST and SEAT during the kick, and settle times. */
	private static float[] runJump(FigureJiggle j, float fps, float tEnd) {
		float dt = 1.0f / fps;
		float peakBust = 0, peakSeat = 0;
		float settleBust = JUMP_LAND, settleSeat = JUMP_LAND;
		for (float t = 0; t < tEnd; t += dt) {
			j.update(dt, 0, jumpY(t), 0, RX, RY, RZ, UX, UY, UZ, FX, FY, FZ);
			float tAfter = t + dt;
			if (tAfter > JUMP_LAND) {
				float db = Math.abs(j.dy(Part.BUST));
				float ds = Math.abs(j.dy(Part.SEAT));
				if (db > peakBust) {
					peakBust = db;
				}
				if (ds > peakSeat) {
					peakSeat = ds;
				}
				if (db > 0.02f) {
					settleBust = tAfter;
				}
				if (ds > 0.02f) {
					settleSeat = tAfter;
				}
			}
		}
		return new float[] { peakBust, peakSeat, settleBust, settleSeat };
	}

	// --- checks ---

	private static void restStaysZero() {
		FigureJiggle j = new FigureJiggle();
		for (int i = 0; i < 120; i++) {
			j.update(1.0f / 60.0f, 3.0f, 70.0f, -2.0f, RX, RY, RZ, UX, UY, UZ, FX, FY, FZ);
			for (Part p : Part.values()) {
				expect(Math.abs(j.dx(p)) < 1e-6, "rest dx " + p);
				expect(Math.abs(j.dy(p)) < 1e-6, "rest dy " + p);
				expect(Math.abs(j.lift(p) - 1.0f) < 1e-6, "rest lift " + p);
			}
		}
		ok("restStaysZero");
	}

	private static void jumpOscillatesAndSettles() {
		FigureJiggle j = new FigureJiggle();
		float dt = 1.0f / 60.0f;
		float minDy = 0, maxAfter = 0;
		int crossings = 0;
		int lastSign = 0; // sign of the last sample far enough from zero to trust
		float settleBust = 0;
		float peakAfterKick = 0;
		for (float t = 0; t < 3.0f; t += dt) {
			j.update(dt, 0, jumpY(t), 0, RX, RY, RZ, UX, UY, UZ, FX, FY, FZ);
			float dy = j.dy(Part.BUST);
			if (t > JUMP_RISE_END - dt && t < JUMP_LAND + dt) {
				if (dy < minDy) {
					minDy = dy;
				}
			}
			if (t > JUMP_LAND && t < 1.2f) {
				if (dy > maxAfter) {
					maxAfter = dy;
				}
				if (Math.abs(dy) > peakAfterKick) {
					peakAfterKick = Math.abs(dy);
				}
			}
			// Count zero crossings, but only between samples far enough from zero to trust the sign: a sample
			// landing near zero must not break the chain.
			if (Math.abs(dy) > 0.003f) {
				int sign = dy < 0.0f ? -1 : 1;
				if (lastSign != 0 && sign != lastSign) {
					crossings++;
				}
				lastSign = sign;
			}
			if (t + dt > JUMP_LAND && Math.abs(dy) > 0.02f) {
				settleBust = t + dt;
			}
		}
		expect(minDy < -0.1f, "jump: bust should rise first (dy < -0.1), got " + minDy);
		expect(maxAfter > 0.05f, "jump: bust should overshoot back down (> 0.05), got " + maxAfter);
		expect(crossings >= 2, "jump: bust should oscillate (crossings " + crossings + ")");
		expect(peakAfterKick > 0.05f && peakAfterKick < 0.9f,
				"jump: bust peak dy after the kick in range, got " + peakAfterKick);
		expect(settleBust - JUMP_LAND < 1.5f, "jump: bust settles within 1.5 s, took " + (settleBust - JUMP_LAND));
		ok("jumpOscillatesAndSettles");
	}

	private static void seatSettlesSoonerThanBust() {
		FigureJiggle jb = new FigureJiggle();
		FigureJiggle js = new FigureJiggle();
		float dt = 1.0f / 60.0f;
		float settleBust = JUMP_LAND, settleSeat = JUMP_LAND;
		float peakBust = 0, peakSeat = 0;
		for (float t = 0; t < 3.0f; t += dt) {
			jb.update(dt, 0, jumpY(t), 0, RX, RY, RZ, UX, UY, UZ, FX, FY, FZ);
			js.update(dt, 0, jumpY(t), 0, RX, RY, RZ, UX, UY, UZ, FX, FY, FZ);
			if (t + dt > JUMP_LAND) {
				float db = Math.abs(jb.dy(Part.BUST));
				float ds = Math.abs(js.dy(Part.SEAT));
				if (db > peakBust) {
					peakBust = db;
				}
				if (ds > peakSeat) {
					peakSeat = ds;
				}
				if (db > 0.02f) {
					settleBust = t + dt;
				}
				if (ds > 0.02f) {
					settleSeat = t + dt;
				}
			}
		}
		expect(settleSeat < settleBust, "seat settles sooner: seat " + settleSeat + " bust " + settleBust);
		expect(peakSeat < peakBust, "seat peak smaller than bust: " + peakSeat + " vs " + peakBust);
		expect(settleBust - JUMP_LAND < 1.5f, "bust settles within 1.5 s");
		ok("seatSettlesSoonerThanBust");
	}

	private static void boundsHoldUnderViolence() {
		FigureJiggle j = new FigureJiggle();
		float dt = 1.0f / 60.0f;
		// Violent motion: 20 b/s jerks every frame (position oscillating at 10 Hz, velocity amplitude 20 b/s).
		float w = (float) (Math.PI * 2.0 * 10.0);
		for (int i = 0; i < 600; i++) {
			float t = i * dt;
			float x = (20.0f / w) * (float) Math.sin(w * t);
			float y = (20.0f / w) * (float) Math.sin(w * t * 1.3f + 1.0f);
			j.update(dt, x, y, 0, RX, RY, RZ, UX, UY, UZ, FX, FY, FZ);
			for (Part p : Part.values()) {
				expect(Math.abs(j.dx(p)) <= 0.6f + 1e-6f, "bounds dx " + p + " = " + j.dx(p));
				expect(Math.abs(j.dy(p)) <= 0.9f + 1e-6f, "bounds dy " + p + " = " + j.dy(p));
				float l = j.lift(p);
				expect(l >= 0.85f && l <= 1.15f, "bounds lift " + p + " = " + l);
			}
		}
		ok("boundsHoldUnderViolence");
	}

	private static void sidewaysRunGivesDx() {
		FigureJiggle j = new FigureJiggle();
		float dt = 1.0f / 60.0f;
		// Accelerate right at 8 b/s^2 for 0.5 s, cruise, brake over 0.5 s.
		float minX = 0, maxX = 0;
		for (int i = 0; i < 120; i++) {
			float t = i * dt;
			float x;
			if (t < 0.5f) {
				x = 4.0f * t * t;
			} else if (t < 1.0f) {
				x = 1.0f + 4.0f * (t - 0.5f);
			} else if (t < 1.5f) {
				float s = t - 1.0f;
				x = 3.0f + 4.0f * s - 4.0f * s * s;
			} else {
				x = 3.0f;
			}
			j.update(dt, x, 0, 0, RX, RY, RZ, UX, UY, UZ, FX, FY, FZ);
			if (t < 0.6f && j.dx(Part.BUST) < minX) {
				minX = j.dx(Part.BUST);
			}
			if (t > 1.0f && t < 1.6f && j.dx(Part.BUST) > maxX) {
				maxX = j.dx(Part.BUST);
			}
		}
		expect(minX < -0.02f, "run: dx should lag left while accelerating, got " + minX);
		expect(maxX > 0.02f, "run: dx should lag right while braking, got " + maxX);
		for (int i = 0; i < 120; i++) {
			j.update(dt, 3.0f, 0, 0, RX, RY, RZ, UX, UY, UZ, FX, FY, FZ);
		}
		expect(Math.abs(j.dx(Part.BUST)) < 0.01f, "run: dx returns to rest, got " + j.dx(Part.BUST));
		ok("sidewaysRunGivesDx");
	}

	private static void walkingGivesGentleDy() {
		FigureJiggle j = new FigureJiggle();
		float dt = 1.0f / 60.0f;
		float peak = 0;
		int crossings = 0;
		int lastSign = 0;
		for (float t = 0; t < 3.0f; t += dt) {
			float y = 0.06f * (float) Math.sin(Math.PI * 4.0 * t); // 2 Hz bob, 0.06 blocks
			j.update(dt, 0, y, 0, RX, RY, RZ, UX, UY, UZ, FX, FY, FZ);
			float dy = j.dy(Part.BUST);
			if (t > 0.5f) {
				if (Math.abs(dy) > peak) {
					peak = Math.abs(dy);
				}
				if (Math.abs(dy) > 0.003f) {
					int sign = dy < 0.0f ? -1 : 1;
					if (lastSign != 0 && sign != lastSign) {
						crossings++;
					}
					lastSign = sign;
				}
			}
		}
		expect(peak > 0.01f, "walk: some dy, got " + peak);
		expect(peak < 0.5f, "walk: dy gentle and well below the 0.9 limit, got " + peak);
		expect(crossings >= 6, "walk: periodic, crossings " + crossings);
		for (int i = 0; i < 120; i++) {
			j.update(dt, 0, 0, 0, RX, RY, RZ, UX, UY, UZ, FX, FY, FZ);
		}
		expect(Math.abs(j.dy(Part.BUST)) < 0.01f, "walk: dy decays after stopping, got " + j.dy(Part.BUST));
		ok("walkingGivesGentleDy");
	}

	private static void teleportGivesNoKick() {
		float dt = 1.0f / 60.0f;
		// Run the same jump twice: once clean, once with a 5-block teleport mid-rise. The teleport must only
		// change what is recorded, never kick the springs, so the two responses have to agree.
		FigureJiggle ref = new FigureJiggle();
		FigureJiggle tel = new FigureJiggle();
		float teleportAt = 0.15f;
		boolean jumped = false;
		float worst = 0, peakAfter = 0;
		for (float t = 0; t < 2.0f; t += dt) {
			float y = jumpY(t);
			ref.update(dt, 0, y, 0, RX, RY, RZ, UX, UY, UZ, FX, FY, FZ);
			boolean doTeleport = !jumped && t >= teleportAt;
			jumped = jumped || doTeleport;
			tel.update(dt, 0, doTeleport ? y + 5.0f : y, 0, RX, RY, RZ, UX, UY, UZ, FX, FY, FZ);
			if (jumped) {
				float diff = Math.abs(tel.dy(Part.BUST) - ref.dy(Part.BUST));
				if (diff > worst) {
					worst = diff;
				}
				float d = Math.abs(tel.dy(Part.BUST));
				if (d > peakAfter) {
					peakAfter = d;
				}
			}
		}
		expect(worst < 0.01f, "teleport: no kick, response deviates by " + worst);
		expect(peakAfter > 0.05f, "teleport: the jump still jiggles afterwards, peak " + peakAfter);
		expect(peakAfter < 0.6f, "teleport: no spike, peak " + peakAfter);
		// A still torso that teleports stays exactly at rest.
		FigureJiggle rest = new FigureJiggle();
		rest.update(dt, 0, 0, 0, RX, RY, RZ, UX, UY, UZ, FX, FY, FZ);
		rest.update(dt, 0, 5, 0, RX, RY, RZ, UX, UY, UZ, FX, FY, FZ);
		for (int i = 0; i < 60; i++) {
			rest.update(dt, 0, 5, 0, RX, RY, RZ, UX, UY, UZ, FX, FY, FZ);
			expect(Math.abs(rest.dy(Part.BUST)) < 1e-6f && Math.abs(rest.dx(Part.BUST)) < 1e-6f,
					"teleport at rest stays zero");
		}
		ok("teleportGivesNoKick");
	}

	private static void strengthZeroGivesNoMotion() {
		FigureJiggle j = new FigureJiggle();
		j.strength = 0.0f;
		float dt = 1.0f / 60.0f;
		for (float t = 0; t < 2.0f; t += dt) {
			j.update(dt, 0, jumpY(t), 0, RX, RY, RZ, UX, UY, UZ, FX, FY, FZ);
			for (Part p : Part.values()) {
				expect(j.dx(p) == 0.0f && j.dy(p) == 0.0f && j.lift(p) == 1.0f,
						"strength 0: no motion at all for " + p);
			}
		}
		ok("strengthZeroGivesNoMotion");
	}

	private static void randomNeverNaNs() {
		FigureJiggle j = new FigureJiggle();
		java.util.Random rnd = new java.util.Random(12345);
		float x = 0, y = 0, z = 0;
		for (int i = 0; i < 20000; i++) {
			// Random dt: zero, negative, huge, non-finite, and the usual suspects.
			float dt;
			int kind = rnd.nextInt(6);
			if (kind == 0) {
				dt = 0.0f;
			} else if (kind == 1) {
				dt = -0.01f;
			} else if (kind == 2) {
				dt = Float.NaN;
			} else if (kind == 3) {
				dt = 0.5f;
			} else {
				dt = 0.001f + rnd.nextFloat() * 0.119f;
			}
			// Random position: small steps, occasional >2-block teleports, occasional non-finite.
			float step = rnd.nextFloat() < 0.15f ? 3.0f : 0.1f;
			x += (rnd.nextFloat() - 0.5f) * 2.0f * step;
			y += (rnd.nextFloat() - 0.5f) * 2.0f * step;
			z += (rnd.nextFloat() - 0.5f) * 2.0f * step;
			float px = rnd.nextFloat() < 0.02f ? Float.NaN : x;
			float py = rnd.nextFloat() < 0.02f ? Float.NEGATIVE_INFINITY : y;
			float pz = z;
			float ux = rnd.nextFloat() < 0.02f ? Float.NaN : 0;
			j.update(dt, px, py, pz, RX, RY, RZ, ux, UY, UZ, FX, FY, FZ);
			for (Part p : Part.values()) {
				expect(Float.isFinite(j.dx(p)), "random: dx finite");
				expect(Float.isFinite(j.dy(p)), "random: dy finite");
				expect(Float.isFinite(j.lift(p)), "random: lift finite");
				expect(Math.abs(j.dx(p)) <= 0.6f + 1e-6f && Math.abs(j.dy(p)) <= 0.9f + 1e-6f,
						"random: bounds hold");
			}
			if (rnd.nextInt(5000) == 0) {
				j.reset();
			}
		}
		ok("randomNeverNaNs");
	}

	private static void frameRateIndependent() {
		float[] r30 = runJump(new FigureJiggle(), 30, 3.0f);
		float[] r60 = runJump(new FigureJiggle(), 60, 3.0f);
		float[] r144 = runJump(new FigureJiggle(), 144, 3.0f);
		float lo = Math.min(r30[0], Math.min(r60[0], r144[0]));
		float hi = Math.max(r30[0], Math.max(r60[0], r144[0]));
		expect(hi / lo < 1.15f, "frame rate: peak dy within 15% (30:" + r30[0] + " 60:" + r60[0] + " 144:" + r144[0]
				+ ")");
		// Settle times should also be close.
		expect(Math.abs(r30[2] - r144[2]) < 0.1f, "frame rate: settle times close (30:" + r30[2] + " 144:" + r144[2]
				+ ")");
		ok("frameRateIndependent");
	}

	// --- tiny harness ---

	private static void expect(boolean cond, String what) {
		if (!cond) {
			throw new AssertionError(what);
		}
	}

	private static void ok(String name) {
		System.out.println("OK " + name);
	}
}