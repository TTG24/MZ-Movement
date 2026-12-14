package com.mzcod.tacticalmovement.client.cosmetics.physics;

/**
 * The weather the cloak feels. One instance per player; the caller updates it once per frame with {@link
 * #update(float, float, Inputs)} and the cloth solver then reads the result through the {@link ClothSim.Forces}
 * methods. Everything is eased over time, so a sudden change of area or weather pushes the cloth in gently instead of
 * yanking it. Pure Java: no Minecraft types, and no allocation inside update or the getters.
 */
public final class ClothWind implements ClothSim.Forces {

	// --- tuning, all in blocks per second unless said otherwise ---

	/** Base breeze on a clear calm day, when outdoors. */
	private static final float CALM_BREEZE = 0.6f;
	/** Extra breeze at full rain and at full thunder. */
	private static final float RAIN_BREEZE = 2.0f;
	private static final float THUNDER_BREEZE = 4.0f;
	/** Breeze each Ambience area point (0..10) adds. */
	private static final float SNOW_PER_POINT = 0.3f;
	private static final float DUST_PER_POINT = 0.5f;
	private static final float SAND_PER_POINT = 0.8f;
	private static final float MIST_PER_POINT = 0.1f;
	/** Ambience areas sit where the server wants weather, indoor arenas included, so they keep at least this share of
	 * their strength even when the sky is not open. */
	private static final float AREA_INDOORS_KEEP = 0.6f;
	/** Seconds of full rain to soak the cloth, and of calm dry air to dry it again. */
	private static final float RAIN_WET_SECONDS = 20f;
	private static final float DRY_SECONDS = 30f;
	/** Time constant of the easing: a change arrives over about a second. */
	private static final float SMOOTH_TAU = 0.7f;
	/** One update never advances the world further than this, so a lag spike or a bad clock cannot fling the cloth. */
	private static final float MAX_DT = 0.5f;
	/** How much of the player's own motion the wind echoes; see {@link Inputs#playerVX}. */
	private static final float APPARENT_WIND = 0f;

	private static final float TWO_PI = (float) (Math.PI * 2.0);
	// Offsets so the direction, gust and flicker noises do not march in lockstep.
	private static final float SEED_DIR = 17.31f;
	private static final float SEED_GUST = 91.70f;
	private static final float SEED_FLICKER = 5.13f;

	private float clock; // seconds of simulated time, advanced only by a sane dt
	private float dirPhase; // integrated, so a steadier storm direction never makes the angle jump
	private float gustPhase;
	private float flickerPhase; // integrated: sampling the world clock stair-stepped or froze once its float grew coarse
	private float storm; // eased 0..1: how stormy it is (sand, dust, thunder)
	private float submerged; // eased 0..1: 1 = fully under water
	private float wet; // 0..1
	private float drag = 0.02f; // eased fraction of velocity lost per solver step
	private float windX, windY, windZ; // eased wind, what Forces reports
	private float strength; // eased horizontal wind size, for debug and HUDs

	/**
	 * What the caller knows about the world at the player, filled in once per frame. Mutable and reused on purpose:
	 * update does no allocation, so the caller keeps one of these per player.
	 */
	public static final class Inputs {
		/** 0..1 rain level at the player (0 under a roof or in a dry biome). */
		public float rain;
		/** 0..1 thunder level. */
		public float thunder;
		/** The cloth is under water (the cloak's lower half is submerged). */
		public boolean inWater;
		/** Left water within the last few seconds; while true the cloth does not start drying yet. */
		public boolean wetRecently;
		/** Ambience areas the player stands in: 0 = none, 1..10 = density in tenths of 100%. */
		public float snow, dust, sand, water, mist, fire;
		/** 0..1 how open the sky is at the player (1 = sky visible, 0 = indoors or in a cave). */
		public float outdoors;
		/**
		 * The player's horizontal velocity, blocks/s. Not wind itself: the solver already sees the player's motion
		 * through the pinned shoulders, so this only echoes a small apparent wind here to keep the two from counting
		 * the same motion twice. Currently {@link #APPARENT_WIND} is 0, meaning it is left out entirely.
		 */
		public float playerVX, playerVZ;
	}

