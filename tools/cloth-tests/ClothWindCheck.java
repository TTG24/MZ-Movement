import com.mzcod.tacticalmovement.client.cosmetics.physics.ClothWind;

/**
 * Self-check for ClothWind: plain assertions that throw, one "OK name" line per passing check. Run it with
 *   javac -d /tmp/clothcheck-clothwind src/.../physics/ClothWind.java tools/cloth-tests/stub-wind/ClothSim.java
 *       tools/cloth-tests/ClothWindCheck.java
 *   java -cp /tmp/clothcheck-clothwind ClothWindCheck
 */
public class ClothWindCheck {
	private static final float DT = 1f / 60f;
	private static int passed = 0;

	public static void main(String[] args) {
		indoorsNoAreasIsStill();
		calmOutdoorsIsABreeze();
		stormsBeatCalm();
		sandstormIsStrongestAndSteadier();
		framesAreSmooth();
		waterWetsAndAirDries();
		fireBlowsUp();
		nothingIsNaN();
		System.out.println("ALL " + passed + " CHECKS PASSED");
	}

	// 1: indoors with no Ambience areas, the wind is ~0 and nothing else moves.
	private static void indoorsNoAreasIsStill() {
		ClothWind w = new ClothWind();
		ClothWind.Inputs in = new ClothWind.Inputs();
		in.outdoors = 0f;
		for (int i = 0; i < 60 * 60; i++) {
			w.update(DT, i * DT, in);
		}
		assertTrue(Math.abs(w.windX()) < 1e-3f && Math.abs(w.windY()) < 1e-3f && Math.abs(w.windZ()) < 1e-3f,
			"indoor wind should be ~0, got " + w.windX() + "," + w.windY() + "," + w.windZ());
		assertTrue(w.strength() < 1e-3f, "indoor strength should be ~0, got " + w.strength());
		assertTrue(w.wetness() == 0f, "dry indoors stays dry, got " + w.wetness());
		assertTrue(Math.abs(w.gravityScale() - 1f) < 1e-6f, "dry air gravity is normal, got " + w.gravityScale());
		assertTrue(Math.abs(w.drag() - 0.02f) < 1e-4f, "air drag is ~0.02, got " + w.drag());
		ok("indoors with no areas the wind is ~0");
	}

	// 2: outdoors on a calm day the breeze averages 0.3..1.2 blocks/s and never leaves a sane band.
	private static void calmOutdoorsIsABreeze() {
		ClothWind w = new ClothWind();
		ClothWind.Inputs in = new ClothWind.Inputs();
		in.outdoors = 1f;
		float sum = 0f;
		int n = 0;
		float min = Float.MAX_VALUE, max = 0f;
		for (int i = 0; i < 60 * 60; i++) {
			w.update(DT, i * DT, in);
			if (i >= 10 * 60) {
				min = Math.min(min, w.strength());
				max = Math.max(max, w.strength());
			}
			if (i >= 30 * 60) {
				sum += w.strength();
				n++;
			}
		}
		float avg = sum / n;
		assertTrue(avg >= 0.3f && avg <= 1.2f, "calm breeze average out of 0.3..1.2: " + avg);
		assertTrue(min > 0.1f && max < 1.3f, "calm breeze swing out of range: " + min + ".." + max);
		ok("outdoors calm gives a breeze around 0.3-1.2 b/s (avg " + round(avg) + ")");
	}

	// 3: rain + thunder is clearly stronger than a calm day on a 60 s average.
	private static void stormsBeatCalm() {
		ClothWind.Inputs calm = new ClothWind.Inputs();
		calm.outdoors = 1f;
		ClothWind.Inputs storm = new ClothWind.Inputs();
		storm.outdoors = 1f;
		storm.rain = 1f;
		storm.thunder = 1f;
		float calmAvg = avgStrength(calm, 60f, 30f);
		float stormAvg = avgStrength(storm, 60f, 30f);
		assertTrue(stormAvg > calmAvg * 3f, "storm " + stormAvg + " not > 3x calm " + calmAvg);
		ok("rain+thunder stronger than calm on 60 s average (" + round(calmAvg) + " vs " + round(stormAvg) + ")");
	}

