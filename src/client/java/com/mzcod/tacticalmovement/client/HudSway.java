package com.mzcod.tacticalmovement.client;

import com.mzcod.tacticalmovement.client.animation.SwordSway;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import org.joml.Matrix3x2f;

// The zombies HUD moves with the player, like it is on a visor rather than painted on the screen:
//  * looking around, it trails behind the turn (turn right and it lags to the left) and springs back when the view stops
//  * walking, it bobs on the same clock as the camera and the hands (SwordSway): a sway side to side and a dip each step;
//    off with Minecraft's View Bobbing setting
//  * hit, it shakes: a quick shudder, harder for a bigger hit (PlayerHud.hitShake)
//  * low on health (or downed), it wavers just a little as if seen through water: each element drifts, stretches and leans
//    on its own slow beat, more the lower the health
// One offset a frame (gui px); each of the mod's corner elements is drawn shifted by it (wrap). Full-screen overlays (the
// blood on the edges, screen effects) and the crosshair stay put.
public final class HudSway {
	/** gui px of trail per degree a second of turning, and the most it trails (gui px). */
	private static final float LOOK_X = 0.018F, LOOK_Y = 0.014F, MAX_X = 8.0F, MAX_Y = 6.0F;
	/** How quickly it follows the turn / springs back (per second). */
	private static final float FOLLOW = 9.0F;
	/** The walking bob's size (gui px at walking speed). */
	private static final float BOB_X = 2.4F, BOB_Y = 2.8F;

	/** Low health's waver: how far each element drifts (gui px), stretches and leans (fractions), at full wateriness. */
	private static final float WATER_DRIFT = 1.4F, WATER_STRETCH = 0.006F, WATER_LEAN = 0.006F;

	private static float lookX, lookY, x, y, water;
	private static int SEEDS;
	private static float lastYaw = Float.NaN, lastPitch;
	private static long lastFrame;

	private HudSway() {
	}

	/**
	 * An element drawn shifted by the sway (and shaken by hits, and watery when low); snap: by whole gui pixels and with no
	 * stretching (for elements with a 3D picture, which cannot follow fractions or a stretch).
	 */
	public static HudElement wrap(HudElement element, boolean snap) {
		final float seed = SEEDS++ * 1.7F;
		return (g, delta) -> {
			update();
			var pose = g.pose();
			pose.pushMatrix();
			float wx = x, wy = y;
			if (water > 0.005F) {
				// low health: it wavers as if seen through water, each element on its own slow beat, round the screen's middle
				float t = System.nanoTime() / 1.0E9F + seed;
				wx += water * WATER_DRIFT * Mth.sin(t * 0.83F);
				wy += water * WATER_DRIFT * 0.7F * Mth.sin(t * 1.07F + 1.3F);
				if (!snap) {
					float cx = g.guiWidth() / 2.0F, cy = g.guiHeight() / 2.0F;
					float sx = 1 + water * WATER_STRETCH * Mth.sin(t * 1.31F);
					float sy = 1 + water * WATER_STRETCH * Mth.sin(t * 1.73F + 2.1F);
					float lean = water * WATER_LEAN * Mth.sin(t * 1.12F + 0.7F);
					pose.translate(cx + wx, cy + wy);
					pose.mul(new Matrix3x2f(sx, lean * 0.6F, lean, sy, 0, 0));
					pose.translate(-cx, -cy);
					element.extractRenderState(g, delta);
					pose.popMatrix();
					return;
				}
			}
			pose.translate(snap ? Math.round(wx) : wx, snap ? Math.round(wy) : wy);
			element.extractRenderState(g, delta);
			pose.popMatrix();
		};
	}

	public static HudElement wrap(HudElement element) {
		return wrap(element, false);
	}

	/** The offset this frame, once a frame (whichever element asks first). */
	private static void update() {
		long now = System.nanoTime();
		if (lastFrame != 0 && now - lastFrame < 1_000_000L) {
			return;
		}
		float dt = lastFrame == 0 ? 0 : Mth.clamp((now - lastFrame) / 1.0E9F, 0, 0.1F);
		lastFrame = now;
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (player == null || dt <= 0) {
			lastYaw = Float.NaN;
			x = y = lookX = lookY = water = 0;
			return;
		}
		float pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		float yaw = player.getViewYRot(pt), pitch = player.getViewXRot(pt);
		float targetX = 0, targetY = 0;
		if (!Float.isNaN(lastYaw) && mc.gui.screen() == null) {
			// degrees a second; a jump (teleport, respawn) is not a turn
			float dYaw = Mth.wrapDegrees(yaw - lastYaw), dPitch = pitch - lastPitch;
			if (Math.abs(dYaw) < 45 && Math.abs(dPitch) < 45) {
				targetX = Mth.clamp(-dYaw / dt * LOOK_X, -MAX_X, MAX_X);
				targetY = Mth.clamp(-dPitch / dt * LOOK_Y, -MAX_Y, MAX_Y);
			}
		}
		lastYaw = yaw;
		lastPitch = pitch;
		float k = Math.min(1, dt * FOLLOW);
		lookX += (targetX - lookX) * k;
		lookY += (targetY - lookY) * k;

		float bobX = 0, bobY = 0;
		if (mc.options.bobView().get()) {
			SwordSway.update();
			float s = SwordSway.speed(), phase = SwordSway.phase();
			bobX = Mth.sin(phase) * s * BOB_X;
			bobY = (0.5F + 0.5F * Mth.cos(phase * 2.0F)) * s * BOB_Y;
		}
		// a hit: a quick shudder, the first jolt the way the hit knocked, dying away
		float shake = PlayerHud.hitShake(now), shakeX = 0, shakeY = 0;
		if (shake > 0.05F) {
			float t = PlayerHud.sinceHitSeconds(now);
			shakeX = PlayerHud.hitSide() * shake * Mth.sin(t * 52.0F);
			shakeY = shake * 0.6F * Mth.cos(t * 43.0F);
		}
		// low health: watery (eased, so it comes and goes softly)
		water += (PlayerHud.lowHealth() - water) * Math.min(1, dt * 2);
		x = lookX + bobX + shakeX;
		y = lookY + bobY + shakeY;
	}
}