	/**
	 * Advances the wind by dt seconds. timeSeconds is the world/client clock and is kept for callers, but nothing is
	 * sampled from it any more: every phase is integrated from dt, so a clock that is large or coarse (a float at
	 * hundreds of thousands of seconds loses the sub-frame resolution) cannot make the wind step. Bad numbers in any
	 * field are clamped, so a nonsense input cannot poison the cloth.
	 */
	public void update(float dtRaw, float timeSeconds, Inputs in) {
		float dt = sane(dtRaw, 0f, MAX_DT);
		clock += dt;

		float rain = sane(in.rain, 0f, 1f);
		float thunder = sane(in.thunder, 0f, 1f);
		float outdoors = sane(in.outdoors, 0f, 1f);
		float snow = sane(in.snow, 0f, 10f);
		float dust = sane(in.dust, 0f, 10f);
		float sand = sane(in.sand, 0f, 10f);
		float waterArea = sane(in.water, 0f, 10f);
		float mist = sane(in.mist, 0f, 10f);
		float fire = sane(in.fire, 0f, 10f);

		// Wetness: water soaks at once, rain seeps in over ~20 s, air dries over ~30 s (fire areas dry faster).
		if (in.inWater) {
			wet = 1f;
		} else {
			float wetRate = (rain + waterArea * 0.1f) / RAIN_WET_SECONDS;
			if (wetRate > 0f) {
				wet = Math.min(1f, wet + wetRate * dt);
			} else if (!in.wetRecently) {
				wet = Math.max(0f, wet - dt * (1f + 0.2f * fire) / DRY_SECONDS);
			}
		}

		// Storminess eases over ~2 s and slows the wandering of the direction: sand and dust storms blow steadier.
		float stormTarget = clamp01((sand + dust) * 0.05f + thunder * 0.5f);
		storm += (stormTarget - storm) * alpha(dt, 2f);

		// Direction wanders on a smooth noise of an integrated phase, from a hash every client computes the same, so
		// all players see about the same weather. Changing the wander rate mid-flight cannot make the angle jump.
		dirPhase += dt * lerp(0.05f, 0.012f, storm);
		float dirAmp = lerp(1f, 0.55f, storm);
		float angle = TWO_PI * dirAmp * vnoise(dirPhase + SEED_DIR);

		// Gusts: smooth bursts, no random jumps; faster and stronger in storms, kept inside 0.4..1.8.
		gustPhase += dt * lerp(0.25f, 0.9f, storm);
		float gust = 1f + (vnoise(gustPhase + SEED_GUST) * 2f - 1f) * lerp(0.3f, 0.8f, storm);
		gust = clamp(gust, 0.4f, 1.8f);

		// Fire flicker: the same 7.3-per-second drift as before, but on a phase integrated from dt, not the raw clock.
		flickerPhase += dt * 7.3f;

		// Strength: weather follows the openness of the sky; Ambience areas keep at least 60% of themselves indoors.
		float weather = (CALM_BREEZE + RAIN_BREEZE * rain + THUNDER_BREEZE * thunder) * outdoors;
		float areas = (SNOW_PER_POINT * snow + DUST_PER_POINT * dust + SAND_PER_POINT * sand + MIST_PER_POINT * mist)
			* lerp(AREA_INDOORS_KEEP, 1f, outdoors);
		float target = (weather + areas) * gust * (1f - 0.5f * wet); // wet cloth is stiff to blow

		// Fire areas push an updraft (0.5..2 with density) with a flicker on top.
		float keep = lerp(AREA_INDOORS_KEEP, 1f, outdoors);
		float fireY = fire <= 0f ? 0f : (0.5f + (fire - 1f) * (1.5f / 9f)) * keep;
		fireY *= 1f + (vnoise(flickerPhase + SEED_FLICKER) - 0.5f) * 0.5f * fire * 0.1f;
		fireY *= 1f - 0.5f * wet;

		// Under water the wind is replaced by a slow drift and everything eases in over ~0.4 s.
		submerged += ((in.inWater ? 1f : 0f) - submerged) * alpha(dt, 0.4f);
		float tx = (float) Math.cos(angle) * target - in.playerVX * APPARENT_WIND;
		float tz = (float) Math.sin(angle) * target - in.playerVZ * APPARENT_WIND;
		float ty = fireY;
		if (submerged > 0f) {
			tx = lerp(tx, (float) Math.cos(angle) * 0.15f, submerged);
			tz = lerp(tz, (float) Math.sin(angle) * 0.15f, submerged);
			ty = lerp(ty, 0.03f, submerged);
		}

		float a = alpha(dt, SMOOTH_TAU);
		windX += (tx - windX) * a;
		windY += (ty - windY) * a;
		windZ += (tz - windZ) * a;

		// Drag eases on the same fast constant as the submerged blend, so the thick water drag arrives together with
		// the buoyant gravity; the mist effect is tiny, so the quicker constant is harmless in air.
		float targetDrag = lerp(0.02f + 0.001f * mist, 0.25f, submerged);
		drag += (targetDrag - drag) * alpha(dt, 0.4f);

		float mag = (float) Math.sqrt(windX * windX + windZ * windZ);
		strength += (mag - strength) * a;
	}

	@Override
	public float gravityScale() {
		return lerp(1f + 0.6f * wet, 0.25f, submerged); // wet cloth is heavier; under water it is buoyant
	}

	@Override
	public float drag() {
		return drag;
	}

	@Override
	public float windX() {
		return windX;
	}

	@Override
	public float windY() {
		return windY;
	}

	@Override
	public float windZ() {
		return windZ;
	}

	/** How strong the wind feels now, horizontal magnitude in blocks/s. For debug, HUDs and tests. */
	public float strength() {
		return strength;
	}

	/** 0 dry .. 1 soaked. For tinting the cloak or for debug. */
	public float wetness() {
		return wet;
	}

	private static float alpha(float dt, float tau) {
		return dt <= 0f ? 0f : 1f - (float) Math.exp(-dt / tau);
	}

	private static float lerp(float a, float b, float t) {
		return a + (b - a) * t;
	}

	private static float clamp(float v, float lo, float hi) {
		return v < lo ? lo : (v > hi ? hi : v);
	}

	private static float clamp01(float v) {
		return clamp(v, 0f, 1f);
	}

	/** v clamped into [lo, hi]; anything not a number becomes lo, so a bad clock or field cannot poison the cloth. */
	private static float sane(float v, float lo, float hi) {
		return Float.isFinite(v) ? clamp(v, lo, hi) : lo;
	}

	/** Smooth 1D value noise in 0..1, from a hash of integers: deterministic, so every client sees the same wind. */
	private static float vnoise(float x) {
		if (Float.isNaN(x) || x > 1e6f || x < -1e6f) {
			return 0.5f; // far outside the useful range: hold still rather than blow up
		}
		int i = (int) Math.floor(x);
		float f = x - (float) i; // exact while |x| < 2^24
		float u = f * f * (3f - 2f * f);
		return lerp(hash01(i), hash01(i + 1), u);
	}

	private static float hash01(int n) {
		n = (n << 13) ^ n;
		int m = n * (n * n * 15731 + 789221) + 1376312589;
		return (m & 0x7fffffff) * (1f / 2147483647f);
	}
}