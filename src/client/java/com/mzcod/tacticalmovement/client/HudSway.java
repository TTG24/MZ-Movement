package com.mzcod.tacticalmovement.client;

import com.mzcod.tacticalmovement.client.animation.SwordSway;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

// The zombies HUD moves with the player, like it is on a visor rather than painted on the screen:
//  * looking around, it trails behind the turn (turn right and it lags to the left) and springs back when the view stops
//  * walking, it bobs on the same clock as the camera and the hands (SwordSway): a sway side to side and a dip each step;
//    off with Minecraft's View Bobbing setting
// One offset a frame (gui px); each of the mod's corner elements is drawn shifted by it (wrap). Full-screen overlays (the
// blood on the edges, screen effects) and the crosshair stay put.
public final class HudSway {
	/** gui px of trail per degree a second of turning, and the most it trails (gui px). */
	private static final float LOOK_X = 0.018F, LOOK_Y = 0.014F, MAX_X = 8.0F, MAX_Y = 6.0F;
	/** How quickly it follows the turn / springs back (per second). */
	private static final float FOLLOW = 9.0F;
	/** The walking bob's size (gui px at walking speed). */
	private static final float BOB_X = 2.4F, BOB_Y = 2.8F;

	private static float lookX, lookY, x, y;
	private static float lastYaw = Float.NaN, lastPitch;
	private static long lastFrame;

	private HudSway() {
	}

	/** An element drawn shifted by the sway; snap: by whole gui pixels (for elements with a 3D picture that cannot follow fractions). */
	public static HudElement wrap(HudElement element, boolean snap) {
		return (g, delta) -> {
			update();
			var pose = g.pose();
			pose.pushMatrix();
			pose.translate(snap ? Math.round(x) : x, snap ? Math.round(y) : y);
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
			x = y = lookX = lookY = 0;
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
		x = lookX + bobX;
		y = lookY + bobY;
	}
}
