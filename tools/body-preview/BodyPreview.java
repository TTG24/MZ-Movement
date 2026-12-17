import com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile;
import com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSurface;
import com.mzcod.tacticalmovement.client.cosmetics.physics.LimbBlend;
import com.mzcod.tacticalmovement.client.cosmetics.physics.MaleSurface;
import com.mzcod.tacticalmovement.client.cosmetics.physics.PartMesh;
import com.mzcod.tacticalmovement.client.cosmetics.physics.SectionMapper;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Offline preview and clipping test of the player body model, in seconds and without the game. It builds the same torso PartMesh
 * the game draws (same profile, same female figure shape, same layer offsets as BodyRig) plus simple arms, legs and a head from
 * BodyProfile, and
 *   1. writes contact sheets (bare and dressed) of that torso test body to compare the shape with the reference, and
 *   2. counts, over 36 camera angles, how many pixels of an inner layer (skin, pants) show through the shirt: any is a clip.
 *
 * It then extends the preview to the WHOLE posed body: head, torso, arms and legs as PartMeshes on the sections BodyRig builds
 * (its joint math copied here in pure Java -- BodyRig itself uses Minecraft classes). Arms go through SectionMapper and
 * join()'s blend, as BodyRig's joined-arm path does; the legs are placed EXACTLY the way BodyRig.meshLeg places them with
 * joinLimbs on -- unjoined sections hanging from the hip pivots, every point through a LimbBlend of the pelvis frame at the
 * leg's socket -- so what is measured here is what the game draws. The torso and the legs are ONE surface here (the torso's
 * bottom row sealed onto the legs' sealed, uncapped tops, so nothing shows between them). Per pose it
 *   3. writes bare and dressed contact sheets (8 yaws x 4 pitches: two level-ish, one from below under the torso, one from
 *      above) next to the torso sheets, and
 *   4. measures three limb glitches over those 32 views:
 *        - "holes" (background pixels fully surrounded by body pixels on the bare render: a crack between parts, a missing cap),
 *        - "pokes" (skin pixels showing inside a covering layer's own coverage -- sleeve over arm, pants over leg, hat over head;
 *          the covering layer is rendered alone first, for its coverage mask), and
 *        - "inside" (pixels where the INSIDE of a part is what you see, through a seam between parts or an open end: every quad
 *          whose average normal faces away from the camera is drawn with its own id, ID_INSIDE, and counted after the z-buffer,
 *          so only the ones not hidden behind the part's own outside count).
 * Each pose line also carries the three hip metrics the join has to keep right: "stretch" (the leg's back centre line, seat
 * row 0 to row 8, as long as standing), "seat" (how far the seat reaches behind the pelvis plane, as far as standing) and
 * "flat" (the sharpest kink in degrees along the back centre line from the torso's lower rows down over one thigh), and a
 * final line aggregates them over all poses.
 * Exit code 3 if any pose shows inside pixels (a seam), else 2 if any pose has pokes, else 1 if the torso's shirt clips.
 *
 * Compile (from the repo root) with the mesh's pure classes, SectionMapper and MeshRaster:
 *   javac -d OUT src/client/java/com/mzcod/tacticalmovement/client/cosmetics/physics/{PartMesh,SectionMapper,LimbBlend,BodyProfile,FigureSurface}.java
 *         tools/body-preview/MeshRaster.java tools/body-preview/BodyPreview.java
 *   java -cp OUT BodyPreview [outDir] [human 0|1] [size 0..1]
 */
public class BodyPreview {
	/** The layer offsets the game uses for the torso (BodyRig's PANTS_OFFSET, SHIRT_OFFSET). */
	static final float PANTS = 0.5F, SHIRT = 0.75F;
	/** The game's offsets for the small parts (BodyRig): HAT_OFFSET on the head, SLEEVE on the arms, and the leg pants -- the
	 * figure's pants legs are mesh layers now, so they stand off the leg mesh exactly as the torso's pants do. */
	static final float HAT = 0.5F, SLEEVE = 0.25F, LEG_PANTS = 0.5F;
	/** How far to the side of the pelvis (pixels) a leg's socket sits: the two leg tops must tile the torso's 8 x 4 bottom, and
	 * hipWidth is the torso's half-width at its bottom row times two, so +-2 * hipWidth puts their outer edges on it. */
	static final float LEG_SOCKET = 2F;
	static final int SKIN_RGB = 0xE8C09A, PANTS_RGB = 0x5A6B3A, SHIRT_RGB = 0xA8322E, LIMB_RGB = 0xD9B08C;
	/** The posed body's own skin colours per part (bare sheets), plus the hat's brown. */
	static final int HEAD_RGB = 0xEED0AC, LEG_RGB = 0xC79A72, HAT_RGB = 0x6B4A2A;
	/** Layer ids: skin (every part of the bare body), then one per covering layer the pokes are measured against. */
	static final int ID_SKIN = 1, ID_PANTS = 2, ID_SHIRT = 3, ID_LIMB = 4, ID_HAT = 5, ID_SLEEVE = 6, ID_LEG_PANTS = 7;
	/** The posed body's skin, one id per part: a covering layer's pokes count only ITS OWN part's skin (the right arm's skin
	 * through the right sleeve), since another part's skin in front of a layer (the torso before the far sleeve) is just
	 * occlusion, not a clip. */
	static final int ID_SKIN_HEAD = 8, ID_SKIN_ARM_R = 9, ID_SKIN_ARM_L = 10, ID_SKIN_LEG_R = 11, ID_SKIN_LEG_L = 12;
	/** The inside of a part: a quad whose average normal faces AWAY from the camera is drawn with this id instead of its own, so
	 * a visible ID_INSIDE pixel is a seam or an open end you are looking into. Its own id (not a colour flag) so the z-buffer
	 * still decides it: a part's far side is back-facing from outside too, and must not count while it is hidden. */
	static final int ID_INSIDE = 13;
	/** Connected inside pixels a pose may show over its 32 views before it counts as a seam (the front of the hip creases
	 * into the body over one row, LimbBlend.FRONT_END, and a few pixels of that crease show edge-on). */
	static final int SEAM_TOLERANCE = 40;
	/** The thinnest a thigh may get seen from the side, over standing ("thick"): the hip's blend must not pinch it. */
	static final float THICK_MIN = 0.85F;

	/** A pose's seam tolerance: crouchwalk's own stroke (TacticalCrouchDebug: the shin's counter-swing) bends the knee the wrong
	 * way at one end, so the front of that knee is the inside of its bend and creases; that is the game's animation, not the
	 * body, so that pose may show more. */
	static boolean thickChecked(String pose) {
		// crouchwalk: its stroke bends a knee the wrong way, which the thigh's line measures too; deepbend: its 130-degree knee
		// folds the back of the thigh in against the calf, which the metric (the front's distance to the back line down to row
		// 10) reads as a thin thigh, though the hip is not pinched
		return !pose.equals("crouchwalk") && !pose.equals("deepbend");
	}

	static int seamTolerance(String pose) {
		int t = pose.equals("crouchwalk") ? 120 : SEAM_TOLERANCE;
		return MALE != null ? Math.round(t * MALE_SEAM_FACTOR) : t;
	}

	/** The male body's seams may show this many times the figure's: its hips have no full seat over the back of the join
	 * (the figure's seat at size 1 is what hides the crease where her legs join; at her size 0.5 she shows 400+ inside pixels too), so
	 * a stride or sprint shows a sliver of the crease between the legs from above (pants cover it in game). */
	static final float MALE_SEAM_FACTOR = 2.5F;
	/** The inside of the shirt's open hem (reported, not a seam). */
	static final int ID_INSIDE_HEM = 14;
	/** Bright magenta, so the worst view's PNG shows where the inside is instead of hiding it in the skin colour. */
	static final int INSIDE_RGB = 0xFF00FF;
	/** The skin id under each covering layer, in COVER_NAMES order. */
	static final int[] COVER_SKIN = {ID_SKIN_ARM_R, ID_SKIN_ARM_L, ID_SKIN_LEG_R, ID_SKIN_LEG_L, ID_SKIN_HEAD};
	/** The covering layers, in the order the pokes are printed per pose. */
	static final String[] COVER_NAMES = {"sleeveR", "sleeveL", "pantsR", "pantsL", "hat"};
	/** The mesh ring layouts (PartMesh: nFront = width / 0.25 across the front face, nSide = depth / 0.25 down a side, ring =
	 * 2 * (nFront + nSide), back face from nFront + nSide): the torso (8 x 4) has its back face at k 48..80 with the seat's
	 * centre line at k 64, a leg (4 x 4) its back face at k 32..48 with its centre at k 40. Rows are 0.25 px, so mesh row
	 * r * 0.25 is grid row r (i = r * ringSize + k). */
	static final int T_BACK0 = 48, T_BACK1 = 80, T_BACKC = 64, L_BACK0 = 32, L_BACK1 = 48, L_BACKC = 40, L_FRONTC = 8;
	/** The hip metrics of the pose posedBody measured last (read by main for the final line), and the standing pose's raw
	 * stretch and seat that the two ratios divide by -- standing runs first, so they are set before any use. */
	static float mStretch = 1, mSeat = 1, mTurn = 0, mThick = 1, stretchRef = -1, seatRef = -1;
	/** The figure's size (the third command-line argument, 0..1), shared by the torso's and the legs' heights. */
	static float SIZE = 1;
	/** The posed body's contact-sheet views: 8 yaws round, and four pitches -- two near level, one looking UP from below
	 * (under the torso, between the legs, where the torso-to-leg seam shows) and one from above. */
	static final float[] PITCHES = {12, -18, -55, 55};

	/** One preview pose, angles in degrees: bend the chest forward; swing a thigh (+ forward) and bend a knee (+ shin back);
	 * swing an upper arm about the chest's right (+ forward) and bend an elbow (the forearm continues the same swing); abduct a
	 * thigh out to its OWN side (+ = away from the other leg, whatever its swing). */
	record Pose(String name, float bend, float swingR, float swingL, float kneeR, float kneeL, float armR, float armL,
			float elbowR, float elbowL, float abductR, float abductL) {
	}

	/** The poses the contact sheets show: standing; walking (thighs +-30, arms +-25 opposite); one arm raised forward 90 with
	 * the elbow bent 90; sneaking (chest bent 30, knees bent 40 -- with a modest thigh swing so the feet stay under the body);
	 * a stride (the legs +-40 apart front to back, so the leg join is wide open and its seam is on show); a side split (the legs
	 * out +-25 sideways); the mod's tactical crouch and the crouch walk -- solveCrouch builds those two from the game's own
	 * model channels (TacticalCrouchDebug.reset() and its walking stroke), not from these angles, which their entries carry
	 * as 0; a sprint (the legs +-50, the arms +-45 opposite, the torso leaned forward 10); a lunge (one leg 60 forward
	 * with the knee bent 60, the other 35 back); and two deep bends past 90 degrees at the knees and elbows, where a limb's
	 * lower half used to turn 180 degrees about its bone and crack the joint open (BodyRig.limb): a squat (thighs 70 forward,
	 * knees 130, elbows 130 and 140) and a kneel (one thigh 90 forward, knees 90 and 100, elbows 90 and 60). */
	static final Pose[] POSES = {new Pose("standing", 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
		new Pose("walking", 0, 30, -30, 0, 0, -25, 25, 0, 0, 0, 0), new Pose("raised", 0, 0, 0, 0, 0, 90, 0, 90, 0, 0, 0),
		new Pose("sneaking", 30, 15, 15, 40, 40, 0, 0, 0, 0, 0, 0),
		new Pose("stride", 0, 40, -40, 0, 0, 0, 0, 0, 0, 0, 0), new Pose("split", 0, 0, 0, 0, 0, 0, 0, 0, 0, 25, 25),
		new Pose("crouch", 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0), new Pose("crouchwalk", 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
		new Pose("sprint", 10, 50, -50, 0, 0, -45, 45, 0, 0, 0, 0),
		new Pose("lunge", 0, 60, -35, 60, 0, 0, 0, 0, 0, 0, 0),
		new Pose("deepbend", 20, 70, 70, 130, 130, 30, -20, 130, 140, 0, 0),
		new Pose("kneel", 0, 90, -10, 90, 100, 60, 0, 90, 60, 0, 0)};

	public static void main(String[] args) throws Exception {
		String out = args.length > 0 ? args[0] : "body-preview-out";
		boolean human = args.length <= 1 || !args[1].equals("0");
		SIZE = args.length > 2 ? Float.parseFloat(args[2]) : 1;
		// a fourth argument "male=<muscle 0..1>": the male body (BodyProfile.Male, MaleSurface) with 4-wide arms instead
		if (args.length > 3 && args[3].startsWith("male=")) {
			MALE = BodyProfile.Male.of(Float.parseFloat(args[3].substring(5)));
			ARM_W = 4;
		}
		// -Darmw=3|4 overrides the arms' width (the figure on a wide skin's pick, the male body on a slim one)
		ARM_W = Integer.getInteger("armw", (int) ARM_W);
		float size = SIZE;
		new File(out).mkdirs();
		// -Dtorsorows=0.5: the torso's rows as the game's finest level draws them (BodyRig.BODY_ROWS), to see what survives it
		PartMesh mesh = new PartMesh(8, 4, 12, 0.25F, Float.parseFloat(System.getProperty("torsorows", "0.25")));
		// the torso's bottom row is a seam onto the legs' tops: its layers stand straight out horizontally there, so the
		// torso and the legs keep coinciding at every layer offset
		mesh.seal(false, true);
		long t0 = System.nanoTime();
		mesh.build(MALE != null ? MALE.torso() : BodyProfile.torso(human), new PartMesh.Heights() {
			public float front(float s, float row) {
				return MALE != null ? MaleSurface.chest(s, row, MALE.muscle) : FigureSurface.bust(s, row, size, 0, 0, 1);
			}

			public float back(float s, float row) {
				return MALE != null ? MaleSurface.back(s, row, MALE.muscle) : FigureSurface.seat(s, row, size, 0, 0, 1);
			}

			public boolean creases() {
				return MALE != null;
			}

			public float crease(float s, float row, boolean front) {
				return MALE != null && front ? MaleSurface.chestCrease(s, row, MALE.muscle) : 0;
			}
		});
		System.out.printf("mesh: %d points in %.2f ms%n", mesh.rows() * mesh.ringSize(), (System.nanoTime() - t0) / 1e6);

		// 1. contact sheets (the torso test body)
		float[][] views = {{0, 5}, {35, 5}, {90, 5}, {145, 5}, {180, 5}, {0, -25}, {180, -25}, {0, 30}};
		for (int dressed = 0; dressed <= 1; dressed++) {
			List<String> files = new ArrayList<>();
			for (float[] v : views) {
				MeshRaster r = new MeshRaster(360, 520, 0x8FB8F0);
				r.camera(0, -10, 0, 70, v[0], v[1], 30);
				r.clear();
				drawBody(r, mesh, human, dressed == 1);
				String f = out + "/" + (dressed == 1 ? "dressed" : "bare") + "_" + (int) v[0] + "_" + (int) v[1] + ".png";
				r.writePng(f);
				files.add(f);
			}
			MeshRaster.contactSheet(files, 4, 0.75F, out + "/sheet_" + (dressed == 1 ? "dressed" : "bare") + ".png");
		}

		// 2. clipping: inner layers showing through the shirt
		int worst = 0, total = 0;
		String worstView = "";
		for (int yaw = 0; yaw < 360; yaw += 30) {
			for (int pitch : new int[] {-30, 0, 30}) {
				MeshRaster r = new MeshRaster(400, 400, 0);
				r.camera(0, -6, 0, 40, yaw, pitch, 30);
				r.clear();
				drawLayer(r, mesh, 0, SKIN_RGB, ID_SKIN);
				drawLayer(r, mesh, PANTS, PANTS_RGB, ID_PANTS);
				drawLayer(r, mesh, SHIRT, SHIRT_RGB, ID_SHIRT);
				int through = r.count(ID_SKIN) + r.count(ID_PANTS);
				total += through;
				if (through > worst) {
					worst = through;
					worstView = "yaw " + yaw + " pitch " + pitch;
					r.writePng(out + "/clip_worst.png");
				}
			}
		}
		System.out.println("clipping: " + total + " inner-layer pixels through the shirt over 36 views"
			+ (worst > 0 ? " (worst " + worst + " at " + worstView + ", see clip_worst.png)" : ""));
		System.out.println("sheets: " + new File(out, "sheet_bare.png").getAbsolutePath() + " and sheet_dressed.png");

		// 3+4. the posed whole bodies: their sheets and the hole / poke / inside metrics
		int totalHoles = 0, totalPokes = 0, totalInside = 0, worstPoseInside = 0;
		float maxStretch = 0, minSeat = Float.MAX_VALUE, maxSeat = 0, maxTurn = 0;
		t0 = System.nanoTime();
		String only = System.getProperty("poses");
		for (Pose p : POSES) {
			if (only != null && !java.util.Arrays.asList(only.split(",")).contains(p.name())) {
				continue;
			}
			int[] res = posedBody(out, mesh, human, p);
			totalHoles += res[0];
			totalPokes += res[1];
			totalInside += res[2];
			if (thickChecked(p.name()) && mThick < THICK_MIN) {
				worstPoseInside = Math.max(worstPoseInside, 1);
				System.out.printf("THIN: pose %s thigh %.2f of standing (at least %.2f)%n", p.name(), mThick, THICK_MIN);
			}
			if (res[2] > seamTolerance(p.name())) {
				worstPoseInside = Math.max(worstPoseInside, res[2]);
				System.out.println("SEAM: pose " + p.name() + " " + res[2] + " inside pixels (tolerance " + seamTolerance(p.name()) + ")");
			}
			maxStretch = Math.max(maxStretch, mStretch);
			minSeat = Math.min(minSeat, mSeat);
			maxSeat = Math.max(maxSeat, mSeat);
			maxTurn = Math.max(maxTurn, mTurn);
		}
		System.out.printf("posed bodies: %d hole pixels, %d poke pixels, %d inside pixels over %d poses x %d views in %.1f s%n",
			totalHoles, totalPokes, totalInside, POSES.length, PITCHES.length * 8, (System.nanoTime() - t0) / 1e9);
		// the join's health over every pose: the leg's back line no more stretched than this, the seat no further behind the
		// pelvis plane than this, and no sharper a kink along the back than this
		System.out.printf("hip metrics: stretch max %.3f, seat min..max %.3f..%.3f, worst turn %.1f deg%n", maxStretch, minSeat,
			maxSeat, maxTurn);

		// the seams are the new gate and the strictest of the three; then the pokes, then the torso's shirt clipping
		// a real seam (the open leg join before the legs tiled the torso: hundreds of pixels) fails; a few pixels of a sharp
		// corner or a 90-degree elbow seen edge-on in a pose's 32 views pass
		if (worstPoseInside > 0) {
			System.exit(3);
		}
		if (totalPokes > 0) {
			System.exit(2);
		}
		if (total > 0) {
			System.exit(1);
		}
	}
	/**
	 * One pose: builds the body's meshes and sections, measures the three hip metrics on the mapped surface (left in
	 * mStretch / mSeat / mTurn for the pose line and main's final aggregate), writes its bare and dressed contact sheets
	 * (body_&lt;pose&gt;_bare.png / body_&lt;pose&gt;_dressed.png: 8 yaws x 4 pitches), and measures the holes, pokes and inside
	 * pixels over those 32 views, writing the worst view of each. Returns {hole pixels, poke pixels, inside pixels} summed over
	 * the views.
	 */
	static int[] posedBody(String out, PartMesh torsoMesh, boolean human, Pose p) throws Exception {
		PartMesh headMesh = new PartMesh(8, 8, 8, 0.5F);
		headMesh.build(BodyProfile.head(human), null); // the male body's head is the same
		// one arm and one leg PER SIDE: the corners facing the other limb are sharp where it joins, so the two sides are not
		// mirror images of one mesh but two builds of the same shape
		// the slim arm BodyRig draws (ARM3_MESH); the male body's wide (4) arm with its biceps and triceps
		PartMesh armR = new PartMesh(ARM_W, 4, 12, 0.5F), armL = new PartMesh(ARM_W, 4, 12, 0.5F);
		armR.build(MALE != null ? MALE.arm(true) : BodyProfile.arm(human, true), armHeights());
		armL.build(MALE != null ? MALE.arm(false) : BodyProfile.arm(human, false), armHeights());
		PartMesh legR = new PartMesh(4, 4, 12, 0.25F), legL = new PartMesh(4, 4, 12, 0.25F); // the SAME grid as the torso's
		legR.seal(true, false);
		legL.seal(true, false);
		legR.build(MALE != null ? MALE.leg(true) : BodyProfile.leg(human, true), legHeights(true));
		legL.build(MALE != null ? MALE.leg(false) : BodyProfile.leg(human, false), legHeights(false));
		// the hip seam as the game draws it: the torso's bottom row and the legs' top rows shade as one surface
		if (System.getProperty("nohip") == null) {
			com.mzcod.tacticalmovement.client.cutscene.body.HipSeam.apply(torsoMesh, legR, legL,
				com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSurface.LEG_OFFSET
					* (MALE != null ? MALE.hipWidth() : BodyProfile.hipWidth(human)), false);
		}
		Rig j = solve(p);
		Body b = new Body(torsoMesh, headMesh, armR, armL, legR, legL, j, human);
		SectionMapper mapper = new SectionMapper();
		// the hip metrics on the mapped skin (offset 0): the torso through the shared mapper (set once here; the view loop
		// re-sets it per part as it draws), each leg through its own LimbBlend
		pack(b.torsoS, SECTION_FLOATS);
		mapper.set(SECTION_FLOATS, b.torsoS.length);
		float stretch = Math.max(stretchLine(b.blendR, b.legR), stretchLine(b.blendL, b.legL));
		float thick = Math.min(thickness(b.blendR, b.legR), thickness(b.blendL, b.legL));
		float seat = seatBehind(b, mapper, j);
		float turn = Math.max(seatTurn(b, mapper, true), seatTurn(b, mapper, false));
		if (p.name().equals("standing")) {
			// the standing pose is the baseline the stretch and seat ratios divide by
			stretchRef = stretch;
			thickRef = thick;
			seatRef = seat;
		}
		mStretch = stretchRef > 1e-9F ? stretch / stretchRef : 1F;
		mThick = thickRef > 1e-9F ? thick / thickRef : 1F;
		mSeat = seatRef > 1e-9F ? seat / seatRef : 1F;
		mTurn = turn;

		final int W = Integer.getInteger("pv.w", 240), H = Integer.getInteger("pv.h", 360);
		MeshRaster bare = new MeshRaster(W, H, 0x8FB8F0), dressed = new MeshRaster(W, H, 0x8FB8F0), cover = new MeshRaster(W, H, 0);
		int holes = 0, pokes = 0, insideBare = 0, insideDressed = 0;
		int worstHoles = 0, worstInside = 0;
		String worstInsideView = "";
		int[] worstPoke = new int[COVER_NAMES.length], pokeTotal = new int[COVER_NAMES.length];
		List<String> bareFiles = new ArrayList<>(), dressedFiles = new ArrayList<>();
		for (float pitch : PITCHES) {
			for (int yaw = 0; yaw < 360; yaw += 45) {
				cameraAt(bare, yaw, pitch);
				bare.clear();
				drawPose(bare, mapper, b, false);
				int h = countHoles(bare.ids(), W, H);
				holes += h;
				if (h > worstHoles) {
					worstHoles = h;
					bare.writePng(out + "/body_" + p.name() + "_holes_worst.png");
				}
				String bf = out + "/body_" + p.name() + "_bare_" + yaw + "_" + (int) pitch + ".png";
				bare.writePng(bf);
				bareFiles.add(bf);
				int bareInside = countSeam(bare.ids(), W, H);
				if (bareInside > worstInside) {
					worstInside = bareInside;
					worstInsideView = "bare yaw " + yaw + " pitch " + (int) pitch;
					bare.writePng(out + "/body_" + p.name() + "_inside_worst.png");
				}

				cameraAt(dressed, yaw, pitch);
				dressed.clear();
				drawPose(dressed, mapper, b, true);
				String df = out + "/body_" + p.name() + "_dressed_" + yaw + "_" + (int) pitch + ".png";
				dressed.writePng(df);
				dressedFiles.add(df);
				int dressedInside = countSeam(dressed.ids(), W, H);
				if (dressedInside > worstInside) {
					worstInside = dressedInside;
					worstInsideView = "dressed yaw " + yaw + " pitch " + (int) pitch;
					dressed.writePng(out + "/body_" + p.name() + "_inside_worst.png");
				}
				insideBare += bareInside;
				insideDressed += dressedInside;

				for (int limb = 0; limb < COVER_NAMES.length; limb++) {
					cameraAt(cover, yaw, pitch);
					cover.clear();
					drawCoverage(cover, mapper, b, limb);
					int pk = countPokes(dressed.ids(), cover.ids(), COVER_SKIN[limb]);
					pokes += pk;
					pokeTotal[limb] += pk;
					if (pk > worstPoke[limb]) {
						worstPoke[limb] = pk;
						dressed.writePng(out + "/body_" + p.name() + "_poke_" + COVER_NAMES[limb] + ".png");
					}
				}
			}
		}
		MeshRaster.contactSheet(bareFiles, 8, 0.55F, out + "/body_" + p.name() + "_bare.png");
		MeshRaster.contactSheet(dressedFiles, 8, 0.55F, out + "/body_" + p.name() + "_dressed.png");
		StringBuilder sb = new StringBuilder();
		for (int limb = 0; limb < COVER_NAMES.length; limb++) {
			sb.append(String.format(", %s %d", COVER_NAMES[limb], pokeTotal[limb]));
		}
		int inside = insideBare + insideDressed;
		System.out.printf("pose %-11s holes %5d  pokes %5d  inside %5d  stretch %.3f  seat %.3f  flat %6.1f deg  thick %.2f  (bare %5d, dressed %5d%s)%n",
			p.name(), holes, pokes, inside, mStretch, mSeat, mTurn, mThick, insideBare, insideDressed, sb.toString());
		if (worstHoles > 0) {
			System.out.println("    worst hole view: body_" + p.name() + "_holes_worst.png");
		}
		if (worstInside > 0) {
			System.out.println("    worst inside view (" + worstInside + " px, " + worstInsideView + "): body_" + p.name()
				+ "_inside_worst.png");
		}
		for (int limb = 0; limb < COVER_NAMES.length; limb++) {
			if (worstPoke[limb] > 0) {
				System.out.println("    worst " + COVER_NAMES[limb] + " view: body_" + p.name() + "_poke_" + COVER_NAMES[limb] + ".png");
			}
		}
		return new int[] {holes, pokes, inside};
	}

	/** "Stretch": the world length along a leg's back centre line -- the seat line, mesh x = 0, so the seat heights are in
	 * its z -- from the leg's row 0 down to row 8, mapped through the leg's LimbBlend at offset 0. Blocks; the pose line
	 * prints it over the standing pose's (1.0 = the line is neither longer nor shorter than standing). */
	static float stretchLine(LimbBlend blend, PartMesh leg) {
		float len = 0, px = 0, py = 0, pz = 0;
		for (int r = 0; r <= 32; r++) {
			int i = r * leg.ringSize() + L_BACKC;
			blend.map(leg.x(i), leg.row(i), leg.z(i), leg.nx(i), leg.ny(i), leg.nz(i), MAPPED);
			if (r > 0) {
				float dx = MAPPED[0] - px, dy = MAPPED[1] - py, dz = MAPPED[2] - pz;
				len += (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
			}
			px = MAPPED[0];
			py = MAPPED[1];
			pz = MAPPED[2];
		}
		return len;
	}

	/** "Thick": how full a thigh stays, seen from the side. For each point of its front centre line (rows 1..7), the
	 * nearest distance to its back centre line (rows 0..10), mapped through the leg's LimbBlend at offset 0; the smallest
	 * of those, in blocks. The pose line prints it over the standing pose's (1.0 = as full as standing; a thigh pinched by
	 * the hip's blend shows well under 1). */
	static float thickRef = 1;

	static float thickness(LimbBlend blend, PartMesh leg) {
		int ring = leg.ringSize();
		float[][] back = new float[41][3];
		for (int r = 0; r <= 40; r++) {
			int i = r * ring + L_BACKC;
			blend.map(leg.x(i), leg.row(i), leg.z(i), leg.nx(i), leg.ny(i), leg.nz(i), MAPPED);
			back[r][0] = MAPPED[0];
			back[r][1] = MAPPED[1];
			back[r][2] = MAPPED[2];
		}
		float least = Float.MAX_VALUE;
		for (int r = 4; r <= 28; r++) {
			int i = r * ring + L_FRONTC;
			blend.map(leg.x(i), leg.row(i), leg.z(i), leg.nx(i), leg.ny(i), leg.nz(i), MAPPED);
			float near = Float.MAX_VALUE;
			for (int q = 0; q < 40; q++) {
				near = Math.min(near, segment(MAPPED, back[q], back[q + 1]));
			}
			least = Math.min(least, near);
		}
		return least;
	}

	/** Distance from p to the segment a..b. */
	static float segment(float[] p, float[] a, float[] b) {
		float abx = b[0] - a[0], aby = b[1] - a[1], abz = b[2] - a[2];
		float apx = p[0] - a[0], apy = p[1] - a[1], apz = p[2] - a[2];
		float l2 = abx * abx + aby * aby + abz * abz;
		float t = l2 > 0 ? Math.max(0, Math.min(1, (apx * abx + apy * aby + apz * abz) / l2)) : 0;
		float dx = apx - abx * t, dy = apy - aby * t, dz = apz - abz * t;
		return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	/** How far a just-mapped point (MAPPED) is behind the plane through the pelvis centre whose normal is the pelvis's back
	 * (-pF): (pelvis - P) . pF, positive behind it. */
	static float behind(Rig j) {
		return (j.pelvis.x - MAPPED[0]) * j.pF.x + (j.pelvis.y - MAPPED[1]) * j.pF.y + (j.pelvis.z - MAPPED[2]) * j.pF.z;
	}

	/** "Seat": how far the seat's back surface reaches behind that plane -- the largest of it over the seat points, the
	 * torso's back face rows 9..12 and BOTH thighs' back faces rows 0..3, at offset 0. Blocks; the pose line prints it over
	 * the standing pose's (1.0 = the seat reaches no further back than standing). */
	static float seatBehind(Body b, SectionMapper mapper, Rig j) {
		float far = 0;
		for (int r = 36; r <= 48; r++) {
			for (int k = T_BACK0; k < T_BACK1; k++) {
				int i = r * b.torso.ringSize() + k;
				mapper.map(b.torso.x(i), b.torso.row(i), b.torso.z(i), b.torso.nx(i), b.torso.ny(i), b.torso.nz(i), MAPPED);
				far = Math.max(far, behind(j));
			}
		}
		far = Math.max(far, thighSeat(j, b.blendR, b.legR));
		far = Math.max(far, thighSeat(j, b.blendL, b.legL));
		return far;
	}

	/** The same over one thigh's back face, rows 0..3, through its LimbBlend. */
	static float thighSeat(Rig j, LimbBlend blend, PartMesh leg) {
		float far = 0;
		for (int r = 0; r <= 12; r++) {
			for (int k = L_BACK0; k < L_BACK1; k++) {
				int i = r * leg.ringSize() + k;
				blend.map(leg.x(i), leg.row(i), leg.z(i), leg.nx(i), leg.ny(i), leg.nz(i), MAPPED);
				far = Math.max(far, behind(j));
			}
		}
		return far;
	}

	/** Scratch for seatTurn: the back centre line's mapped points -- the torso's rows 9..12 (13) then one leg's rows 0..4
	 * (17): 30 points, so no allocation per pose. */
	static final float[] LINE = new float[90];

	/** "Flat": the sharpest single kink, in degrees, along the back centre line the torso and one leg share -- the torso's
	 * back centre from row 9 to row 12, then that leg's back centre from row 0 to row 4, every 0.25 px (the mesh's own row
	 * step), the largest angle between two consecutive segments. Note the torso's centre is over the centre line and a leg's over
	 * its thigh, so the polyline meets across ~2 px sideways at the join and that junction's kink is in the measurement too
	 * (the standing pose's value is its size). */
	static float seatTurn(Body b, SectionMapper mapper, boolean right) {
		LimbBlend blend = right ? b.blendR : b.blendL;
		PartMesh leg = right ? b.legR : b.legL;
		int n = 0;
		for (int r = 36; r <= 48; r++) {
			int i = r * b.torso.ringSize() + T_BACKC;
			mapper.map(b.torso.x(i), b.torso.row(i), b.torso.z(i), b.torso.nx(i), b.torso.ny(i), b.torso.nz(i), MAPPED);
			LINE[n++] = MAPPED[0];
			LINE[n++] = MAPPED[1];
			LINE[n++] = MAPPED[2];
		}
		for (int r = 0; r <= 16; r++) {
			int i = r * leg.ringSize() + L_BACKC;
			blend.map(leg.x(i), leg.row(i), leg.z(i), leg.nx(i), leg.ny(i), leg.nz(i), MAPPED);
			LINE[n++] = MAPPED[0];
			LINE[n++] = MAPPED[1];
			LINE[n++] = MAPPED[2];
		}
		float worst = 0;
		for (int v = 1; v * 3 + 3 < n; v++) {
			float ax = LINE[v * 3] - LINE[v * 3 - 3], ay = LINE[v * 3 + 1] - LINE[v * 3 - 2], az = LINE[v * 3 + 2]
				- LINE[v * 3 - 1];
			float bx = LINE[v * 3 + 3] - LINE[v * 3], by = LINE[v * 3 + 4] - LINE[v * 3 + 1], bz = LINE[v * 3 + 5] - LINE[v * 3 + 2];
			float la = (float) Math.sqrt(ax * ax + ay * ay + az * az), lb = (float) Math.sqrt(bx * bx + by * by + bz * bz);
			if (la < 1e-7F || lb < 1e-7F) {
				continue; // a repeated point has no direction: no kink measured there
			}
			float c = (ax * bx + ay * by + az * bz) / (la * lb);
			c = c < -1 ? -1 : (c > 1 ? 1 : c);
			worst = Math.max(worst, (float) Math.toDegrees(Math.acos(c)));
		}
		return worst;
	}

	/** A leg's heights: nothing on its front, and on its back the seat carried on down over the thigh from the torso (so the
	 * leg's top meets the torso's bottom with the same height, and the seat runs on down the back of the leg). */
	static PartMesh.Heights legHeights(boolean right) {
		return new PartMesh.Heights() {
			public float front(float s, float row) {
				return MALE != null ? MaleSurface.legFront(s, row, MALE.muscle) : 0;
			}

			public float back(float s, float row) {
				return MALE != null ? MaleSurface.legBack(s, row, right, MALE.muscle) : FigureSurface.seatOnLeg(s, row, right, SIZE, 0, 0, 1);
			}
		};
	}

	/** The arms' heights: the male body's biceps and triceps, none on the female figure. */
	static PartMesh.Heights armHeights() {
		if (MALE == null) {
			return null;
		}
		return new PartMesh.Heights() {
			public float front(float s, float row) {
				return MaleSurface.armFront(s, row, MALE.muscle);
			}

			public float back(float s, float row) {
				return MaleSurface.armBack(s, row, MALE.muscle);
			}
		};
	}

	/** The male body (null: the female figure, as before) and the arms' width (3: the figure's slim arm; 4: the male's). */
	static BodyProfile.Male MALE;
	static float ARM_W = 3;

	static float pw(float row, boolean human) {
		return MALE != null ? MALE.width(row) : BodyProfile.width(row, human);
	}

	static float pd(float row, boolean human) {
		return MALE != null ? MALE.depth(row) : BodyProfile.depth(row, human);
	}

	static float phip(boolean human) {
		return MALE != null ? MALE.hipWidth() : BodyProfile.hipWidth(human);
	}

	static float plw(float row, boolean human) {
		return MALE != null ? MALE.legWidth(row) : BodyProfile.legWidth(row, human);
	}

	static float pld(float row, boolean human) {
		return MALE != null ? MALE.legDepth(row) : BodyProfile.legDepth(row, human);
	}

	static float paw(float row, boolean human) {
		return MALE != null ? MALE.armWidth(row) : BodyProfile.armWidth(row, human);
	}

	/**
	 * Draws the whole posed body: bare (every part its own skin colour) or dressed (the game's layers over it -- hat 0.5 on the
	 * head, sleeves 0.25 on the arms, pants 0.5 on the legs, pants 0.5 and shirt 0.75 on the torso). Caps as BodyRig draws them
	 * with joinLimbs on: the legs' tops open into the torso, whose own bottom is capped on the skin and pants layers as a safety
	 * net (the shirt's hem at 0.75 stays open over them), and the rest of the body capped.
	 */
	static void drawPose(MeshRaster r, SectionMapper mapper, Body b, boolean dressed) {
		drawMapped(r, mapper, null, b.torsoS, b.torso, 0, true, true, SKIN_RGB, ID_SKIN);
		drawMapped(r, mapper, null, b.headS, b.head, 0, true, true, HEAD_RGB, ID_SKIN_HEAD);
		drawMapped(r, mapper, b.armBlendR, b.armRS, b.armR, 0, true, true, LIMB_RGB, ID_SKIN_ARM_R);
		drawMapped(r, mapper, b.armBlendL, b.armLS, b.armL, 0, true, true, LIMB_RGB, ID_SKIN_ARM_L);
		drawMapped(r, mapper, b.blendR, b.legRS, b.legR, 0, false, true, LEG_RGB, ID_SKIN_LEG_R);
		drawMapped(r, mapper, b.blendL, b.legLS, b.legL, 0, false, true, LEG_RGB, ID_SKIN_LEG_L);
		if (dressed) {
			// the torso's bottom cap on the pants too: the leg pants stand off the legs by the same 0.5
			drawMapped(r, mapper, null, b.torsoS, b.torso, PANTS, true, true, PANTS_RGB, ID_PANTS);
			drawMapped(r, mapper, null, b.torsoS, b.torso, SHIRT, true, false, SHIRT_RGB, ID_SHIRT);
			drawMapped(r, mapper, null, b.headS, b.head, HAT, true, true, HAT_RGB, ID_HAT);
			drawMapped(r, mapper, b.armBlendR, b.armRS, b.armR, SLEEVE, true, true, SHIRT_RGB, ID_SLEEVE);
			drawMapped(r, mapper, b.armBlendL, b.armLS, b.armL, SLEEVE, true, true, SHIRT_RGB, ID_SLEEVE);
			drawMapped(r, mapper, b.blendR, b.legRS, b.legR, LEG_PANTS, false, true, PANTS_RGB, ID_LEG_PANTS);
			drawMapped(r, mapper, b.blendL, b.legLS, b.legL, LEG_PANTS, false, true, PANTS_RGB, ID_LEG_PANTS);
		}
	}

	/** Draws one covering layer alone (its sleeve, pants leg or the hat) for a coverage mask: 0 right sleeve, 1 left sleeve,
	 * 2 right pants, 3 left pants, 4 hat. */
	static void drawCoverage(MeshRaster r, SectionMapper mapper, Body b, int limb) {
		switch (limb) {
			case 0 -> drawMapped(r, mapper, b.armBlendR, b.armRS, b.armR, SLEEVE, true, true, SHIRT_RGB, ID_SLEEVE);
			case 1 -> drawMapped(r, mapper, b.armBlendL, b.armLS, b.armL, SLEEVE, true, true, SHIRT_RGB, ID_SLEEVE);
			case 2 -> drawMapped(r, mapper, b.blendR, b.legRS, b.legR, LEG_PANTS, false, true, PANTS_RGB, ID_LEG_PANTS);
			case 3 -> drawMapped(r, mapper, b.blendL, b.legLS, b.legL, LEG_PANTS, false, true, PANTS_RGB, ID_LEG_PANTS);
			default -> drawMapped(r, mapper, null, b.headS, b.head, HAT, true, true, HAT_RGB, ID_HAT);
		}
	}

	/** Scratch for drawMapped (BodyRig's own pattern): the sections' floats, the mapped vertex, a quad's four corners --
	 * positions and normals in separate rings because MeshRaster.quad reads normals from [0..2] -- and the quad's running sums
	 * of its corners' positions and normals for the back-facing (inside) test. Positions and normals are separate because
	 * MeshRaster's quad() takes them that way; the sums are per-quad accumulators, reset when the quad is drawn, so nothing is
	 * allocated per vertex. */
	static final float[] SECTION_FLOATS = new float[13 * 16];
	static final float[] MAPPED = new float[6];
	static final float[][] QP = new float[4][3], QN = new float[4][3];
	static int qn;
	static float qnx, qny, qnz, qcx, qcy, qcz;

	/** The camera's eye in world blocks. MeshRaster keeps its own but does not expose it, and the inside test needs the
	 * direction from a quad to the eye, so it is recomputed here from the same arguments the camera was given. */
	static final float[] EYE = new float[3];

	/** Points a raster round the body at (yaw, pitch) and remembers where its eye is, for the inside test. */
	static void cameraAt(MeshRaster r, float yaw, float pitch) {
		// -Dpv.tx/ty/tz/dist: a close-up (a knee, an elbow) instead of the whole body
		float tx = Float.parseFloat(System.getProperty("pv.tx", "0")), ty = Float.parseFloat(System.getProperty("pv.ty", "0.25"));
		float tz = Float.parseFloat(System.getProperty("pv.tz", "0")), dist = Float.parseFloat(System.getProperty("pv.dist", "4.6"));
		r.camera(tx, ty, tz, dist, yaw, pitch, 30);
		float p = (float) Math.toRadians(Math.max(-89.9F, Math.min(89.9F, pitch))), y = (float) Math.toRadians(yaw);
		float cp = (float) Math.cos(p);
		EYE[0] = tx + dist * (float) Math.sin(y) * cp;
		EYE[1] = ty + dist * (float) Math.sin(p);
		EYE[2] = tz + dist * (float) Math.cos(y) * cp;
	}

	/** Sections into SectionMapper's float layout (13 floats each: centre, right, up, front, row); f must hold s.length * 13. */
	static void pack(Section[] s, float[] f) {
		for (int i = 0; i < s.length; i++) {
			Section x = s[i];
			int k = i * 13;
			f[k] = x.c.x;
			f[k + 1] = x.c.y;
			f[k + 2] = x.c.z;
			f[k + 3] = x.r.x;
			f[k + 4] = x.r.y;
			f[k + 5] = x.r.z;
			f[k + 6] = x.u.x;
			f[k + 7] = x.u.y;
			f[k + 8] = x.u.z;
			f[k + 9] = x.f.x;
			f[k + 10] = x.f.y;
			f[k + 11] = x.f.z;
			f[k + 12] = x.row;
		}
	}

	/**
	 * Draws one layer of a part's mesh, exactly as BodyRig.emitMapped does: the sections into a SectionMapper (or, for a joined
	 * leg, the mesh emitted through its LimbBlend instead -- blend non-null, whose sections are already set), every four
	 * vertices a quad into the raster. A quad whose average normal faces away from the camera (dot of that normal with the
	 * direction from the quad's centre to the eye, negative) is drawn in magenta under ID_INSIDE instead, so a pixel of it that
	 * survives the z-buffer is a pixel where the part's inside shows. Reuses its scratch, so nothing is allocated per vertex.
	 */
	static void drawMapped(MeshRaster r, SectionMapper mapper, LimbBlend blend, Section[] s, PartMesh mesh, float offset,
			boolean capTop, boolean capBottom, int rgb, int id) {
		if (blend == null) {
			pack(s, SECTION_FLOATS);
			mapper.set(SECTION_FLOATS, s.length);
		}
		qn = 0;
		qnx = qny = qnz = qcx = qcy = qcz = 0;
		mesh.emit(offset, capTop, capBottom, 16, 16, 8, (x, row, z, nx, ny, nz, u, v) -> {
			if (blend != null) {
				blend.map(x, row, z, nx, ny, nz, MAPPED);
			} else {
				mapper.map(x, row, z, nx, ny, nz, MAPPED);
			}
			float[] pos = QP[qn], nor = QN[qn];
			pos[0] = MAPPED[0];
			pos[1] = MAPPED[1];
			pos[2] = MAPPED[2];
			nor[0] = MAPPED[3];
			nor[1] = MAPPED[4];
			nor[2] = MAPPED[5];
			qnx += nor[0];
			qny += nor[1];
			qnz += nor[2];
			qcx += pos[0];
			qcy += pos[1];
			qcz += pos[2];
			if (++qn == 4) {
				// the quad's own GEOMETRIC normal (its diagonals' cross product, turned to agree with the smoothed normals): on a
				// closed surface a quad can only be seen from behind through a seam or an open end. The averaged vertex normals
				// misfire on cap rims, where they lean away from the flat cap.
				float ax = QP[2][0] - QP[0][0], ay = QP[2][1] - QP[0][1], az = QP[2][2] - QP[0][2];
				float bx = QP[3][0] - QP[1][0], by = QP[3][1] - QP[1][1], bz = QP[3][2] - QP[1][2];
				float gx = ay * bz - az * by, gy = az * bx - ax * bz, gz = ax * by - ay * bx;
				if (gx * qnx + gy * qny + gz * qnz < 0) {
					gx = -gx;
					gy = -gy;
					gz = -gz;
				}
				float dx = EYE[0] - qcx * 0.25F, dy = EYE[1] - qcy * 0.25F, dz = EYE[2] - qcz * 0.25F;
				float g = (float) Math.sqrt(gx * gx + gy * gy + gz * gz), dl = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
				// clearly facing away (past edge-on by more than ~1 degree: a silhouette quad seen edge-on is not a seam)
				boolean away = g > 1e-12F && gx * dx + gy * dy + gz * dz < -0.02F * g * dl;
				// the shirt's hem is open on purpose (it hangs over the pants): seeing up into it is not a seam
				int insideId = id == ID_SHIRT ? ID_INSIDE_HEM : ID_INSIDE;
				r.quad(QP[0], QP[1], QP[2], QP[3], QN[0], QN[1], QN[2], QN[3], away ? INSIDE_RGB : rgb, away ? insideId : id);
				qn = 0;
				qnx = qny = qnz = qcx = qcy = qcz = 0;
			}
		});
	}

	/** Background pixels fully surrounded by body pixels (all 8 neighbours drawn, interior only): a crack between parts or a
	 * missing cap. Counted on the bare render, where every part is drawn. */
	/** Seam pixels: the inside of a part showing (ID_INSIDE) with another such pixel next to it. A seam or an open end shows
	 * as a line or a patch; a lone pixel is the z-buffer deciding between two quads that meet at a silhouette seen edge-on. */
	static int countSeam(int[] ids, int w, int h) {
		int n = 0;
		for (int y = 1; y < h - 1; y++) {
			for (int x = 1; x < w - 1; x++) {
				if (ids[y * w + x] != ID_INSIDE) {
					continue;
				}
				boolean joined = false;
				for (int dy = -1; dy <= 1 && !joined; dy++) {
					for (int dx = -1; dx <= 1; dx++) {
						if ((dx != 0 || dy != 0) && ids[(y + dy) * w + x + dx] == ID_INSIDE) {
							joined = true;
							break;
						}
					}
				}
				if (joined) {
					n++;
				}
			}
		}
		return n;
	}

	static int countHoles(int[] ids, int w, int h) {
		int n = 0;
		for (int y = 1; y < h - 1; y++) {
			for (int x = 1; x < w - 1; x++) {
				int i = y * w + x;
				if (ids[i] != -1) {
					continue;
				}
				boolean enclosed = true;
				for (int dy = -1; dy <= 1 && enclosed; dy++) {
					for (int dx = -1; dx <= 1; dx++) {
						if (ids[i + dy * w + dx] == -1) {
							enclosed = false;
							break;
						}
					}
				}
				n += enclosed ? 1 : 0;
			}
		}
		return n;
	}

	/** The covered part's own skin showing inside its covering layer's coverage (the layer rendered alone first): a clip. */
	static int countPokes(int[] full, int[] cover, int skin) {
		int n = 0;
		for (int i = 0; i < full.length; i++) {
			if (cover[i] != -1 && full[i] == skin) {
				n++;
			}
		}
		return n;
	}
	/** A vector in blocks (the preview's world: x right, y up, z toward the back). WHY pure Java: BodyRig uses Minecraft's
	 * Vec3, which this offline check cannot import. */
	static final class V {
		final float x, y, z;

		V(float x, float y, float z) {
			this.x = x;
			this.y = y;
			this.z = z;
		}

		V add(V o) {
			return new V(x + o.x, y + o.y, z + o.z);
		}

		V subtract(V o) {
			return new V(x - o.x, y - o.y, z - o.z);
		}

		V scale(double s) {
			return new V((float) (x * s), (float) (y * s), (float) (z * s));
		}

		float dot(V o) {
			return x * o.x + y * o.y + z * o.z;
		}

		V cross(V o) {
			return new V(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x);
		}

		float lengthSqr() {
			return x * x + y * y + z * z;
		}

		V normalize() {
			float l = (float) Math.sqrt(lengthSqr());
			return l > 1.0E-9F ? new V(x / l, y / l, z / l) : new V(0, 1, 0);
		}

		V lerp(V o, double t) {
			return new V((float) (x + (o.x - x) * t), (float) (y + (o.y - y) * t), (float) (z + (o.z - z) * t));
		}
	}

	/** BodyRig.rot: v rotated about the axis k by a radians (Rodrigues' formula). */
	static V rot(V v, V k, double a) {
		double c = Math.cos(a), s = Math.sin(a), kd = k.dot(v);
		V kv = k.cross(v);
		return new V((float) (v.x * c + kv.x * s + k.x * kd * (1 - c)), (float) (v.y * c + kv.y * s + k.y * kd * (1 - c)),
			(float) (v.z * c + kv.z * s + k.z * kd * (1 - c)));
	}

	/** BodyRig.avg: the mean direction of two unit vectors (either one when they cancel). */
	static V avg(V a, V b) {
		V m = a.add(b);
		return m.lengthSqr() < 1.0E-8 ? a : m.normalize();
	}

	/** BodyRig.perp: any unit vector at right angles to u. */
	static V perp(V u) {
		V t = Math.abs(u.y) < 0.9 ? new V(0, 1, 0) : new V(1, 0, 0);
		return t.subtract(u.scale(t.dot(u))).normalize();
	}

	/** BodyRig.Section: one ring of a part -- its centre (blocks), right / up / front axes and the row in part pixels from the
	 * top. The right and front axes carry the part's width and depth shares as their scale (SectionMapper uses directions). */
	record Section(V c, V r, V u, V f, float row) {
	}

	/** The posed skeleton's points and frames: BodyRig.Joints for the angles the preview poses use (no twist, lean, head
	 * rotation or IK targets -- the limbs' joints come straight from their angles), plus the head's own frame at its base
	 * (PlayerRig's headBase / hR / hU / hF) and the legs' front hints (PlayerRig's kneePole: each leg part's own forward). */
	static final class Rig {
		V pelvis, mid, neck;
		V pR, pU, pF, cR, cU, cF, mR, mU, mF;
		V headBase, hR, hU, hF;
		V shoulderR, shoulderL, elbowR, elbowL, handR, handL, elbowPoleR, elbowPoleL;
		V hipR, hipL, kneeR, kneeL, footR, footL, kneePoleR, kneePoleL;
	}

	/**
	 * Poses the skeleton for a preview pose: the chest bent about the pelvis's right by `bend` (BodyRig.solve's chest math),
	 * the shoulders and hips where solve places them, and every limb joint from its angles -- the same joints solve's IK gives
	 * for a hand or foot placed along those directions.
	 */
	static Rig solve(Pose p) {
		// the two crouches come from the game's own model channels, not from these angles (solveCrouch)
		if (p.name().startsWith("crouch")) {
			return solveCrouch(p);
		}
		Rig j = new Rig();
		V u = new V(0, 1, 0), f = new V(0, 0, -1), r = f.cross(u).normalize(), down = new V(0, -1, 0);
		j.pelvis = new V(0, 0, 0);
		j.pR = r;
		j.pU = u;
		j.pF = f;
		j.cU = rot(u, r, -Math.toRadians(p.bend));
		j.cF = rot(f, r, -Math.toRadians(p.bend));
		j.cR = r;
		j.mid = u.scale(0.375);
		j.neck = j.mid.add(j.cU.scale(0.375));
		j.mU = avg(u, j.cU);
		j.mF = avg(f, j.cF);
		j.mR = j.mF.cross(j.mU).normalize();
		// the slim arm (3 px): the shoulder (4 + armWidth / 2) pixels to the side of the chest, as BodyRig.solve places it
		double armOff = (4 + ARM_W / 2.0) / 16.0;
		j.shoulderR = j.neck.add(j.cR.scale(armOff)).subtract(j.cU.scale(0.06));
		j.shoulderL = j.neck.subtract(j.cR.scale(armOff)).subtract(j.cU.scale(0.06));
		j.elbowPoleR = j.cF.scale(-1).add(j.cR.scale(0.3));
		j.elbowPoleL = j.cF.scale(-1).subtract(j.cR.scale(0.3));
		// an arm: the upper arm swings about the chest's right (+ forward), the elbow continues the same swing
		V dR = rot(down, j.cR, Math.toRadians(p.armR));
		j.elbowR = j.shoulderR.add(dR.scale(0.375));
		j.handR = j.elbowR.add(rot(down, j.cR, Math.toRadians(p.armR + p.elbowR)).scale(0.375));
		V dL = rot(down, j.cR, Math.toRadians(p.armL));
		j.elbowL = j.shoulderL.add(dL.scale(0.375));
		j.handL = j.elbowL.add(rot(down, j.cR, Math.toRadians(p.armL + p.elbowL)).scale(0.375));
		// a leg: the thigh swings about the pelvis's right (+ forward), abducts out to its own side about the pelvis's front,
		// and the knee bends the shin back by `knee`; the abduction is applied last so a split and a stride combine
		j.hipR = j.pelvis.add(r.scale(0.125));
		j.hipL = j.pelvis.subtract(r.scale(0.125));
		V tR = thigh(down, r, f, p.swingR, -p.abductR), tL = thigh(down, r, f, p.swingL, p.abductL);
		j.kneeR = j.hipR.add(tR.scale(0.375));
		j.footR = j.kneeR.add(thigh(down, r, f, p.swingR - p.kneeR, -p.abductR).scale(0.375));
		j.kneeL = j.hipL.add(tL.scale(0.375));
		j.footL = j.kneeL.add(thigh(down, r, f, p.swingL - p.kneeL, p.abductL).scale(0.375));
		// the pelvis turns under with the thighs in a deep bend, as BodyRig.pelvisFrame does (joined mesh body)
		float tilt = LimbBlend.pelvisTilt((float) j.pU.x, (float) j.pU.y, (float) j.pU.z, (float) j.pF.x, (float) j.pF.y, (float) j.pF.z,
			new float[] {(float) tR.x, (float) tR.y, (float) tR.z}, new float[] {(float) tL.x, (float) tL.y, (float) tL.z});
		if (tilt != 0) {
			double c = Math.cos(tilt), sn = Math.sin(tilt);
			V pu = j.pU.scale(c).subtract(j.pF.scale(sn)), pf = j.pF.scale(c).add(j.pU.scale(sn));
			j.pU = pu;
			j.pF = pf;
		}
		// these poses do not turn or pitch the head: it sits on the chest's frame at the neck (BodyRig's head sections read
		// the head frame), and the legs' front hint is the pelvis's front -- the game's own kneePole for a leg that has not
		// turned, and the tilted pF the preview's limb() has always been given
		j.headBase = j.neck;
		j.hR = j.cR;
		j.hU = j.cU;
		j.hF = j.cF;
		j.kneePoleR = j.pF;
		j.kneePoleL = j.pF;
		return j;
	}

	/** A leg's bone direction: `swing` degrees about the pelvis's right (+ forward), then `abduct` degrees about the pelvis's
	 * front, positive toward the wearer's left -- so the right leg passes -abduct and the left +abduct to swing out to its own
	 * side. */
	static V thigh(V down, V r, V f, float swing, float abduct) {
		return rot(rot(down, r, Math.toRadians(swing)), f, Math.toRadians(abduct));
	}

	/** One of the game's model parts as TacticalCrouchDebug poses it: its pivot in model px and its rotation in rad. WHY pure
	 * Java: the offline preview cannot import the model classes, and the tactical crouch is defined by these numbers alone.
	 * The model's frame is the game's (x toward the entity's LEFT, y DOWN, z toward its back, ground y = 24, forward -z), and
	 * the rotation is applied Rz * Ry * Rx -- ModelPart.translateAndRotate's rotationZYX, xRot turning a vector first. The
	 * points at() gives are model px, not blocks (V's unit); toWorld maps them over. */
	static final class Part {
		final float px, py, pz, xRot, yRot, zRot;

		Part(float px, float py, float pz, float xRot, float yRot, float zRot) {
			this.px = px;
			this.py = py;
			this.pz = pz;
			this.xRot = xRot;
			this.yRot = yRot;
			this.zRot = zRot;
		}

		/** R * (x, y, z): the part's rotation on a model-space direction (a unit vector stays unit; R is orthonormal). */
		V rot(float x, float y, float z) {
			double cx = Math.cos(xRot), sx = Math.sin(xRot);
			double y1 = y * cx - z * sx, z1 = y * sx + z * cx;
			double cy = Math.cos(yRot), sy = Math.sin(yRot);
			double x2 = x * cy + z1 * sy, z2 = z1 * cy - x * sy;
			double cz = Math.cos(zRot), sz = Math.sin(zRot);
			return new V((float) (x2 * cz - y1 * sz), (float) (x2 * sz + y1 * cz), (float) z2);
		}

		/** The pivot plus R * (x, y, z) in model px: where a point (x, y, z) px from the pivot lands (ModelPart's at()). */
		V at(float x, float y, float z) {
			V d = rot(x, y, z);
			return new V(px + d.x, py + d.y, pz + d.z);
		}
	}

	/** Model px (y down, x left, z back) to the preview's world: blocks, y up, x right, z toward the back, with the model's
	 * axes flipped onto the world's (the entity's right, model -x, lands on the world's +x like every preview pose) and
	 * `origin` -- a model point -- at the world's origin, the preview posing every body with its pelvis there. */
	static V toWorld(V m, V origin) {
		return new V((float) ((origin.x - m.x) / 16.0), (float) ((origin.y - m.y) / 16.0), (float) ((m.z - origin.z) / 16.0));
	}

	/** A model-space direction to the world's: the flip only (the / 16 is for points); orthonormal, so lengths and angles
	 * survive it. */
	static V toWorldDir(V d) {
		return new V(-d.x, -d.y, d.z).normalize();
	}

	/**
	 * The game's tactical crouch and crouch walk, built from the model channels TacticalCrouchDebug.reset() bakes instead of
	 * from preview angles: part pivots and rotations in the game's own model px / rad, every joint the same model point
	 * PlayerRig reads it from (the body part's pivot is the neck, the pelvis 12 px down it, the head's pivot the head's
	 * base; an arm's shoulder / elbow / hand hang cr px to the side and 2 / 4 / 10 px down the arm part; a leg's hip is its
	 * pivot, the knee 6 px down it, the foot 6 px further down the shin -- the shins being child parts of the legs,
	 * PlayerModelKneeMixin's), then mapped to the preview's world with the pelvis at the origin. The head, body, arms and
	 * legs are direct children of the model root, so their channels are absolute and the head carries no rotation of the
	 * pose's own (its live rotation is the player's camera). `walk` adds the walking stroke at its maximum
	 * (TacticalCrouchDebug.apply): the legs +-legSwing about the crouch angle, the shins counter-swinging 0.6 of it. The
	 * arms keep their crouch rotations -- the stroke's arm sway is a small time-dependent term (armSway 0.12 rad) the
	 * preview shows no frame of.
	 */
	static Rig solveCrouch(Pose p) {
		boolean walk = p.name().equals("crouchwalk");
		float stroke = walk ? 1F : 0F, legSwing = 0.30F, shinBend = 1.40F, cr = -0.5F;
		Part body = new Part(0, 10.54F, -4.4F, 0.9F, 0, 0);
		Part head = new Part(0, 10.54F, -4.4F, 0, 0, 0);
		Part armR = new Part(-5, 11.78F, -2.83F, -0.9F, 0, 0.55F);
		Part armL = new Part(5, 11.78F, -2.83F, -0.9F, 0, -0.55F);
		Part legR = new Part(-1.9F, 18, 5, -1.5708F + stroke * legSwing, 0, 0.04F);
		Part legL = new Part(1.9F, 18, 5, -1.5708F - stroke * legSwing, 0, -0.04F);
		// the shins pivot 6 px down the legs and bend about their own x: a shin's 6-px bone direction in the leg's frame is
		// the leg's rotation on Rx(shinBend) * (0, 6, 0), which is how PlayerRig composes the child's stack
		V shinR = new Part(0, 0, 0, shinBend - stroke * legSwing * 0.6F, 0, 0).rot(0, 6, 0);
		V shinL = new Part(0, 0, 0, shinBend + stroke * legSwing * 0.6F, 0, 0).rot(0, 6, 0);
		// PlayerRig's joints, in model px
		V neckM = body.at(0, 0, 0);
		V pelvisM = body.at(0, 12, 0);
		V midM = neckM.lerp(pelvisM, 0.5);
		V headBaseM = head.at(0, 0, 0);
		V shoulderRm = armR.at(cr, -2, 0), elbowRm = armR.at(cr, 4, 0), handRm = armR.at(cr, 10, 0);
		V shoulderLm = armL.at(-cr, -2, 0), elbowLm = armL.at(-cr, 4, 0), handLm = armL.at(-cr, 10, 0);
		V hipRm = legR.at(0, 0, 0), kneeRm = legR.at(0, 6, 0), footRm = kneeRm.add(legR.rot(shinR.x, shinR.y, shinR.z));
		V hipLm = legL.at(0, 0, 0), kneeLm = legL.at(0, 6, 0), footLm = kneeLm.add(legL.rot(shinL.x, shinL.y, shinL.z));
		// the frames and poles, in model space: the body's is the chest's and the mid's (PlayerRig sets them equal), the
		// head's is the head part's own, the poles the arm's and leg's own rotations on their raw axes
		V pRm = body.rot(-1, 0, 0), pUm = body.rot(0, -1, 0), pFm = body.rot(0, 0, -1);
		V hRm = head.rot(-1, 0, 0), hUm = head.rot(0, -1, 0), hFm = head.rot(0, 0, -1);
		V elbowPoleRm = armR.rot(0, 0, 1), elbowPoleLm = armL.rot(0, 0, 1);
		V kneePoleRm = legR.rot(0, 0, -1), kneePoleLm = legL.rot(0, 0, -1);
		Rig j = new Rig();
		j.pelvis = toWorld(pelvisM, pelvisM);
		j.mid = toWorld(midM, pelvisM);
		j.neck = toWorld(neckM, pelvisM);
		j.headBase = toWorld(headBaseM, pelvisM);
		// the chest and mid frames are the body's own, UNTILTED (PlayerRig sets c = m = p on the raw joints; the tilt
		// belongs to the pelvis frame alone, and torsoSections' lower half lerps between the two), the head's is the head
		// part's own, the legs' front hint each leg's OWN forward (BodyRig.meshLeg orients the sections by it)
		j.cR = j.mR = j.pR = toWorldDir(pRm);
		j.cU = j.mU = toWorldDir(pUm);
		j.cF = j.mF = toWorldDir(pFm);
		j.hR = toWorldDir(hRm);
		j.hU = toWorldDir(hUm);
		j.hF = toWorldDir(hFm);
		j.shoulderR = toWorld(shoulderRm, pelvisM);
		j.elbowR = toWorld(elbowRm, pelvisM);
		j.handR = toWorld(handRm, pelvisM);
		j.shoulderL = toWorld(shoulderLm, pelvisM);
		j.elbowL = toWorld(elbowLm, pelvisM);
		j.handL = toWorld(handLm, pelvisM);
		j.elbowPoleR = toWorldDir(elbowPoleRm);
		j.elbowPoleL = toWorldDir(elbowPoleLm);
		j.hipR = toWorld(hipRm, pelvisM);
		j.kneeR = toWorld(kneeRm, pelvisM);
		j.footR = toWorld(footRm, pelvisM);
		j.hipL = toWorld(hipLm, pelvisM);
		j.kneeL = toWorld(kneeLm, pelvisM);
		j.footL = toWorld(footLm, pelvisM);
		j.kneePoleR = toWorldDir(kneePoleRm);
		j.kneePoleL = toWorldDir(kneePoleLm);
		// the pelvis turns under with the thighs in a deep bend, as BodyRig.pelvisFrame does (joined mesh body), from the
		// raw (untilted) frame and both thighs; it is a function of dots and applied linearly, so doing it here in model
		// space is the same as doing it in world space after the mapping
		float tilt = LimbBlend.pelvisTilt(pUm.x, pUm.y, pUm.z, pFm.x, pFm.y, pFm.z,
			new float[] {kneeRm.x - hipRm.x, kneeRm.y - hipRm.y, kneeRm.z - hipRm.z},
			new float[] {kneeLm.x - hipLm.x, kneeLm.y - hipLm.y, kneeLm.z - hipLm.z});
		if (tilt != 0) {
			double c = Math.cos(tilt), sn = Math.sin(tilt);
			V pu = pUm.scale(c).subtract(pFm.scale(sn)), pf = pFm.scale(c).add(pUm.scale(sn));
			pUm = pu;
			pFm = pf;
		}
		j.pU = toWorldDir(pUm);
		j.pF = toWorldDir(pFm);
		// the sanity line, in model px (heights, offsets and angles survive the mapping): the head's top is 8 px above the
		// head's pivot, "the feet" the lower of the two foot joints (model y grows down), a knee's offset from the pelvis
		// is forward = -z and up = -y, and the torso's down is the body part's raw +y, before the tilt turns the frame
		float footY = Math.max(footRm.y, footLm.y);
		V downM = body.rot(0, 1, 0);
		V tRm = kneeRm.subtract(hipRm).normalize(), tLm = kneeLm.subtract(hipLm).normalize();
		System.out.printf("%s sanity: head top %.2f px above the feet, pelvis %.2f px above them; knee R %.2f fwd / %.2f up,"
				+ " knee L %.2f fwd / %.2f up of the pelvis; torso down to thigh %.1f / %.1f deg before the tilt;"
				+ " pelvisTilt %.1f deg%n",
			p.name(), footY - (headBaseM.y - 8), footY - pelvisM.y,
			pelvisM.z - kneeRm.z, pelvisM.y - kneeRm.y, pelvisM.z - kneeLm.z, pelvisM.y - kneeLm.y,
			Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, downM.dot(tRm))))),
			Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, downM.dot(tLm))))), Math.toDegrees(tilt));
		return j;
	}

	/** A posed whole body: the PartMeshes (built once per pose, shared by all its layers), every part's sections, and the two
	 * LimbBlends that place the legs (BodyRig.meshLeg's joined path). */
	static final class Body {
		final PartMesh torso, head, armR, armL, legR, legL;
		final Section[] torsoS, headS, armRS, armLS, legRS, legLS;
		final LimbBlend blendR = new LimbBlend(), blendL = new LimbBlend();
		/** The arms' blends (BodyRig.meshArm's joined path): the top flat on the shoulder, turning about the pivot. */
		final LimbBlend armBlendR = new LimbBlend().zones(LimbBlend.ARM_START, LimbBlend.ARM_END, LimbBlend.ARM_START, LimbBlend.ARM_END,
			LimbBlend.ARM_PIVOT), armBlendL = new LimbBlend().zones(LimbBlend.ARM_START, LimbBlend.ARM_END, LimbBlend.ARM_START,
			LimbBlend.ARM_END, LimbBlend.ARM_PIVOT);
		final float[] armFrameR = new float[12], armFrameL = new float[12];
		final float[] frameR = new float[12], frameL = new float[12];

		Body(PartMesh torso, PartMesh head, PartMesh armR, PartMesh armL, PartMesh legR, PartMesh legL, Rig j, boolean human) {
			this.torso = torso;
			this.head = head;
			this.armR = armR;
			this.armL = armL;
			this.legR = legR;
			this.legL = legL;
			torsoS = torsoSections(j, human);
			// the head on its own frame's base (BodyRig's head sections read the head frame there), rows 0 and 8 as BodyRig
			// places it: row 0 half a block above the base, row 8 on it
			headS = new Section[] {new Section(j.headBase.add(j.hU.scale(0.5)), j.hR, j.hU, j.hF, 0),
				new Section(j.headBase, j.hR, j.hU, j.hF, 8)};
			armRS = armSections(j, true, human);
			armLS = armSections(j, false, human);
			legRS = legSections(j, true, human);
			legLS = legSections(j, false, human);
			setBlend(frameR, blendR, j, legRS, true, human);
			setBlend(frameL, blendL, j, legLS, false, human);
			setArmBlend(armFrameR, armBlendR, j, armRS, true);
			setArmBlend(armFrameL, armBlendL, j, armLS, false);
		}
	}

	/** One leg's LimbBlend, exactly as BodyRig.meshLeg sets it: the body frame is the pelvis at the leg's socket -- LEG_SOCKET *
	 * hipWidth pixels to the side of the pelvis, so the two legs' tops tile the torso's bottom -- with the pelvis's own right /
	 * up / front axes, and the leg's own (unjoined) sections. LimbBlend.set copies both, so the shared scratch is safe. */
	static void setBlend(float[] frame, LimbBlend blend, Rig j, Section[] leg, boolean right, boolean human) {
		V socket = j.pelvis.add(j.pR.scale((right ? 1 : -1) * LEG_SOCKET * phip(human) / 16.0));
		frame[0] = (float) socket.x;
		frame[1] = (float) socket.y;
		frame[2] = (float) socket.z;
		frame[3] = (float) j.pR.x;
		frame[4] = (float) j.pR.y;
		frame[5] = (float) j.pR.z;
		frame[6] = (float) j.pU.x;
		frame[7] = (float) j.pU.y;
		frame[8] = (float) j.pU.z;
		frame[9] = (float) j.pF.x;
		frame[10] = (float) j.pF.y;
		frame[11] = (float) j.pF.z;
		pack(leg, SECTION_FLOATS);
		if (MALE != null) {
			// the male body's legs (BodyRig.meshLeg's MALE_BLEND)
			blend.legZones(LimbBlend.FRONT_START, LimbBlend.MALE_FRONT_END, LimbBlend.MALE_BACK_START, LimbBlend.MALE_BACK_END);
		}
		blend.set(frame, SECTION_FLOATS, leg.length, 2 * pld(0, human));
	}

	/** BodyRig.torso's human-mode sections: a section every row, centres top -> mid -> pelvis, frames chest -> mid -> pelvis,
	 * right and front scaled by the profile's width and depth shares. */
	static Section[] torsoSections(Rig j, boolean human) {
		Section[] s = new Section[13];
		for (int row = 0; row <= 12; row++) {
			boolean upper = row <= 6;
			double t = upper ? row / 6.0 : (row - 6) / 6.0;
			V c = upper ? j.neck.lerp(j.mid, t) : j.mid.lerp(j.pelvis, t);
			V r = (upper ? j.cR.lerp(j.mR, t) : j.mR.lerp(j.pR, t)).normalize();
			V u = (upper ? j.cU.lerp(j.mU, t) : j.mU.lerp(j.pU, t)).normalize();
			V f = (upper ? j.cF.lerp(j.mF, t) : j.mF.lerp(j.pF, t)).normalize();
			s[row] = new Section(c, r.scale(pw(row, human)), u, f.scale(pd(row, human)), row);
		}
		return s;
	}

	/** An arm's sections (shoulder to hand), joined to the chest as BodyRig.armSections does with joinLimbs on: the arm's top
	 * socket at the torso's top, (4 + armWidth / 2) pixels to the side, turning about the point 2 pixels below its top. */
	static Section[] armSections(Rig j, boolean right, boolean human) {
		// unjoined: the arm's LimbBlend carries its top onto the shoulder (BodyRig.meshArm's joined path)
		Section[] s = right ? limb(j.shoulderR, j.elbowR, j.handR, j.elbowPoleR.scale(-1))
			: limb(j.shoulderL, j.elbowL, j.handL, j.elbowPoleL.scale(-1));
		return shapeLimb(s, false, human);
	}

	/** An arm's LimbBlend as BodyRig.meshArm sets it: the chest frame at the shoulder socket ((4 + 1.5) px to the side of the
	 * torso's top, the slim arm), the arm's own sections. */
	static void setArmBlend(float[] frame, LimbBlend blend, Rig j, Section[] arm, boolean right) {
		V socket = j.neck.add(j.cR.scale((right ? 1 : -1) * (4 + ARM_W / 2.0) / 16.0));
		frame[0] = (float) socket.x;
		frame[1] = (float) socket.y;
		frame[2] = (float) socket.z;
		frame[3] = (float) j.cR.x;
		frame[4] = (float) j.cR.y;
		frame[5] = (float) j.cR.z;
		frame[6] = (float) j.cU.x;
		frame[7] = (float) j.cU.y;
		frame[8] = (float) j.cU.z;
		frame[9] = (float) j.cF.x;
		frame[10] = (float) j.cF.y;
		frame[11] = (float) j.cF.z;
		pack(arm, SECTION_FLOATS);
		blend.set(frame, SECTION_FLOATS, arm.length, 2);
	}

	/** A leg's sections (hip to foot) exactly as BodyRig.meshLeg's joined path builds them: the leg hanging from its own hip
	 * pivot, oriented by the leg's OWN forward (its kneePole -- for the preview's unturned-leg poses that is the pelvis's
	 * front, and for the crouch each leg part's rotated forward), NOT joined() -- LimbBlend carries it onto the pelvis
	 * instead (see Body.setBlend), so the top ring lands on the torso's bottom ring point for point at row 0. */
	static Section[] legSections(Rig j, boolean right, boolean human) {
		Section[] s = right ? limb(j.hipR, j.kneeR, j.footR, j.kneePoleR) : limb(j.hipL, j.kneeL, j.footL, j.kneePoleL);
		return shapeLimb(s, true, human);
	}

	/**
	 * The limb's first rows bent from the body's frame (r, u, f) into the limb's own: at row 0 the limb sits on the body at
	 * socket (its top, hanging along the body's frame), by row `rows` it is the limb, in between its centre runs on a smooth
	 * arc (a Hermite curve between the two ends' directions) and each cross-section stays square to that arc, so the surface
	 * sweeps round the bend instead of being dragged through it. pivot: the point the limb turns about, pivotRow pixels down it
	 * (the arm's 2, the leg's 0). tilt: the share of a forward / back swing (about the body's right axis) the top itself takes:
	 * an arm's top is only 2 pixels above its pivot, and a bend that turns the whole swing below it has too tight a radius for
	 * the arm's 2-pixel half-depth, so the inside of the bend would fold over itself; tilted part of the way (a shoulder rises
	 * when the arm is raised) the bend stays wider than the arm. The sections from `rows` on (elbow, knee) stay as they are.
	 */
	/** As BodyRig's. */
	static final float ARM_JOIN_ROWS = 4F;
	static final double ARM_TILT = 0.55;

	/**
	 * The limb's first rows bent from the body's frame (r, u, f) into the limb's own: at row 0 the limb sits on the body at
	 * socket (its top, hanging along the body's frame), by row `rows` it is the limb, in between its centre runs on a smooth
	 * arc (a Hermite curve between the two ends' directions) and each cross-section stays square to that arc, so the surface
	 * sweeps round the bend instead of being dragged through it. pivot: the point the limb turns about, pivotRow pixels down it
	 * (the arm's 2, the leg's 0). tilt: the share of a forward / back swing (about the body's right axis) the top itself takes:
	 * an arm's top is only 2 pixels above its pivot, and a bend that turns the whole swing below it has too tight a radius for
	 * the arm's 2-pixel half-depth, so the inside of the bend would fold over itself; tilted part of the way (a shoulder rises
	 * when the arm is raised) the bend stays wider than the arm. The sections from `rows` on (elbow, knee) stay as they are.
	 */
	static Section[] join(Section[] s, V socket, V pivot, float pivotRow, V r, V u, V f, float rows, double tilt) {
		Section top = s[0];
		V u0 = u, f0 = f;
		if (tilt > 0) {
			// the limb's swing seen in the body's up / front plane, and the top's share of it
			double cu = top.u.dot(u), cf = top.u.dot(f);
			double len = Math.sqrt(cu * cu + cf * cf);
			if (len > 1e-3) {
				double a = tilt * Math.atan2(cf, cu) * Math.min(1, len / 0.5);
				double ca = Math.cos(a), sa = Math.sin(a);
				u0 = u.scale(ca).add(f.scale(sa)).normalize();
				f0 = f.scale(ca).subtract(u.scale(sa)).normalize();
			}
		}
		// the arc's ends: the socket heading down the (tilted) body, and the limb at `rows` heading down the limb
		V p1 = pivot.add(top.u.scale((pivotRow - rows) / 16.0));
		V d0 = u0.scale(-1), d1 = top.u.scale(-1);
		double chord = Math.sqrt(p1.subtract(socket).lengthSqr());
		double cos = Math.max(-1, Math.min(1, d0.dot(d1)));
		double turn = Math.acos(cos);
		// tangent length for a circular arc through the turn (4 tan(turn / 4) R), the chord itself when nearly straight
		double m = turn < 1e-3 ? chord : 4 * Math.tan(turn / 4) * chord / (2 * Math.sin(turn / 2));
		m = Math.min(m, chord * 2.5);
		V t0 = d0.scale(m), t1 = d1.scale(m);
		int steps = Math.max(2, Math.round(rows * 2));
		java.util.List<Section> out = new java.util.ArrayList<>();
		for (int i = 0; i < steps; i++) {
			float row = rows * i / steps;
			double t = (double) i / steps;
			double h00 = 2 * t * t * t - 3 * t * t + 1, h10 = t * t * t - 2 * t * t + t, h01 = -2 * t * t * t + 3 * t * t, h11 = t * t * t - t * t;
			V c = socket.scale(h00).add(t0.scale(h10)).add(p1.scale(h01)).add(t1.scale(h11));
			// the arc's direction here: the cross-section's up is against it
			double g00 = 6 * t * t - 6 * t, g10 = 3 * t * t - 4 * t + 1, g01 = -6 * t * t + 6 * t, g11 = 3 * t * t - 2 * t;
			V dir = socket.scale(g00).add(t0.scale(g10)).add(p1.scale(g01)).add(t1.scale(g11));
			V uu = dir.lengthSqr() < 1.0E-12 ? u0.lerp(top.u, t) : dir.scale(-1);
			if (uu.lengthSqr() < 1.0E-12) {
				uu = top.u;
			}
			uu = uu.normalize();
			V ff = f0.lerp(top.f, t);
			ff = ff.subtract(uu.scale(ff.dot(uu)));
			if (ff.lengthSqr() < 1.0E-6) {
				ff = top.f.subtract(uu.scale(top.f.dot(uu)));
			}
			ff = ff.lengthSqr() < 1.0E-8 ? perp(uu) : ff.normalize();
			out.add(new Section(c, ff.cross(uu).normalize(), uu, ff, row));
		}
		for (Section x : s) {
			if (x.row >= rows) {
				out.add(x);
			}
		}
		return out.toArray(new Section[0]);
	}

	/** BodyRig.limb: a limb from a (top) through the joint b to c -- straight along each bone, and a section at the joint
	 * halfway between the two bones' directions, so it bends smoothly instead of folding. */
	static Section[] limb(V a, V b, V c, V frontHint) {
		// as BodyRig.limb: the lower bone's frame is the upper one's turned by the joint's bend (BodyRig.bend)
		V u1 = a.subtract(b).normalize(), u2 = b.subtract(c).normalize();
		V f1 = frontHint.subtract(u1.scale(frontHint.dot(u1)));
		f1 = f1.lengthSqr() < 1.0E-8 ? perp(u1) : f1.normalize();
		V r1 = f1.cross(u1).normalize();
		V axis = u1.cross(u2);
		double sin = Math.sqrt(axis.lengthSqr()), cos = u1.dot(u2);
		axis = sin < 1.0E-6 ? r1 : axis.scale(1 / sin);
		double turn = Math.atan2(sin, cos);
		V f2 = rot(f1, axis, turn);
		f2 = f2.subtract(u2.scale(f2.dot(u2)));
		f2 = f2.lengthSqr() < 1.0E-8 ? perp(u2) : f2.normalize();
		V um = rot(u1, axis, turn / 2).normalize();
		V fm = rot(f1, axis, turn / 2);
		fm = fm.subtract(um.scale(fm.dot(um)));
		fm = fm.lengthSqr() < 1.0E-8 ? perp(um) : fm.normalize();
		V r2 = f2.cross(u2).normalize(), rm = fm.cross(um).normalize();
		return new Section[] {new Section(a, r1, u1, f1, 0), new Section(a.lerp(b, 4 / 6.0), r1, u1, f1, 4),
			new Section(b, rm, um, fm, 6), new Section(b.lerp(c, 2 / 6.0), r2, u2, f2, 8), new Section(c, r2, u2, f2, 12)};
	}

	/** BodyRig.shapeLimb: the sections' right and front scaled by the limb's profile at each row (human mode), so the mesh takes
	 * the limb's shape; the mapper uses the axes' directions, so only the scale matters. */
	static Section[] shapeLimb(Section[] s, boolean leg, boolean human) {
		if (!human) {
			return s;
		}
		Section[] out = new Section[s.length];
		for (int i = 0; i < s.length; i++) {
			Section x = s[i];
			float w = leg ? plw(x.row, human) : paw(x.row, human);
			float d = leg ? pld(x.row, human) : paw(x.row, human);
			out[i] = new Section(x.c, x.r.scale(w), x.u, x.f.scale(d), x.row);
		}
		return out;
	}
	/** World: x right, y up (= -row), z toward the back; pixels. */
	static void drawLayer(MeshRaster r, PartMesh mesh, float offset, int rgb, int id) {
		List<float[]> quad = new ArrayList<>();
		int[] q = {0};
		int ring = mesh.ringSize(), sides = ring * (mesh.rows() - 1);
		mesh.emit(offset, true, true, 16, 16, 8, (x, row, z, nx, ny, nz, u, v) -> {
			quad.add(new float[] {x, -row, z, nx, -ny, nz});
			if (quad.size() == 4) {
				float[] a = quad.get(0), b = quad.get(1), c = quad.get(2), d = quad.get(3);
				int col = rgb;
				// the skin's crease shading (BodyRig.creaseMale), the quad's four corners averaged
				if (id == ID_SKIN && q[0] < sides) {
					int rr = q[0] / ring, k = q[0] % ring, k1 = (k + 1) % ring;
					float cr = (mesh.crease(rr * ring + k) + mesh.crease(rr * ring + k1) + mesh.crease((rr + 1) * ring + k)
						+ mesh.crease((rr + 1) * ring + k1)) / 4;
					col = creased(rgb, cr);
				}
				q[0]++;
				r.quad(new float[] {a[0], a[1], a[2]}, new float[] {b[0], b[1], b[2]}, new float[] {c[0], c[1], c[2]},
					new float[] {d[0], d[1], d[2]}, new float[] {a[3], a[4], a[5]}, new float[] {b[3], b[4], b[5]},
					new float[] {c[3], c[4], c[5]}, new float[] {d[3], d[4], d[5]}, col, id);
				quad.clear();
			}
		});
	}

	/** BodyRig.creaseMale's darkening and warm tint (its MALE_CREASE 0.2, _G 0.06, _B 0.12), for the preview's skin. */
	static int creased(int rgb, float amount) {
		if (!(amount > 0)) {
			return rgb;
		}
		float k = 1 - 0.2F * amount;
		int r = Math.round((rgb >> 16 & 0xFF) * k), g = Math.round((rgb >> 8 & 0xFF) * k * (1 - 0.06F * amount)),
			b = Math.round((rgb & 0xFF) * k * (1 - 0.12F * amount));
		return r << 16 | g << 8 | b;
	}

	static void drawBody(MeshRaster r, PartMesh mesh, boolean human, boolean dressed) {
		drawLayer(r, mesh, 0, SKIN_RGB, ID_SKIN);
		if (dressed) {
			drawLayer(r, mesh, PANTS, PANTS_RGB, ID_PANTS);
			drawLayer(r, mesh, SHIRT, SHIRT_RGB, ID_SHIRT);
		}
		// head 8 x 8 x 8 above the shoulders
		box(r, 0, 4, 0, 4, 4, 4, LIMB_RGB);
		// legs: tops under the hips at the same sockets the posed body uses, shaped by the profile (12 px long, sampled every 2 px)
		float hip = phip(human);
		for (int side = -1; side <= 1; side += 2) {
			float cx = side * LEG_SOCKET * hip;
			for (int row = 0; row < 12; row += 2) {
				float w0 = 2 * plw(row, human), d0 = 2 * pld(row, human);
				box(r, cx, -12 - row - 1, 0, w0, 1, d0, dressed ? PANTS_RGB : LIMB_RGB);
			}
			// arms (slim, 3 px) hanging at the sides
			for (int row = 0; row < 12; row += 2) {
				float w = ARM_W / 2 * paw(row, human);
				box(r, side * (4 * pw(0, human) + ARM_W / 2), -row - 1, 0, w, 1, 2 * paw(row, human),
					dressed && row < 6 ? SHIRT_RGB : LIMB_RGB);
			}
		}
	}

	/** An axis-aligned box centred at (cx, cy, cz) with half sizes (hx, hy, hz). */
	static void box(MeshRaster r, float cx, float cy, float cz, float hx, float hy, float hz, int rgb) {
		float[][] c = new float[8][];
		for (int i = 0; i < 8; i++) {
			c[i] = new float[] {cx + ((i & 1) == 0 ? -hx : hx), cy + ((i & 2) == 0 ? -hy : hy), cz + ((i & 4) == 0 ? -hz : hz)};
		}
		int[][] faces = {{0, 1, 3, 2}, {4, 6, 7, 5}, {0, 4, 5, 1}, {2, 3, 7, 6}, {0, 2, 6, 4}, {1, 5, 7, 3}};
		float[][] ns = {{0, 0, -1}, {0, 0, 1}, {0, -1, 0}, {0, 1, 0}, {-1, 0, 0}, {1, 0, 0}};
		for (int f = 0; f < 6; f++) {
			int[] q = faces[f];
			float[] n = ns[f];
			r.quad(c[q[0]], c[q[1]], c[q[2]], c[q[3]], n, n, n, n, rgb, ID_LIMB);
		}
	}
}