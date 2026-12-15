package com.mzcod.tacticalmovement.client.cosmetics.physics;

import java.util.HashMap;
import java.util.Map;

/**
 * Heuristic scorer for 64x64 Minecraft player skins: how much a skin looks like a
 * female character (long hair, slim arms, face details). Plain Java, no Minecraft classes.
 *
 * Layout coordinates are pixels, x right, y down, standard 64x64 skin layout:
 * head top 8..15 x 0..7, front (face) 8..15 x 8..15, right side 0..7 x 8..15,
 * left side 16..23 x 8..15, back 24..31 x 8..15, hat overlay = same +32 in x;
 * body front 20..27 x 20..31, body back 32..39 x 20..31, jacket overlay = same +16 in y;
 * right arm front 44..47 x 20..31, top 44..47 x 16..19; left arm front 36..39 x 52..63.
 */
public final class SkinLook {

    private SkinLook() {}

    /** Minimum alpha for a pixel to count as painted. */
    private static final int ALPHA = 200;
    /** Returned by dominant()/no-colour markers: 0 is fully transparent, never a painted colour. */
    private static final int NO_COLOR = 0;
    /** Max RGB distance for a pixel to count as the hair colour. */
    private static final int HAIR_MATCH = 50;
    /** The hair colour must differ from the face skin tone by at least this much. */
    private static final int SKIN_DIFF = 40;
    /** Lower half of the head sides must have at least this many painted pixels. */
    private static final int SIDES_MIN_OPAQUE = 24;
    /** Mottled textures (same noise on top and sides) have many colours; real hair is flat. */
    private static final int SIDES_MAX_DISTINCT = 12;

    // Head regions, x0..x1 y0..y1 inclusive.
    private static final int[] TOP = {8, 15, 0, 1, 40, 47, 0, 1};          // head top + hat top, rows 0..1
    private static final int[] FACE = {8, 15, 8, 15};
    private static final int[] SIDES = {0, 7, 12, 15, 32, 39, 12, 15,
            16, 23, 12, 15, 48, 55, 12, 15, 24, 31, 12, 15, 56, 63, 12, 15}; // lower half sides+back, +hat
    private static final int[] BODY_BACK = {32, 39, 20, 23, 32, 39, 36, 39}; // body back + jacket, top rows
    private static final int[] FRAME = {8, 8, 12, 15, 15, 15, 12, 15};        // face outer columns, rows 12..15
    private static final int[] LIPS = {8, 15, 14, 15};
    private static final int[] LASH = {8, 15, 10, 11};
    private static final int[] RIGHT_ARM_FRONT = {44, 47, 20, 31};

    /**
     * 0..1: how much a 64x64 skin looks like a female character.
     * Returns 0 for sizes other than 64x64 and 64x32 (legacy: head/hair only, never slim).
     */
    public static float femaleScore(int[] argb, int width, int height) {
        if (argb == null || width <= 0 || height <= 0) return 0f;
        boolean modern = width == 64 && height == 64;
        boolean legacy = width == 64 && height == 32;
        if (!modern && !legacy) return 0f;
        if (opaqueCount(argb, width, height, 0, 63, 0, height - 1) == 0) return 0f;

        float score = 0f;
        // (a) slim arms: strong hint, but only when the arms are actually drawn.
        if (slimArms(argb, width, height) && opaqueCount(argb, width, height, RIGHT_ARM_FRONT) > 0) {
            score += 0.35f;
        }
        // (b) long hair: dominant colour of the head top rows vs the lower half of the sides/back.
        int hair = dominant(argb, width, height, TOP);
        int faceSkin = dominant(argb, width, height, FACE);
        int sidesOpaque = opaqueCount(argb, width, height, SIDES);
        boolean hairValid = hair != NO_COLOR
                && (faceSkin == NO_COLOR || dist(hair, faceSkin) >= SKIN_DIFF)
                && distinctCount(argb, width, height, SIDES) <= SIDES_MAX_DISTINCT;
        if (hairValid && sidesOpaque >= SIDES_MIN_OPAQUE) {
            float match = matchCount(argb, width, height, hair, SIDES) / (float) sidesOpaque;
            score += 0.40f * Math.min(1f, match / 0.6f);
            if (!legacy) {
                // hair also on the body back (or jacket) rows = very long hair
                int backOpaque = opaqueCount(argb, width, height, BODY_BACK);
                if (match >= 0.4f && backOpaque >= 8
                        && matchCount(argb, width, height, hair, BODY_BACK) / (float) backOpaque >= 0.4f) {
                    score += 0.15f;
                }
            }
            // (d) hair framing the face: hair colour in the face's outer columns below row 11
            int frameOpaque = opaqueCount(argb, width, height, FRAME);
            if (frameOpaque >= 4 && matchCount(argb, width, height, hair, FRAME) / (float) frameOpaque >= 0.5f) {
                score += 0.10f;
            }
        }

        // (c) face details: lip colour in the lower face rows, dark lash-like pixels above the eyes.
        int lips = 0;
        for (int y = LIPS[2]; y <= LIPS[3]; y++) {
            for (int x = LIPS[0]; x <= LIPS[1]; x++) {
                int c = argb[y * width + x];
                if (alpha(c) < ALPHA) continue;
                int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
                if (r > 90 && r > g + 25 && r > b + 10 && (faceSkin == NO_COLOR || dist(c, faceSkin) > SKIN_DIFF)) lips++;
            }
        }
        score += 0.10f * Math.min(1f, lips / 4f);
        int lashes = 0;
        for (int y = LASH[2]; y <= LASH[3]; y++) {
            for (int x = LASH[0]; x <= LASH[1]; x++) {
                int c = argb[y * width + x];
                if (alpha(c) < ALPHA) continue;
                if (((c >> 16) & 0xFF) + ((c >> 8) & 0xFF) + (c & 0xFF) < 180) lashes++;
            }
        }
        if (lashes >= 2) score += 0.05f * Math.min(1f, lashes / 6f);

        return Math.min(1f, Math.max(0f, score));
    }

