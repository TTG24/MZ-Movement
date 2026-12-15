package com.mzcod.tacticalmovement.client.zombie;

import java.util.Set;

/**
 * Which zombie looks get the female figure (ZombieBody: the player figure's proportions, its shape at FEMALE_WEIGHT).
 *
 * <p>Decided per texture. The arena looks (tools/models/zombie_skins.py) by number, from the table below (looked at one by
 * one: zombie_9 is a woman in a faded print dress with long hair; 1-5 are soldiers, 6 a scientist in shirt and tie, 7 a
 * factory hand, 8 a man in a suit, 10 a soldier in a gas mask, 11 burnt black and bald, 12 a farmer: all men); 13..16 are
 * the newer women's looks. The special kinds (screamer, giant, soldier, denizen) are not. Any other texture (a look number
 * past the table, a resource pack's own) is guessed from its pixels by femaleScore.
 *
 * <p>Pure Java (the offline preview uses it too).
 */
public final class ZombieLooks {
	/** The female figure's size on a zombie: a fifth of the player female shape (its bust and hips). */
	public static final float FEMALE_WEIGHT = 0.2F;
	/** The arena looks (zombie_N.png) that are women. */
	public static final Set<Integer> FEMALE_LOOKS = Set.of(9, 13, 14, 15, 16);
	/** The looks the table speaks for (the rest are guessed from their pixels). */
	public static final int KNOWN_LOOKS = 16;
	/** At or above this score a guessed texture gets the female figure. */
	public static final float GUESS_THRESHOLD = 0.5F;

	private ZombieLooks() {
	}

	/**
	 * The female figure's weight for the texture at this path (e.g. "textures/entity/zombie_9.png"): FEMALE_WEIGHT or 0, from
	 * the table; NaN when the table does not know it (then guess with femaleScore on its pixels).
	 */
	public static float tableWeight(String path) {
		String name = path.substring(path.lastIndexOf('/') + 1);
		if (!name.startsWith("zombie_") || !name.endsWith(".png")) {
			return Float.NaN;
		}
		String n = name.substring(7, name.length() - 4);
		if (n.equals("screamer") || n.equals("giant") || n.equals("soldier") || n.equals("denizen")) {
			return 0;
		}
		try {
			int look = Integer.parseInt(n);
			if (FEMALE_LOOKS.contains(look)) {
				return FEMALE_WEIGHT;
			}
			return look >= 1 && look <= KNOWN_LOOKS ? 0 : Float.NaN;
		} catch (NumberFormatException e) {
			return Float.NaN;
		}
	}

	/** The weight for a texture the table does not know, from its pixels (ARGB, the 64x64 humanoid layout). */
	public static float guessWeight(int[] argb, int width, int height) {
		// the higher of this guess and the player skins' SkinLook (tuned on the arena looks too)
		float score = Math.max(femaleScore(argb, width, height),
			com.mzcod.tacticalmovement.client.cosmetics.physics.SkinLook.femaleScore(argb, width, height));
		return score >= GUESS_THRESHOLD ? FEMALE_WEIGHT : 0;
	}

