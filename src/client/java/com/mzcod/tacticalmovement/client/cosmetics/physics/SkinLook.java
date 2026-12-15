package com.mzcod.tacticalmovement.client.cosmetics.physics;

import java.util.Arrays;

/**
 * Heuristic scorer for 64x64 Minecraft player skins: how much a skin looks like a
 * female character (long hair, slim arms, face details). Plain Java, no Minecraft classes.
 *
 * Layout coordinates are pixels, x right, y down, standard 64x64 skin layout:
 * head top 8..15 x 0..7, front (face) 8..15 x 8..15, right side 0..7 x 8..15,
 * left side 16..23 x 8..15, back 24..31 x 8..15, hat overlay = same +32 in x;
 * body front 20..27 x 20..31, body back 32..39 x 20..31, jacket overlay = same +16 in y;
 * right arm front 44..47 x 20..31, top 44..47 x 16..19; left arm front 36..39 x 52..63.
 *
 * The head is read as it is seen: the hat overlay where it is painted, the head under it elsewhere. Hair is often
 * painted on the overlay only (the zombie looks, tools/models/zombie_skins.py, do), and it is often noisy, shaded or
 * partly under a hat, cap or scarf, so the hair colour is a median, taken either from the top of the head or from what
 * hangs at the back of it, and a pixel counts as hair when it is near that colour and nearer to it than to the skin.
 */
public final class SkinLook {

    private SkinLook() {}

    /** Minimum alpha for a pixel to count as painted. */
    private static final int ALPHA = 200;
    /** "No colour": 0 is fully transparent, never a painted colour. */
    private static final int NO_COLOR = 0;
    /** Max RGB distance for a pixel to count as the hair colour. */
    private static final int HAIR_MATCH = 50;
    /** The hair colour must differ from the face skin tone by at least this much. */
    private static final int SKIN_DIFF = 40;
    /** Lower half of the head sides must have at least this many painted pixels. */
    private static final int SIDES_MIN_OPAQUE = 24;
    /** Share of the head top that must be near its median for that to be a hair colour (not a mottled skin). */
    private static final float TOP_COHERENT = 0.5f;
    /** Share of the lower back of the head that must be other than skin for that to be a hair colour. */
    private static final float BACK_NOT_SKIN = 0.5f;

    // Regions of the visible head (head and hat composited, 32 x 16, head coordinates), x0..x1 y0..y1 inclusive.
    private static final int[] TOP = {8, 15, 0, 7};
    /** Where the skin tone is read: the face from the brow to the nose (above any mouth, which may be wide). */
    private static final int[] FACE_SKIN = {8, 15, 8, 12};
    /** And the hands (the right arm's lowest rows, all round): a face can be painted darker or bruised than the rest. */
    private static final int[] HANDS = {40, 55, 29, 31};
    private static final int[] SIDES = {0, 7, 12, 15, 16, 23, 12, 15, 24, 31, 12, 15}; // lower half of sides + back
    private static final int[] BACK_LOW = {24, 31, 12, 15};
    private static final int[] FRAME = {8, 8, 11, 15, 15, 15, 11, 15};      // face outer columns, rows 11..15
    // Regions of the whole skin.
    private static final int[] BODY_BACK = {32, 39, 20, 23};                 // body back top rows (+ jacket, +16 y)
    private static final int[] LIPS = {8, 15, 14, 15};
    private static final int[] LASH = {8, 15, 10, 11};
    private static final int[] RIGHT_ARM_FRONT = {44, 47, 20, 31};