	// 4: a density-10 sandstorm is the strongest area wind and its direction wanders less than calm air;
	//    the same storm indoors keeps about 60% of its strength.
	private static void sandstormIsStrongestAndSteadier() {
		ClothWind.Inputs sand = new ClothWind.Inputs();
		sand.outdoors = 1f;
		sand.sand = 10f;
		ClothWind.Inputs sandIn = new ClothWind.Inputs();
		sandIn.outdoors = 0f;
		sandIn.sand = 10f;
		ClothWind.Inputs rainThunder = new ClothWind.Inputs();
		rainThunder.outdoors = 1f;
		rainThunder.rain = 1f;
		rainThunder.thunder = 1f;
		ClothWind.Inputs snow = new ClothWind.Inputs();
		snow.outdoors = 1f;
		snow.snow = 10f;
		ClothWind.Inputs dust = new ClothWind.Inputs();
		dust.outdoors = 1f;
		dust.dust = 10f;
		ClothWind.Inputs calm = new ClothWind.Inputs();
		calm.outdoors = 1f;

		float sandAvg = avgStrength(sand, 60f, 30f);
		assertTrue(sandAvg > avgStrength(sandIn, 60f, 30f), "sandstorm should not be weaker indoors");
		assertTrue(sandAvg > avgStrength(rainThunder, 60f, 30f), "sand should beat rain+thunder");
		assertTrue(sandAvg > avgStrength(snow, 60f, 30f), "sand should beat snow");
		assertTrue(sandAvg > avgStrength(dust, 60f, 30f), "sand should beat dust");
		assertTrue(sandAvg > avgStrength(calm, 60f, 30f), "sand should beat calm");

		float sandTravel = directionTravel(sand, 60f);
		float calmTravel = directionTravel(calm, 60f);
		assertTrue(sandTravel < calmTravel * 0.85f,
			"sandstorm direction should wander less: sand " + round(sandTravel) + " vs calm " + round(calmTravel));

		float ratio = avgStrength(sandIn, 60f, 30f) / sandAvg;
		assertTrue(ratio > 0.5f && ratio < 0.65f, "indoor sandstorm should keep ~60%, ratio " + ratio);
		ok("sand density 10 strongest and steadier (travel " + round(sandTravel) + " vs calm " + round(calmTravel)
			+ ", indoor keeps " + round(ratio) + ")");
	}

	// 5: at 1/60 s steps the wind never jumps more than a small amount between frames, even when an area switches on.
	private static void framesAreSmooth() {
		ClothWind.Inputs in = new ClothWind.Inputs();
		in.outdoors = 1f;
		in.rain = 0.5f;
		in.thunder = 0.5f;
		in.sand = 3f;
		in.dust = 2f;
		in.fire = 2f;
		ClothWind w = new ClothWind();
		w.update(DT, 0f, in);
		float px = w.windX(), py = w.windY(), pz = w.windZ();
		float worst = 0f;
		for (int i = 1; i < 60 * 60; i++) {
			if (i == 30 * 60) {
				in.sand = 10f; // a sudden area change must still ease in, not jump
				in.dust = 0f;
			}
			w.update(DT, i * DT, in);
			float dx = w.windX() - px, dy = w.windY() - py, dz = w.windZ() - pz;
			worst = Math.max(worst, (float) Math.sqrt(dx * dx + dy * dy + dz * dz));
			px = w.windX();
			py = w.windY();
			pz = w.windZ();
		}
		assertTrue(worst < 0.5f, "wind jumped " + worst + " b/s in one frame");
		ok("no frame-to-frame jump bigger than " + round(worst) + " b/s at 1/60 s steps");
	}

