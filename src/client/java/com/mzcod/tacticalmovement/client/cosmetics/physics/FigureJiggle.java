package com.mzcod.tacticalmovement.client.cosmetics.physics;

/**
 * The soft physics of the debug figure: each soft part (bust and seat) is a small damped spring in the torso's own
 * frame, driven by the torso's acceleration and by the walk stride fed in through {@link #stride(float, float)}, so
 * the parts lag when the body speeds up or lands and bob gently while walking, then spring back.
 * Gravity is deliberately not modelled: the rest shape already includes it, only motion is turned into jiggle. The
 * offsets given to {@code FigureShape} are in pixels: {@code dx} across the body along R, {@code dy} down the torso
 * along -U, and {@code lift} a height scale (1 = rest). Pure Java: no Minecraft types, no allocation inside update,
 * and never a NaN out (non-finite inputs are treated as 0).
 */
public final class FigureJiggle {

	/** The two soft parts of the figure. */
	public enum Part { BUST, SEAT }

	// --- spring tuning: offset'' = -k*offset - c*offset' + drive, with k = w*w and c = 2*zeta*w ---

	private static final float BUST_FREQ = 3.5f; // Hz, soft and bouncy: a few visible rebounds after a jump
	private static final float BUST_DAMP = 0.35f;
	private static final float SEAT_FREQ = 4.5f; // Hz, a touch stiffer so the seat settles sooner
	private static final float SEAT_DAMP = 0.40f; // a touch softer than it was (0.45): one more small rebound after a landing

	/** Spring acceleration (px/s^2) given per (block/s^2) of torso acceleration along that axis. */
	private static final float DRIVE = 8.0f;
	/** The seat's share of that drive on top (jumps and landings move it a bit more than the bust). */
	private static final float SEAT_DRIVE_GAIN = 1.3f;
	/** Per-axis clamp on the measured acceleration (blocks/s^2): one freak frame cannot wind the spring up. */
	private static final float ACC_CLAMP = 250.0f;
	/** Time constant of the acceleration smoothing, seconds: frame-time noise must not shake the parts. */
	private static final float ACC_TAU = 0.05f;
	/** A position jump larger than this in one call is a teleport: record it, do not kick the springs. */
	private static final float TELEPORT_SQ = 4.0f; // 2 blocks, squared

	// --- stride forcing: the walk phase drives footfall kicks and a side-to-side sway, so walking gently jiggles
	// the parts even though the torso position barely moves (the model's walk is mostly the limbs) ---

	/** Vanilla swings the legs as sin(phase * 0.6662); one leg cycle is the phase advancing by 2*pi/0.6662. */
	private static final float LEG_SWING = 0.6662f;
	/** Mean of |sin| over a period: the footfall pulse is |sin(LEG_SWING*phase)| minus this, so it has no DC. */
	private static final float ABS_SIN_MEAN = 2.0f / (float) Math.PI;
	/**
	 * Drive amplitudes (px/s^2) at speed 1 for a normal walk rate (~15 phase units per second, one leg cycle per
	 * ~0.63 s). Chosen so the damped springs settle near bust dy +-0.35, seat dy +-0.2, seat dx +-0.25 and
	 * bust dx +-0.08 px; the response falls off away from that rate, like a real walk bob would.
	 */
	private static final float BUST_FOOT_A = 263.0f;
	private static final float SEAT_FOOT_A = 410.0f; // was 305: a bit more bounce at each footfall
	private static final float SEAT_SWAY_A = 232.0f; // was 186: a bit more side to side
	private static final float BUST_SWAY_A = 33.0f;
	/** A frame's phase jump beyond this counts as this much: a pause, resume or wrapped counter must not spike. */
	private static final float MAX_DPHI = 2.0f;

	// --- soft output bounds; the accessors ease towards these with tanh, never a hard clip that would stick ---

	private static final float DX_MAX = 0.6f;
	private static final float DY_MAX = 0.9f;