    /**
     * 0..1: how much a 64x64 skin looks like a female character.
     * Returns 0 for sizes other than 64x64 and 64x32 (legacy: head/hair only, never slim).
     */
    public static float femaleScore(int[] argb, int width, int height) {
        if (argb == null || width <= 0 || height <= 0 || argb.length < width * height) return 0f;
        boolean modern = width == 64 && height == 64;
        boolean legacy = width == 64 && height == 32;
        if (!modern && !legacy) return 0f;
        if (opaqueCount(argb, width, height, 0, 63, 0, height - 1) == 0) return 0f;

        float score = 0f;
        // (a) slim arms: strong hint, but only when the arms are actually drawn.
        if (slimArms(argb, width, height) && opaqueCount(argb, width, height, RIGHT_ARM_FRONT) > 0) {
            score += 0.35f;
        }

        int[] head = visibleHead(argb, width);
        // The skin tone: the median of the upper face as painted under any overlay (the eyes are the minority), and of
        // the hands; hair must differ from both (a bald head is not hair, however unlike the face it is painted)
        int faceSkin = median(argb, width, height, FACE_SKIN);
        int[] skins = {faceSkin, median(argb, width, height, HANDS)};

        // (b) long hair, (d) hair framing the face, very long hair down the back: the better of the two hair colours.
        float hairScore = 0f;
        int top = median(head, 32, 16, TOP);
        if (top != NO_COLOR && near(head, 32, 16, top, TOP) >= TOP_COHERENT * opaqueCount(head, 32, 16, TOP)) {
            hairScore = hair(argb, width, height, legacy, head, top, skins);
        }
        int back = backHair(head, skins);
        if (back != NO_COLOR) {
            hairScore = Math.max(hairScore, hair(argb, width, height, legacy, head, back, skins));
        }
        score += hairScore;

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

    // ---- hair ----

    /** The long-hair part of the score for one hair colour: 0 .. 0.70. */
    private static float hair(int[] argb, int width, int height, boolean legacy, int[] head, int hair, int[] skins) {
        if (nearSkin(hair, skins)) return 0f;
        int sidesOpaque = opaqueCount(head, 32, 16, SIDES);
        if (sidesOpaque < SIDES_MIN_OPAQUE) return 0f;
        float score = 0f;
        // Hair down the sides and the back of the head, below the ears
        float match = hairCount(head, 32, 16, hair, skins, SIDES) / (float) sidesOpaque;
        score += 0.45f * Math.min(1f, match / 0.6f);
        if (!legacy && match >= 0.4f) {
            // on down the back of the body (or its jacket) = very long hair
            int[] body = new int[64 * 4];
            for (int y = 0; y < 4; y++) {
                for (int x = 0; x < 8; x++) {
                    int over = argb[(BODY_BACK[2] + 16 + y) * width + BODY_BACK[0] + x];
                    body[y * 64 + x] = alpha(over) >= ALPHA ? over : argb[(BODY_BACK[2] + y) * width + BODY_BACK[0] + x];
                }
            }
            int backOpaque = opaqueCount(body, 64, 4, 0, 7, 0, 3);
            if (backOpaque >= 8 && hairCount(body, 64, 4, hair, skins, 0, 7, 0, 3) / (float) backOpaque >= 0.4f) {
                score += 0.15f;
            }
        }
        // (d) hair framing the face: hair colour in the face's outer columns from the eyes down
        int frameOpaque = opaqueCount(head, 32, 16, FRAME);
        if (frameOpaque >= 4 && hairCount(head, 32, 16, hair, skins, FRAME) / (float) frameOpaque >= 0.5f) {
            score += 0.10f;
        }
        return score;
    }

    /** The colour hanging at the back of the head below the ears, if most of it is something other than skin. */
    private static int backHair(int[] head, int[] skins) {
        int[] r = new int[32], g = new int[32], b = new int[32];
        int n = 0;
        for (int y = BACK_LOW[2]; y <= BACK_LOW[3]; y++) {
            for (int x = BACK_LOW[0]; x <= BACK_LOW[1]; x++) {
                int c = head[y * 32 + x];
                if (alpha(c) < ALPHA || nearSkin(c, skins)) continue;
                r[n] = (c >> 16) & 0xFF;
                g[n] = (c >> 8) & 0xFF;
                b[n] = c & 0xFF;
                n++;
            }
        }
        return n >= BACK_NOT_SKIN * 32 ? medianOf(r, g, b, n) : NO_COLOR;
    }

    /** The head as it is seen, 32 x 16: the hat overlay (x + 32) where painted, else the head. */
    private static int[] visibleHead(int[] p, int w) {
        int[] out = new int[32 * 16];
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 32; x++) {
                int over = p[y * w + x + 32];
                out[y * 32 + x] = alpha(over) >= ALPHA ? over : p[y * w + x];
            }
        }
        return out;
    }

    /** Pixels that are hair: near the hair colour, and nearer to it than to the skin. */
    private static int hairCount(int[] p, int w, int h, int hair, int[] skins, int... rects) {
        int n = 0;
        for (int i = 0; i + 3 < rects.length; i += 4) {
            for (int y = rects[i + 2]; y <= rects[i + 3] && y < h; y++) {
                for (int x = rects[i]; x <= rects[i + 1] && x < w; x++) {
                    int c = p[y * w + x];
                    if (alpha(c) < ALPHA) continue;
                    int d = dist(c, hair);
                    if (d > HAIR_MATCH) continue;
                    boolean nearer = true;
                    for (int skin : skins) {
                        if (skin != NO_COLOR && dist(c, skin) <= d) nearer = false;
                    }
                    if (nearer) n++;
                }
            }
        }
        return n;
    }

    /** Within SKIN_DIFF of one of the skin tones. */
    private static boolean nearSkin(int c, int[] skins) {
        for (int skin : skins) {
            if (skin != NO_COLOR && dist(c, skin) < SKIN_DIFF) return true;
        }
        return false;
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

    /** Painted pixels within HAIR_MATCH of the colour. */
    private static int near(int[] p, int w, int h, int color, int... rects) {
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

    /** Per-channel median of the painted pixels in the rects (opaque); NO_COLOR if none. */
    private static int median(int[] p, int w, int h, int... rects) {
        int max = 0;
        for (int i = 0; i + 3 < rects.length; i += 4) {
            max += (rects[i + 1] - rects[i] + 1) * (rects[i + 3] - rects[i + 2] + 1);
        }
        int[] r = new int[max], g = new int[max], b = new int[max];
        int n = 0;
        for (int i = 0; i + 3 < rects.length; i += 4) {
            for (int y = rects[i + 2]; y <= rects[i + 3] && y < h; y++) {
                for (int x = rects[i]; x <= rects[i + 1] && x < w; x++) {
                    int c = p[y * w + x];
                    if (alpha(c) < ALPHA) continue;
                    r[n] = (c >> 16) & 0xFF;
                    g[n] = (c >> 8) & 0xFF;
                    b[n] = c & 0xFF;
                    n++;
                }
            }
        }
        return medianOf(r, g, b, n);
    }

    private static int medianOf(int[] r, int[] g, int[] b, int n) {
        if (n == 0) return NO_COLOR;
        Arrays.sort(r, 0, n);
        Arrays.sort(g, 0, n);
        Arrays.sort(b, 0, n);
        return 0xFF000000 | r[n / 2] << 16 | g[n / 2] << 8 | b[n / 2];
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