	// 6: water soaks at once and makes the cloth buoyant and thick; dry air then dries it over ~30 s;
	//    rain wets over ~20 s; wetRecently holds the soak; fire areas dry faster.
	private static void waterWetsAndAirDries() {
		ClothWind.Inputs in = new ClothWind.Inputs();
		in.outdoors = 1f;
		in.inWater = true;
		ClothWind w = new ClothWind();
		w.update(DT, 0f, in);
		assertTrue(w.wetness() == 1f, "water soaks at once, got " + w.wetness());
		for (int i = 1; i < 5 * 60; i++) {
			w.update(DT, i * DT, in);
		}
		assertTrue(Math.abs(w.gravityScale() - 0.25f) < 0.01f, "under water gravity ~0.25, got " + w.gravityScale());
		assertTrue(Math.abs(w.drag() - 0.25f) < 0.01f, "under water drag ~0.25, got " + w.drag());
		assertTrue(w.strength() < 0.3f, "under water wind is a slow drift, got " + w.strength());

		in.inWater = false;
		for (int i = 0; i < 10 * 60; i++) {
			w.update(DT, (5 * 60 + i) * DT, in);
		}
		float wet10 = w.wetness();
		assertTrue(wet10 > 0.55f && wet10 < 0.75f, "10 s of air should dry to ~2/3, got " + wet10);
		for (int i = 0; i < 25 * 60; i++) {
			w.update(DT, (15 * 60 + i) * DT, in);
		}
		assertTrue(w.wetness() < 0.01f, "35 s of air should be dry, got " + w.wetness());
		ok("wetness rises in water, dries over ~30 s after");

		// rain wets slowly: ~0.5 after 10 s, ~full after 21 s
		ClothWind w2 = new ClothWind();
		ClothWind.Inputs rain = new ClothWind.Inputs();
		rain.outdoors = 1f;
		rain.rain = 1f;
		for (int i = 0; i < 10 * 60; i++) {
			w2.update(DT, i * DT, rain);
		}
		float wetRain10 = w2.wetness();
		assertTrue(wetRain10 > 0.4f && wetRain10 < 0.6f, "rain should wet to ~0.5 in 10 s, got " + wetRain10);
		for (int i = 0; i < 11 * 60; i++) {
			w2.update(DT, (10 * 60 + i) * DT, rain);
		}
		assertTrue(w2.wetness() > 0.9f, "rain should soak in ~20 s, got " + w2.wetness());
		ok("rain wets over ~20 s");

		// wetRecently stops the drying even in dry air
		ClothWind w3 = new ClothWind();
		ClothWind.Inputs hold = new ClothWind.Inputs();
		hold.outdoors = 1f;
		hold.inWater = true;
		for (int i = 0; i < 2 * 60; i++) {
			w3.update(DT, i * DT, hold);
		}
		hold.inWater = false;
		hold.wetRecently = true;
		for (int i = 0; i < 10 * 60; i++) {
			w3.update(DT, (2 * 60 + i) * DT, hold);
		}
		assertTrue(w3.wetness() == 1f, "wetRecently should hold the soak, got " + w3.wetness());
		ok("wetRecently holds the soak");

		// fire areas dry faster: 3x rate means dry within ~10 s
		ClothWind w4 = new ClothWind();
		ClothWind.Inputs fire = new ClothWind.Inputs();
		fire.outdoors = 0f;
		fire.fire = 10f;
		for (int i = 0; i < 60; i++) {
			w4.update(DT, i * DT, fire); // soak first (inWater handled below)
		}
		fire.inWater = true;
		w4.update(DT, DT, fire);
		fire.inWater = false;
		for (int i = 0; i < 12 * 60; i++) {
			w4.update(DT, (1 + i) * DT, fire);
		}
		assertTrue(w4.wetness() < 0.05f, "fire should dry fast, got " + w4.wetness());
		ok("fire areas dry the cloth faster");
	}