	// --- shake forcing (ShakeAnim's beat): the hips pop up and drop at the beat, so the seat is driven by the hips'
	// own acceleration at that phase (lagging down as they pop up, flung up as they stop at the bottom), plus the
	// sideways circle; the springs turn it into the bounce. Amplitudes in px/s^2 at full weight. ---

	/** Seat drive down the torso at the beat (fundamental) and its second harmonic (the snap of the pop). */
	private static final float SHAKE_SEAT_Y = 750.0f;
	private static final float SHAKE_SEAT_Y2 = 380.0f;
	/** Seat drive across the body from the hips' side to side circle. */
	private static final float SHAKE_SEAT_X = 320.0f;
	/** The bust's share of the shake drive. */
	private static final float SHAKE_BUST = 0.25f;

	// --- squirt forcing (SquirtAnim's orgasm): the hips spasm at spasmRate and thrust along the body, so the bust
	// gets the fundamental plus its second harmonic and a side shake, and the seat the fundamental: hard bounce
	private static final float SQUIRT_BUST_Y = 900.0f;
	private static final float SQUIRT_BUST_Y2 = 420.0f;
	private static final float SQUIRT_BUST_X = 380.0f;
	private static final float SQUIRT_SEAT_Y = 420.0f;
	private static final float SQUIRT_RATE = 2.1f; // rad per tick, SquirtAnim.spasmRate's default
	/** Set by SquirtAnim each client tick: the blend weight times the orgasm envelope (0 outside the window), and
	 * the timeline phase in ticks; negative weight = no squirt this frame. */
	public static float squirtWeight = -1.0f;
	public static float squirtTick = -1.0f;
	/** How much further the soft bounds reach at full shake weight (1 + this): the bounce can swing wider. */
	private static final float SHAKE_REACH = 0.6f;
	// lift = 1 - 0.125*t - 0.025*t*t with t = tanh(dy/DY_MAX) in (-1, 1): pushed fully down (t -> 1) flattens to
	// 0.85, fully risen (t -> -1) lifts to 1.10, and the whole range stays inside the 0.85..1.15 bound.

	private static final float MAX_DT = 0.05f; // a lag spike advances at most this much
	private static final float SUB_DT = 1.0f / 240.0f; // largest spring substep, seconds

	private float bustX, bustY, bustVX, bustVY; // spring state, pixels and pixels/s
	private float seatX, seatY, seatVX, seatVY;

	private float lastX, lastY, lastZ; // last recorded torso position, world blocks
	private float velX, velY, velZ; // velocity estimate from the last position delta
	private float accX, accY, accZ; // smoothed acceleration estimate, world axes
	private float lastDt = 1.0f / 60.0f; // dt of the previous call, for the acceleration difference
	private boolean haveLast; // we have a position to difference against
	private boolean justRecorded; // the previous call only recorded (first call or teleport)

	private float stridePhase; // latest walk phase handed in by stride(), the radians-ish leg counter
	private float stridePrev; // the phase at the previous update, so this frame's advance is known
	private float strideSpeed; // walk animation speed 0..1; 0 applies no stride forcing at all

	private float shakeW; // the shake pose's weight 0..1; 0 applies no shake forcing
	private float squirtPrev;
	private float shakePhase, shakePrev; // the beat's phase (radians) now and at the previous update
	private float shakeSide = 1.0f; // -1 for a mirror image (the side to side circle mirrored)

	/** Scales all responses; 0 = no physics. */
	public float strength = 1.0f;

	/**
	 * Feed this frame's walk animation state; call every frame BEFORE update(). phase is the walk animation
	 * position (vanilla swings the legs as sin(phase * 0.6662), so one leg cycle is the phase advancing by
	 * 2*pi/0.6662) and speed is the walk animation speed 0..1 (0 standing, ~1 sprinting). The stride adds a
	 * footfall kick (twice per leg cycle) and a sideways sway (alternating with each step) to the springs, so
	 * walking gently jiggles the parts even though the torso position barely moves. Non-finite phase or speed is
	 * treated as 0, speed is clamped to 0..1, and speed 0 applies no stride forcing at all.
	 */
	public void stride(float phase, float speed) {
		stridePhase = fin(phase);
		float s = fin(speed);
		strideSpeed = s < 0.0f ? 0.0f : (s > 1.0f ? 1.0f : s);
	}

