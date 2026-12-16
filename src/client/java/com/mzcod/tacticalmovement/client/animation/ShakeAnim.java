package com.mzcod.tacticalmovement.client.animation;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.HashSet;
import java.util.Set;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * Shake (/shake, 18+): the local player bends over at the hips and shakes it.
 *
 * The held pose is the "shake" pose of FigurePoses (a deep squat with the legs spread, the torso folded forward over the
 * thighs, the seat out and up, the hands planted on the thighs, the head cranked up to look back), so it blends in and
 * out and ends on movement exactly like the debug poses do. This class layers the beat on top of it, once a frame from
 * the model's setupAnim (after FigurePoses.apply): the pelvis drives the whole beat — the seat pumps up and down and
 * thrusts back and forth, the sway circles them — while the torso counter-rotates so the upper body stays planted and
 * the knees simply absorb the drop. The phase comes from the render state's (interpolated)
 * age in ticks, so every draw of the player in a frame shows the same beat and it never stutters with the frame rate.
 *
 * Everything is scaled by the pose's blend weight, so the shake fades in and out with the pose instead of popping, and
 * the amplitudes are live-tunable (they are public statics, e.g. via the dev client's "#set animation.ShakeAnim bounce 2").
 * Data-driven per entity id like FigurePoses, so a server could drive it for other players later; the command poses the
 * local player only and moves the camera to third person back, so the shake can actually be watched.
 */
public final class ShakeAnim {
	// ---- tuning (radians / model pixels per beat; the beat itself is cyclesPerTick) ----
	/** Beats per tick: 0.15 is about 3 shakes a second. */
	public static float cyclesPerTick = 0.15F;
	/** The pelvis' pump (model px; the seat drives the whole beat up and down). */
	public static float bounce = 2.6F;
	/** How much deeper the torso folds as the hips drop (root xRot; small, so the torso stays planted in space). */
	public static float fold = 0.10F;
	/** The torso's counter-rotation (root xRot; the head rides the bounce but the torso folds back down against it, so
	 *  the seat does the moving and the upper body stays put — the head cancels to roughly a quarter of the seat's travel). */
	public static float hold = 0.20F;
	/** The sideways sway of the hips (root zRot), a quarter cycle off the bounce so the hips circle. */
	public static float sway = 0.16F;
	/** The fore/aft thrust of the hips (model px; the seat pushes back (+z) as the hips drop and rides forward as they rise). */
	public static float thrust = 1.4F;
	/** Both thighs pump with the hips a touch (they swing further forward as the hips drop). */
	public static float kneePump = 0.06F;
	/** The shins bend more as the hips drop and stretch as they rise (the knees are the squat's shock absorbers). */
	public static float shinPump = 0.22F;
	/** The arms (planted on the thighs) press a touch harder on the beat. */
	public static float armPump = 0.02F;
	/** The head cranks a touch more against the fold on the beat. */
	public static float headBob = 0.0F;

	private static final Set<Integer> ACTIVE = new HashSet<>();

	private ShakeAnim() {
	}

	/** Puts a player (entity id) into the shake: the held pose plus the beat. */
	public static void start(int id) {
		ACTIVE.add(id);
		FigurePoses.start(id, "shake", false);
	}

	/** Lets the shake blend out (the pose system eases it from whatever weight it had). */
	public static void stop(int id) {
		ACTIVE.remove(id);
		FigurePoses.stop(id);
	}

	public static boolean isActive(int id) {
		return ACTIVE.contains(id);
	}

	/**
	 * Layers the beat on the posed model, after FigurePoses.apply (PlayerModelMixin): the root's bounce, fold, sway and
	 * fore/aft thrust on top of the pose's own tilt (the hip region dominates), the knees, shins, arms and head following
	 * a touch. All scaled by the pose's blend weight, so it fades in and out with the pose.
	 */
	public static void apply(AvatarRenderState state, PlayerModel m) {
		if (!ACTIVE.contains(state.id)) {
			return;
		}
		float w = FigurePoses.weightOf(state.id);
		if (w <= 0.001F) {
			return;
		}
		ModelPart root = m.root();
		float ph = state.ageInTicks * cyclesPerTick * (float) (Math.PI * 2);
		float s = Mth.sin(ph); // + = the hips at the top of the bounce
		float c = Mth.cos(ph); // the sway a quarter cycle off: the hips circle
		// the pelvis drives everything: the seat pumps up and down (model y is down: up is negative, so s < 0 = hips
		// dropping = root.y increases), thrusts back and forth (s < 0 = hips dropping = seat pushed back = +z), sways in
		// a circle, and the torso counter-rotates against the bounce (hold) so the upper body stays planted in space
		// while the seat does the moving
		root.y -= bounce * s * w;
		root.xRot += (hold - fold) * s * w;
		root.zRot += sway * c * w;
		root.z += thrust * -s * w;
		// the limbs only absorb the beat: as they drop (s < 0) the thighs swing a touch further forward (more negative),
		// the shins bend more (more positive — the knees take the drop) and the arms press a touch harder on the thighs
		m.rightLeg.xRot += kneePump * s * w;
		m.leftLeg.xRot += kneePump * s * w;
		ModelPart shinR = m.rightLeg.getChild("right_shin");
		ModelPart shinL = m.leftLeg.getChild("left_shin");
		if (shinR != null) {
			shinR.xRot -= shinPump * s * w;
		}
		if (shinL != null) {
			shinL.xRot -= shinPump * s * w;
		}
		m.rightArm.xRot += armPump * s * w;
		m.leftArm.xRot += armPump * s * w;
		m.head.xRot += headBob * s * w;
	}

	/** /shake [on|off]: the shake on the local player (others see nothing: local, like the debug poses). */
	public static LiteralArgumentBuilder<FabricClientCommandSource> command() {
		return ClientCommands.literal("shake")
			.requires(source -> source.getPlayer() != null)
			.executes(ctx -> toggle(ctx.getSource(), true))
			.then(ClientCommands.literal("on").executes(ctx -> toggle(ctx.getSource(), true)))
			.then(ClientCommands.literal("off").executes(ctx -> toggle(ctx.getSource(), false)));
	}

	private static int toggle(FabricClientCommandSource src, boolean on) {
		var player = src.getPlayer();
		if (player == null) {
			return 0;
		}
		int id = player.getId();
		if (on == isActive(id)) {
			src.sendFeedback(Component.literal(on ? "shake: already on" : "shake: not on"));
			return 1;
		}
		if (on) {
			start(id);
			// third person back, so the shake can actually be watched
			Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
			src.sendFeedback(Component.literal("shake: on (move, jump or /shake off ends it)"));
		} else {
			stop(id);
			src.sendFeedback(Component.literal("shake: off"));
		}
		return 1;
	}
}