	// 7: a fire area pushes an updraft (windY > 0), indoors too, and adds no sideways wind.
	private static void fireBlowsUp() {
		ClothWind.Inputs in = new ClothWind.Inputs();
		in.outdoors = 0f;
		in.fire = 5f;
		ClothWind w = new ClothWind();
		for (int i = 0; i < 10 * 60; i++) {
			w.update(DT, i * DT, in);
		}
		assertTrue(w.windY() > 0.2f, "indoor fire updraft too weak: " + w.windY());
		assertTrue(Math.hypot(w.windX(), w.windZ()) < 0.1f, "fire should not push sideways: " + w.windX() + "," + w.windZ());
		in.outdoors = 1f;
		for (int i = 0; i < 10 * 60; i++) {
			w.update(DT, (10 * 60 + i) * DT, in);
		}
		assertTrue(w.windY() > 0.8f, "outdoor fire updraft too weak: " + w.windY());
		ok("fire gives positive windY (indoor " + round(0.7f) + ", outdoor stronger)");
	}

	// 8: no NaN or blow-up for any inputs, including dt = 0, negative, huge and NaN, and a nonsense clock.
	private static void nothingIsNaN() {
		float[] dts = {0f, -1f, 1f / 120f, DT, 1000f, Float.MAX_VALUE, -Float.MAX_VALUE, Float.NaN};
		float[] times = {0f, 1f, 1e9f, -500f, Float.MAX_VALUE, Float.NaN};
		for (float dt : dts) {
			for (float t0 : times) {
				ClothWind w = new ClothWind();
				ClothWind.Inputs in = new ClothWind.Inputs();
				for (int i = 0; i < 300; i++) {
					in.rain = i % 3 == 0 ? Float.NaN : (i % 3 == 1 ? -2f : 1f);
					in.thunder = Float.NaN;
					in.outdoors = i % 2 == 0 ? Float.NaN : 1f;
					in.snow = 999f;
					in.dust = Float.NaN;
					in.sand = -1e30f;
					in.water = 10f;
					in.mist = Float.MAX_VALUE;
					in.fire = Float.NaN;
					in.inWater = i % 7 == 0;
					in.wetRecently = i % 5 == 0;
					w.update(dt, t0 + i * dt, in);
					finite(w.windX(), "windX");
					finite(w.windY(), "windY");
					finite(w.windZ(), "windZ");
					finite(w.gravityScale(), "gravityScale");
					finite(w.drag(), "drag");
					finite(w.strength(), "strength");
					finite(w.wetness(), "wetness");
					assertTrue(w.wetness() >= 0f && w.wetness() <= 1f, "wetness out of 0..1: " + w.wetness());
					assertTrue(w.drag() >= 0f && w.drag() <= 0.3f, "drag out of range: " + w.drag());
					assertTrue(w.strength() >= 0f, "strength negative: " + w.strength());
				}
			}
		}
		ok("no NaN for any inputs incl. dt=0 and huge dt");
	}

	/** Average horizontal wind strength over the last tail seconds of a seconds-long run. */
	private static float avgStrength(ClothWind.Inputs in, float seconds, float tail) {
		ClothWind w = new ClothWind();
		int frames = (int) (seconds / DT);
		int from = frames - (int) (tail / DT);
		float sum = 0f;
		for (int i = 0; i < frames; i++) {
			w.update(DT, i * DT, in);
			if (i >= from) {
				sum += w.strength();
			}
		}
		return sum / (frames - from);
	}

	/** Total angular travel of the wind direction over a run in radians; small means steady. */
	private static float directionTravel(ClothWind.Inputs in, float seconds) {
		ClothWind w = new ClothWind();
		float travel = 0f, prev = Float.NaN;
		for (int i = 0; i < seconds / DT; i++) {
			w.update(DT, i * DT, in);
			float a = (float) Math.atan2(w.windZ(), w.windX());
			if (!Float.isNaN(prev)) {
				float d = a - prev;
				while (d > Math.PI) {
					d -= 2 * Math.PI;
				}
				while (d < -Math.PI) {
					d += 2 * Math.PI;
				}
				travel += Math.abs(d);
			}
			prev = a;
		}
		return travel;
	}

	private static void finite(float v, String name) {
		assertTrue(Float.isFinite(v), name + " is not finite: " + v);
	}

	private static void assertTrue(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}

	private static float round(float v) {
		return Math.round(v * 100f) / 100f;
	}

	private static void ok(String name) {
		passed++;
		System.out.println("OK " + name);
	}
}