	/**
	 * Feed this frame's shake beat (ShakeAnim); call every frame BEFORE update(). weight is the shake pose's blend
	 * weight 0..1 (0: none, the springs as usual), phase the beat's phase in radians (the hips at the top of the pop
	 * at pi/2), side -1 for a mirror image.
	 */
	public void shake(float weight, float phase, float side) {
		float w = fin(weight);
		float ph = fin(phase);
		if (shakeW <= 0.0f || Math.abs(ph - shakePhase) > 2.0f) {
			shakePrev = ph; // starting, or the phase jumped: no sweep across the gap
		}
		shakeW = w < 0.0f ? 0.0f : (w > 1.0f ? 1.0f : w);
		shakePhase = ph;
		shakeSide = side < 0.0f ? -1.0f : 1.0f;
	}

	/**
	 * Advance the springs by dt seconds. px/py/pz is the torso reference point in world blocks; R, U, F are the torso
	 * frame axes (right, up, forward) in world space. dt is clamped to 0.05 and split into substeps of at most 1/240;
	 * dt <= 0 or non-finite does nothing. The first call, and any call after a jump of more than 2 blocks, only
	 * records the state so a teleport never kicks the springs.
	 */
	public void update(float dt, float px, float py, float pz, float rx, float ry, float rz, float ux, float uy,
			float uz, float fx, float fy, float fz) {
		if (!Float.isFinite(dt) || dt <= 0.0f) {
			return;
		}
		if (dt > MAX_DT) {
			dt = MAX_DT;
		}

		float pxv = fin(px), pyv = fin(py), pzv = fin(pz);
		float rxv = fin(rx), ryv = fin(ry), rzv = fin(rz);
		float uxv = fin(ux), uyv = fin(uy), uzv = fin(uz);
		// F is not needed: the drive lies in the R-U plane, and ignoring F keeps the physics well behaved even if the
		// caller hands in a frame that is not perfectly orthonormal.

		// First call or teleport: record only, no kick.
		float jx = pxv - lastX, jy = pyv - lastY, jz = pzv - lastZ;
		if (!haveLast || jx * jx + jy * jy + jz * jz > TELEPORT_SQ) {
			lastX = pxv;
			lastY = pyv;
			lastZ = pzv;
			velX = velY = velZ = 0.0f;
			accX = accY = accZ = 0.0f;
			haveLast = true;
			justRecorded = true;
			lastDt = dt;
			return;
		}

		// Acceleration of the torso this frame: difference of the velocity estimates, world axes.
		float vNowX = (pxv - lastX) / dt;
		float vNowY = (pyv - lastY) / dt;
		float vNowZ = (pzv - lastZ) / dt;
		float aX = 0.0f, aY = 0.0f, aZ = 0.0f;
		if (!justRecorded && lastDt > 0.0f) {
			aX = clampAcc((vNowX - velX) / lastDt);
			aY = clampAcc((vNowY - velY) / lastDt);
			aZ = clampAcc((vNowZ - velZ) / lastDt);
		}

		lastX = pxv;
		lastY = pyv;
		lastZ = pzv;
		velX = vNowX;
		velY = vNowY;
		velZ = vNowZ;
		lastDt = dt;
		justRecorded = false;

		// Integrate in substeps so a low frame rate cannot change the feel of a bounce.
		int steps = (int) Math.ceil(dt / SUB_DT);
		float h = dt / steps;
		// EMA towards this frame's acceleration, converged by elapsed time so the smoothing itself is frame-rate
		// independent.
		float alpha = 1.0f - (float) Math.exp(-h / ACC_TAU);
		float s = fin(strength) * DRIVE;
		float bustK = omega(BUST_FREQ) * omega(BUST_FREQ);
		float bustC = 2.0f * BUST_DAMP * omega(BUST_FREQ);
		float seatK = omega(SEAT_FREQ) * omega(SEAT_FREQ);
		float seatC = 2.0f * SEAT_DAMP * omega(SEAT_FREQ);

		// Stride forcing for this frame: how far the walk phase advanced since the previous update, spread over
		// the substeps so the kicks land at the same body time at any frame rate. A teleport frame returned above
		// without touching this, so its advance simply folds into the next frame (capped).
		float dPhi = stridePhase - stridePrev;
		if (dPhi > MAX_DPHI) {
			dPhi = MAX_DPHI;
		} else if (dPhi < -MAX_DPHI) {
			dPhi = -MAX_DPHI;
		}
		float phi0 = stridePrev;
		stridePrev = stridePhase;
		// Speed 0 (standing) or a phase that did not advance: no stride forcing at all, perfectly calm.
		boolean strideOn = strideSpeed > 0.0f && dPhi != 0.0f;
		float strideScale = fin(strength) * strideSpeed;
		// the shake beat, swept across the substeps the same way
		float tw0 = shakePrev, dTw = shakePhase - shakePrev;
		shakePrev = shakePhase;
		boolean shakeOn = shakeW > 0.0f;
		float shakeScale = fin(strength) * shakeW;
		// the squirt's spasm sweep: ticks advanced since the last update, clamped so a freeze or a jump does not
		// sweep the sine across a whole cycle in one frame
		float sqNow = squirtTick;
		float dSq = sqNow - squirtPrev;
		squirtPrev = sqNow;
		if (Math.abs(dSq) > 40.0f) {
			dSq = 0.0f;
		}
		boolean squirtOn = squirtWeight > 0.0f;
		float squirtScale = fin(strength) * (squirtWeight < 0.0f ? 0.0f : (squirtWeight > 1.0f ? 1.0f : squirtWeight));
		float sq0 = squirtPrev - dSq;

		for (int i = 0; i < steps; i++) {
			accX += (aX - accX) * alpha;
			accY += (aY - accY) * alpha;
			accZ += (aZ - accZ) * alpha;
			// Project onto the torso frame. dy runs along -U, so a torso accelerating up (+U) drives dy positive
			// (the part lags down); dx runs along +R, so accelerating right drives dx negative (lag left).
			float aU = (accX * uxv + accY * uyv + accZ * uzv) * s;
			float aR = (accX * rxv + accY * ryv + accZ * rzv) * s;
			float driveY = aU;
			float driveX = -aR;
			float bustDriveY = driveY;
			float bustDriveX = driveX;
			float seatDriveY = driveY * SEAT_DRIVE_GAIN;
			float seatDriveX = driveX * SEAT_DRIVE_GAIN;

			if (strideOn) {
				// Phase at the middle of this substep. The leg swing sine both is the sway (it alternates sign
				// once per leg cycle, i.e. with each step) and, rectified and mean-removed, becomes the footfall
				// pulse: a downward kick at every footfall, a gentler pull between them, and no static droop. The
				// springs turn these forces into the motion, so the jiggle stays springy rather than a scripted sine.
				float phi = phi0 + dPhi * ((i + 0.5f) / steps);
				float leg = (float) Math.sin(LEG_SWING * phi);
				float pulse = Math.abs(leg) - ABS_SIN_MEAN;
				bustDriveY += strideScale * BUST_FOOT_A * pulse;
				seatDriveY += strideScale * SEAT_FOOT_A * pulse;
				bustDriveX += strideScale * BUST_SWAY_A * leg;
				seatDriveX += strideScale * SEAT_SWAY_A * leg;
			}
			if (shakeOn) {
				// the hips' height goes as sin + snap sin2 and their side shift as cos: the part lags against their
				// acceleration, so it is driven along those same curves (down as the hips pop up, across against the circle)
				float ph = tw0 + dTw * ((i + 0.5f) / steps);
				float y = SHAKE_SEAT_Y * (float) Math.sin(ph) + SHAKE_SEAT_Y2 * (float) Math.sin(2.0f * ph);
				float x = -SHAKE_SEAT_X * (float) Math.cos(ph) * shakeSide;
				seatDriveY += shakeScale * y;
				seatDriveX += shakeScale * x;
				bustDriveY += shakeScale * SHAKE_BUST * y;
				bustDriveX += shakeScale * SHAKE_BUST * x;
			}
			if (squirtOn) {
				float ph = sq0 + dSq * ((i + 0.5f) / steps);
				float y = SQUIRT_BUST_Y * (float) Math.sin(ph * SQUIRT_RATE)
					+ SQUIRT_BUST_Y2 * (float) Math.sin(2.0f * ph * SQUIRT_RATE);
				float x = SQUIRT_BUST_X * (float) Math.cos(ph * SQUIRT_RATE * 0.5f);
				bustDriveY += squirtScale * y;
				bustDriveX += squirtScale * x;
				seatDriveY += squirtScale * (SQUIRT_SEAT_Y / SQUIRT_BUST_Y) * y;
			}

			bustVX += (-bustK * bustX - bustC * bustVX + bustDriveX) * h;
			bustVY += (-bustK * bustY - bustC * bustVY + bustDriveY) * h;
			bustX += bustVX * h;
			bustY += bustVY * h;

			seatVX += (-seatK * seatX - seatC * seatVX + seatDriveX) * h;
			seatVY += (-seatK * seatY - seatC * seatVY + seatDriveY) * h;
			seatX += seatVX * h;
			seatY += seatVY * h;

			// A NaN anywhere would poison every later frame; drop the part back to rest instead.
			if (!Float.isFinite(bustX) || !Float.isFinite(bustY) || !Float.isFinite(bustVX) || !Float.isFinite(bustVY)) {
				bustX = bustY = bustVX = bustVY = 0.0f;
			}
			if (!Float.isFinite(seatX) || !Float.isFinite(seatY) || !Float.isFinite(seatVX) || !Float.isFinite(seatVY)) {
				seatX = seatY = seatVX = seatVY = 0.0f;
			}
		}
	}

