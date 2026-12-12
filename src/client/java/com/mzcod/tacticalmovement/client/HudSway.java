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
//  * hit, it shakes: a quick shudder, harder for a bigger hit (PlayerHud.hitShake)
//  * low on health (or downed), interference, more the lower the health: drawn as thin horizontal bands, each shifted
//    sideways by a wave rolling down the screen and by static (random jitter every frame, a tear across it now and then)
// One offset a frame (gui px); each of the mod's corner elements is drawn shifted by it (wrap). Full-screen overlays (the
// blood on the edges, screen effects) and the crosshair stay put.
public final class HudSway {
	/** gui px of trail per degree a second of turning, and the most it trails (gui px). */
	private static final float LOOK_X = 0.018F, LOOK_Y = 0.014F, MAX_X = 8.0F, MAX_Y = 6.0F;
	/** How quickly it follows the turn / springs back (per second). */
	private static final float FOLLOW = 9.0F;
	/** The walking bob's size (gui px at walking speed). */
	private static final float BOB_X = 2.4F, BOB_Y = 2.8F;

	/** Low health's interference: band height (gui px), the wave's size (gui px), and the static's chance a band and size. */
	private static final int BAND = 3;
	private static final float WAVE = 1.6F, STATIC_CHANCE = 0.16F, STATIC_SIZE = 2.5F;
	private static final long EPOCH = System.nanoTime();

	private static float lookX, lookY, x, y, interference;
	private static int frame;
	/** A tear: bands tearFrom..tearTo-1 pushed sideways by tearShift until tearUntil (nanos). */
	private static int tearFrom, tearTo;
	private static float tearShift;
	private static long tearUntil;
	private static final java.util.Random RANDOM = new java.util.Random();
	private static long bandNanos;
	private static int perfFrames;
	private static float lastYaw = Float.NaN, lastPitch;
	private static long lastFrame;

	private HudSway() {
	}

	/**
	 * An element drawn shifted by the sway and shaken by hits; low on health, drawn as horizontal bands, each shifted on its
	 * own by the rolling wave and the static (interference). snap: whole gui pixels and no bands (for elements with a 3D
	 * picture, which cannot follow fractions and would be drawn again for every band): it moves as one, by the wave and
	 * static where it sits (near the bottom).
	 */
	public static HudElement wrap(HudElement element, boolean snap) {
		return (g, delta) -> {
			update();
			var pose = g.pose();
			int w = g.guiWidth(), h = g.guiHeight();
			if (interference > 0.02F && !snap) {
				long start = System.nanoTime();
				for (int y0 = 0; y0 < h; y0 += BAND) {
					int y1 = Math.min(h, y0 + BAND);
					g.enableScissor(0, y0, w, y1);
					pose.pushMatrix();
					pose.translate(x + bandShift(y0 + BAND / 2.0F, y0 / BAND), y);
					element.extractRenderState(g, delta);
					pose.popMatrix();
					g.disableScissor();
				}
				bandNanos += System.nanoTime() - start;
				return;
			}
			float sx = x, sy = y;
			if (interference > 0.02F) {
				int at = h - 30;
				sx += bandShift(at, at / BAND);
			}
			pose.pushMatrix();
			pose.translate(snap ? Math.round(sx) : sx, snap ? Math.round(sy) : sy);
			element.extractRenderState(g, delta);
			pose.popMatrix();
		};
	}

	/**
	 * How far the band at gui height y (band number `band`) is shifted sideways this frame: a wave rolling down the screen,
	 * the static's random jitter (new every frame, more and bigger the lower the health), and a tear across it now and then.
	 */
	private static float bandShift(float y, int band) {
		float t = (System.nanoTime() - EPOCH) / 1.0E9F;
		float a = interference * WAVE;
		float shift = a * Mth.sin(y * 0.11F - t * 7.0F) + a * 0.4F * Mth.sin(y * 0.23F + t * 3.1F);
		// static: a hash of the band and the frame, so it flickers every frame but is the same for every element in a band
		int hash = band * 73856093 ^ frame * 19349663;
		hash ^= hash >>> 13;
		hash *= 0x5bd1e995;
		hash ^= hash >>> 15;
		float r1 = (hash & 0xFFFF) / 65536.0F, r2 = ((hash >>> 16) & 0xFFFF) / 65536.0F;
		if (r1 < interference * STATIC_CHANCE) {
			shift += (r2 - 0.5F) * 2.0F * (1 + STATIC_SIZE * interference);
		}
		if (band >= tearFrom && band < tearTo) {
			shift += tearShift;
		}
		return shift;
	}

	/** Dev client (#perf): milliseconds a frame spent drawing the banded elements since the last call, and resets. */
	public static String takePerf() {
		String text = String.format("%.3f ms a frame over %d frames", perfFrames == 0 ? 0 : bandNanos / 1.0E6 / perfFrames, perfFrames);
		bandNanos = 0;
		perfFrames = 0;
		return text;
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
			x = y = lookX = lookY = interference = 0;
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
		// low health: the interference (eased, so it comes and goes softly), the static new each frame, a tear now and then
		interference += (PlayerHud.lowHealth() - interference) * Math.min(1, dt * 2);
		frame++;
		if (interference > 0.02F) {
			perfFrames++;
		}
		if (now > tearUntil) {
			tearFrom = tearTo = 0;
			if (RANDOM.nextFloat() < dt * interference * 1.2F) {
				int h = mc.getWindow().getGuiScaledHeight();
				tearFrom = RANDOM.nextInt(Math.max(1, h / BAND));
				tearTo = tearFrom + 2 + RANDOM.nextInt(5);
				tearShift = (RANDOM.nextBoolean() ? 1 : -1) * (2 + RANDOM.nextFloat() * 3) * interference;
				tearUntil = now + 50_000_000L + RANDOM.nextInt(70_000_000);
			}
		}
		x = lookX + bobX + shakeX;
		y = lookY + bobY + shakeY;
	}
}