    /** femaleScore(...) >= 0.5 */
    public static boolean looksFemale(int[] argb, int width, int height) {
        return femaleScore(argb, width, height) >= 0.5f;
    }

    /**
     * True if the arms are the 3-pixel "slim" kind: the extra arm columns that wide
     * skins use (x=50..51 y=16..19 and x=42..43 y=48..51) are fully transparent.
     */
    public static boolean slimArms(int[] argb, int width, int height) {
        if (argb == null || width != 64 || height != 64) return false;
        return transparent(argb, width, 50, 51, 16, 19) && transparent(argb, width, 42, 43, 48, 51);
    }

    // ---- helpers ----

    private static int alpha(int argb) {
        return (argb >>> 24) & 0xFF;
    }

    private static int dist(int a, int b) {
        int dr = ((a >> 16) & 0xFF) - ((b >> 16) & 0xFF);
        int dg = ((a >> 8) & 0xFF) - ((b >> 8) & 0xFF);
        int db = (a & 0xFF) - (b & 0xFF);
        return (int) Math.sqrt(dr * dr + dg * dg + db * db);
    }

    /** rects as flat x0,x1,y0,y1 quadruples; counts painted pixels in each. */
    private static int opaqueCount(int[] p, int w, int h, int... rects) {
        int n = 0;
        for (int i = 0; i + 3 < rects.length; i += 4) {
            for (int y = rects[i + 2]; y <= rects[i + 3] && y < h; y++) {
                for (int x = rects[i]; x <= rects[i + 1] && x < w; x++) {
                    if (alpha(p[y * w + x]) >= ALPHA) n++;
                }
            }
        }
        return n;
    }

    private static int matchCount(int[] p, int w, int h, int color, int... rects) {
        if (color == NO_COLOR) return 0;
        int n = 0;
        for (int i = 0; i + 3 < rects.length; i += 4) {
            for (int y = rects[i + 2]; y <= rects[i + 3] && y < h; y++) {
                for (int x = rects[i]; x <= rects[i + 1] && x < w; x++) {
                    int c = p[y * w + x];
                    if (alpha(c) >= ALPHA && dist(c, color) <= HAIR_MATCH) n++;
                }
            }
        }
        return n;
    }

    private static int distinctCount(int[] p, int w, int h, int... rects) {
        Map<Integer, Boolean> seen = new HashMap<>();
        for (int i = 0; i + 3 < rects.length; i += 4) {
            for (int y = rects[i + 2]; y <= rects[i + 3] && y < h; y++) {
                for (int x = rects[i]; x <= rects[i + 1] && x < w; x++) {
                    int c = p[y * w + x];
                    if (alpha(c) >= ALPHA) seen.put(c, Boolean.TRUE);
                }
            }
        }
        return seen.size();
    }

    /** Most frequent painted colour in the rects, row-major; NO_COLOR if none. */
    private static int dominant(int[] p, int w, int h, int... rects) {
        Map<Integer, Integer> counts = new HashMap<>();
        int best = NO_COLOR, bestCount = 0;
        for (int i = 0; i + 3 < rects.length; i += 4) {
            for (int y = rects[i + 2]; y <= rects[i + 3] && y < h; y++) {
                for (int x = rects[i]; x <= rects[i + 1] && x < w; x++) {
                    int c = p[y * w + x];
                    if (alpha(c) < ALPHA) continue;
                    int n = counts.merge(c, 1, Integer::sum);
                    if (n > bestCount) {
                        bestCount = n;
                        best = c;
                    }
                }
            }
        }
        return best;
    }

    private static boolean transparent(int[] p, int w, int x0, int x1, int y0, int y1) {
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                if (alpha(p[y * w + x]) != 0) return false;
            }
        }
        return true;
    }
}