	/** Current offset across the body along R, pixels, soft-limited to +-0.6. */
	public float dx(Part p) {
		float x = p == Part.BUST ? bustX : seatX;
		float max = DX_MAX * reach();
		return max * (float) Math.tanh(x / max);
	}

	/** How far the soft bounds reach (1 at rest, wider while shakeing). */
	private float reach() {
		return 1.0f + SHAKE_REACH * shakeW;
	}

	/** Current offset down the torso along -U, pixels, soft-limited to +-0.9. */
	public float dy(Part p) {
		float y = p == Part.BUST ? bustY : seatY;
		float max = DY_MAX * reach();
		return max * (float) Math.tanh(y / max);
	}

	/** Height scale of the part: 1 = rest, flattened towards 0.85 when pushed down, lifted towards 1.1 when risen. */
	public float lift(Part p) {
		float y = p == Part.BUST ? bustY : seatY;
		float t = (float) Math.tanh(y / DY_MAX);
		return 1.0f - 0.125f * t - 0.025f * t * t;
	}

	/** Back to rest, no velocity, no stride; the next update only records. */
	public void reset() {
		bustX = bustY = bustVX = bustVY = 0.0f;
		seatX = seatY = seatVX = seatVY = 0.0f;
		velX = velY = velZ = 0.0f;
		accX = accY = accZ = 0.0f;
		stridePhase = 0.0f;
		stridePrev = 0.0f;
		strideSpeed = 0.0f;
		shakeW = 0.0f;
		shakePhase = shakePrev = 0.0f;
		haveLast = false;
		justRecorded = false;
	}

	private static float omega(float freqHz) {
		return (float) (Math.PI * 2.0) * freqHz;
	}

	private static float fin(float v) {
		return Float.isFinite(v) ? v : 0.0f;
	}

	private static float clampAcc(float a) {
		if (a > ACC_CLAMP) {
			return ACC_CLAMP;
		}
		return a < -ACC_CLAMP ? -ACC_CLAMP : a;
	}
}