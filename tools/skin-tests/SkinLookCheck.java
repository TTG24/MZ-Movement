import com.mzcod.tacticalmovement.client.cosmetics.physics.SkinLook;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Arrays;
import javax.imageio.ImageIO;

/**
 * Self-check for SkinLook: synthetic skins with known expectations, plus a score table
 * over the zombie_*.png looks shipped in src/main/resources/.../textures/entity.
 *
 * Visual verdicts (looked at 6-10x upscaled crops of each texture):
 *   zombie_1.png        male zombie: short mottled dark hair, wide red mouth
 *   zombie_2.png        male zombie: short dark hair, red mouth
 *   zombie_3.png        male zombie: short dark hair, harness straps
 *   zombie_4.png        male zombie: mottled grey hair, red mouth
 *   zombie_5.png        male zombie: mottled green head, blood
 *   zombie_6.png        male zombie: pale mottled head, blood
 *   zombie_7.png        male zombie: tan face, dark short hair
 *   zombie_8.png        male zombie: dark short hair, brown torso
 *   zombie_9.png        female zombie: long brown hair on the hat layer, print dress (zombie_skins.py Dress)
 *   zombie_10.png       male zombie: green mottled, blood
 *   zombie_11.png       male zombie: dark red mottled
 *   zombie_12.png       male zombie: tan face, dark short hair
 *   zombie_13.png       female zombie: nurse, white cap on long blonde hair
 *   zombie_14.png       female zombie: headscarf tied under the chin, auburn hair down the back
 *   zombie_15.png       female zombie: bandana over dark hair to the shoulders
 *   zombie_16.png       female zombie: long black hair to the waist, nightgown
 *   zombie_denizen.png  male zombie: grey mottled, exposed ribs
 *   zombie_eyes.png     not a character: two eye pixels on an otherwise empty skin
 *   zombie_giant.png    male zombie: green mottled
 *   zombie_screamer.png male zombie: pale, wide red mouth
 *   zombie_soldier.png  male zombie: green/dark, short hair
 *   zombie_fx_dust.png  not a character: dust particle overlay
 *   zombie_fx_snow.png  not a character: snow particle overlay
 *   zombie_fx_wet.png   not a character: wet splash overlay
 * The female looks (FEMALE) must score >= 0.5, every other texture < 0.5.
 *
 * Usage: java -cp build/skin-tests SkinLookCheck [textureDir]
 */
public class SkinLookCheck {

    private static final int SKIN = 0xffe0b090;
    private static final int HAIR = 0xff5a3210;
    private static final int SHIRT = 0xff4060a0;
    private static final int LIP = 0xffc04050;
    private static final int EYE = 0xff202020;

    private static final java.util.Set<String> FEMALE = java.util.Set.of(
            "zombie_9.png", "zombie_13.png", "zombie_14.png", "zombie_15.png", "zombie_16.png");

    private static boolean failed = false;

    public static void main(String[] args) throws Exception {
        synthetic();
        textures(args.length > 0 ? args[0]
                : "src/main/resources/assets/tacticalmovement/textures/entity");
        if (failed) {
            System.out.println("FAIL");
            System.exit(1);
        }
        System.out.println("OK");
    }

    // ---- synthetic skins ----

    private static void synthetic() {
        int[] wideShort = skin(false, false, false);
        int[] slimLong = skin(true, true, true);
        int[] slimShort = skin(true, false, false);
        int[] wideLong = skin(false, true, false);
        int[] wideNape = skin(false, false, false);
        fill(wideNape, 64, 24, 31, 8, 15, HAIR); // short hair over the whole back of the head
        fill(wideNape, 64, 0, 2, 8, 15, HAIR);   // and the back three columns of each side
        fill(wideNape, 64, 21, 23, 8, 15, HAIR);
        int[] empty = new int[64 * 64];
        int[] legacy = new int[64 * 32];
        fill(legacy, 64, 0, 7, 8, 15, SKIN);
        fill(legacy, 64, 8, 15, 0, 1, HAIR);

        expect("wide+short hair  < 0.4", score(wideShort) < 0.4f, score(wideShort));
        expect("slim+long+lips   > 0.6", score(slimLong) > 0.6f, score(slimLong));
        float s3 = score(slimShort);
        expect("slim+short hair  0.3..0.6", s3 > 0.3f && s3 < 0.6f, s3);
        expect("wide+long hair   >= 0.4", score(wideLong) >= 0.4f, score(wideLong));
        expect("wide+nape hair   < 0.5", score(wideNape) < 0.5f, score(wideNape));
        expect("empty skin       == 0", score(empty) == 0f, score(empty));
        float s6 = SkinLook.femaleScore(legacy, 64, 32);
        expect("64x32            no exception, 0..1", s6 >= 0f && s6 <= 1f, s6);
        expect("64x32            not slim", !SkinLook.slimArms(legacy, 64, 32), 0);
    }