	/**
	 * How much a humanoid skin (64 x 64 layout, ARGB) looks like a woman, 0..1, from two hints:
	 *  - long hair: the top of the head is not skin-coloured, and the same colour runs on down the back of the head to its
	 *    lowest rows and down the sides behind the ears (a cap or helmet covers only the top; a bald head is skin);
	 *  - a dress or skirt: the torso's lower front is the same cloth as the tops of the legs, unlike the torso's top.
	 * A rough guess, never certain: the arena's own looks come from the table.
	 */
	public static float femaleScore(int[] argb, int width, int height) {
		if (argb == null || width < 64 || height < 32 || argb.length < width * height) {
			return 0;
		}
		int sx = width / 64;
		// the skin tone: the middle of the face (round the nose: hair can frame the face's sides) and the hand
		int skin = mean(argb, width, sx, 10, 11, 4, 1);
		int skin2 = mean(argb, width, sx, 44, 30, 4, 2);
		// the top of the head (base, or the hat layer where it covers it)
		int top = layered(argb, width, sx, 10, 2, 4, 4, 42, 2);
		boolean topIsSkin = near(top, skin, 40) || near(top, skin2, 40);
		// the back of the head's lowest rows and the sides' back halves low down
		int back = layered(argb, width, sx, 25, 13, 6, 3, 57, 13);
		int sideR = layered(argb, width, sx, 0, 12, 3, 4, 32, 12), sideL = layered(argb, width, sx, 21, 12, 3, 4, 53, 12);
		float hair = 0;
		if (!topIsSkin) {
			hair += near(back, top, 45) ? 0.6F : 0;
			hair += near(sideR, top, 45) ? 0.2F : 0;
			hair += near(sideL, top, 45) ? 0.2F : 0;
			if (near(back, skin, 30)) {
				hair *= 0.3F;
			}
		}
		// a dress: torso front lower rows like the legs' top rows, and unlike the torso's own top rows
		int lower = mean(argb, width, sx, 21, 28, 6, 4), legTop = mean(argb, width, sx, 4, 20, 4, 3), upper = mean(argb, width, sx, 21, 21, 6, 3);
		float dress = near(lower, legTop, 30) && !near(lower, skin, 30) && near(lower, upper, 50) ? 1 : 0;
		return Math.min(1, 0.8F * hair + 0.2F * dress);
	}

	/**
	 * How far down the head the hat layer has anything painted (rows 0..8 of the head; -1: nothing at all), so the mesh body
	 * leaves out the hat layer where it would only draw transparent pixels: most looks' hats are caps and helmets over the
	 * top rows, several have none.
	 */
	public static float hatRows(int[] argb, int width, int height) {
		if (argb == null || width < 64 || height < 16 || argb.length < width * height) {
			return 8;
		}
		int s = width / 64;
		float last = -1;
		for (int v = 0; v < 16; v++) {
			for (int u = 32; u < 64; u++) {
				if ((argb[(v * s) * width + u * s] >>> 24) > 25) {
					// the top and bottom faces (v 0..7) count as the top row and the bottom row of the sides
					float row = v < 8 ? (u >= 48 ? 8 : 0) : v - 8 + 1;
					last = Math.max(last, row);
				}
			}
		}
		return last;
	}

	/** The mean colour of the hat layer's pixels over (hu, hv) where it is opaque, else of the base at (u, v). */
	private static int layered(int[] p, int width, int s, int u, int v, int w, int h, int hu, int hv) {
		int n = 0;
		long r = 0, g = 0, b = 0;
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int c = p[((hv + y) * s) * width + (hu + x) * s];
				if ((c >>> 24) > 128) {
					r += c >> 16 & 0xFF;
					g += c >> 8 & 0xFF;
					b += c & 0xFF;
					n++;
				}
			}
		}
		if (n * 2 >= w * h) {
			return (int) (0xFF000000L | (r / n) << 16 | (g / n) << 8 | (b / n));
		}
		return mean(p, width, s, u, v, w, h);
	}

	private static int mean(int[] p, int width, int s, int u, int v, int w, int h) {
		long r = 0, g = 0, b = 0;
		int n = 0;
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int c = p[((v + y) * s) * width + (u + x) * s];
				r += c >> 16 & 0xFF;
				g += c >> 8 & 0xFF;
				b += c & 0xFF;
				n++;
			}
		}
		return (int) (0xFF000000L | (r / n) << 16 | (g / n) << 8 | (b / n));
	}

	private static boolean near(int a, int b, int tol) {
		int dr = (a >> 16 & 0xFF) - (b >> 16 & 0xFF), dg = (a >> 8 & 0xFF) - (b >> 8 & 0xFF), db = (a & 0xFF) - (b & 0xFF);
		return dr * dr + dg * dg + db * db <= tol * tol;
	}
}