    /** Builds a 64x64 skin: slim arms or wide, long hair or short, lip pixels or not. */
    private static int[] skin(boolean slim, boolean longHair, boolean lips) {
        int[] p = new int[64 * 64];
        // head: face/sides in skin tone, top in hair colour
        fill(p, 64, 0, 7, 8, 15, SKIN);
        fill(p, 64, 8, 15, 8, 15, SKIN);
        fill(p, 64, 16, 23, 8, 15, SKIN);
        fill(p, 64, 24, 31, 8, 15, SKIN);
        fill(p, 64, 8, 15, 0, 7, HAIR);
        fill(p, 64, 16, 23, 0, 7, SKIN);
        if (longHair) {
            fill(p, 64, 0, 7, 8, 15, HAIR);   // right side
            fill(p, 64, 16, 23, 8, 15, HAIR); // left side
            fill(p, 64, 24, 31, 8, 15, HAIR); // back
            fill(p, 64, 8, 8, 12, 15, HAIR);  // hair framing the face
            fill(p, 64, 15, 15, 12, 15, HAIR);
            fill(p, 64, 32, 39, 20, 23, HAIR);   // very long: body back top rows
            fill(p, 64, 32, 39, 36, 39, HAIR);   // and its jacket overlay
        } else {
            fill(p, 64, 0, 7, 8, 9, HAIR);    // short: top two rows of the sides only
            fill(p, 64, 16, 23, 8, 9, HAIR);
            fill(p, 64, 24, 31, 8, 9, HAIR);
        }
        fill(p, 64, 10, 10, 12, 12, EYE);
        fill(p, 64, 13, 13, 12, 12, EYE);
        if (lips) fill(p, 64, 10, 13, 14, 15, LIP);
        // body
        fill(p, 64, 20, 39, 20, 31, SHIRT);
        if (longHair) fill(p, 64, 32, 39, 20, 23, HAIR);
        // arms
        if (slim) {
            fill(p, 64, 44, 46, 16, 31, SHIRT); // right arm, 3 px wide
            fill(p, 64, 36, 38, 52, 63, SHIRT); // left arm
        } else {
            fill(p, 64, 44, 47, 16, 31, SHIRT);
            fill(p, 64, 48, 55, 16, 31, SHIRT); // wide-only extra columns
            fill(p, 64, 36, 39, 52, 63, SHIRT);
            fill(p, 64, 40, 43, 48, 51, SHIRT); // wide-only extra columns
        }
        return p;
    }

    private static void fill(int[] p, int w, int x0, int x1, int y0, int y1, int color) {
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                p[y * w + x] = color;
            }
        }
    }

    private static float score(int[] p) {
        return SkinLook.femaleScore(p, 64, 64);
    }

    private static void expect(String what, boolean ok, float seen) {
        System.out.printf("%-28s %s (%.2f)%n", what, ok ? "pass" : "FAIL", seen);
        if (!ok) failed = true;
    }

    // ---- shipped zombie looks ----

    private static void textures(String dir) throws Exception {
        File[] files = new File(dir).listFiles();
        if (files == null) {
            System.out.println("no texture dir: " + dir);
            failed = true;
            return;
        }
        Arrays.sort(files);
        for (File f : files) {
            String n = f.getName();
            if (!n.startsWith("zombie_") || !n.endsWith(".png")) continue;
            BufferedImage img = ImageIO.read(f);
            if (img == null || img.getWidth() != 64 || img.getHeight() != 64) continue;
            int[] px = new int[64 * 64];
            for (int y = 0; y < 64; y++) {
                for (int x = 0; x < 64; x++) {
                    px[y * 64 + x] = img.getRGB(x, y);
                }
            }
            float sc = score(px);
            boolean female = FEMALE.contains(n);
            boolean ok = female ? sc >= 0.5f : sc < 0.5f;
            System.out.printf("%-22s %.2f slim=%s %s%s%n", n, sc, SkinLook.slimArms(px, 64, 64),
                    female ? "female " : "", ok ? "" : "FAIL");
            if (!ok) failed = true;
        }
    }
}