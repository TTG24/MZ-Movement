package com.mzcod.tacticalmovement.client.animation;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;

/**
 * A smooth world clock for animations every client must agree on (the idles' timing): the server's game time, in
 * seconds, that moves forward evenly every frame.
 *
 * Why not just (gameTime + partial tick) / 20: (1) gameTime + a float is a float in Java, and on a world as old as the
 * server's (about 1.6 billion ticks) a float only steps every 128 ticks, so an idle's clock stood still for 6.4 s and then
 * jumped (the idles looked instant); (2) the client's gameTime is reset from the server's every second, so on a
 * lagging server it steps back or forward a tick or two. Here it is all in double, and the clock runs on real time,
 * gaining or losing a little speed (never going back) to stay on the world's time; it only jumps when it is off by more
 * than two seconds (joining, a /time change, a long freeze).
 */
public final class WorldClock {
	/** Off by more than this (ticks): jump to the world's time instead of catching up. */
	private static final double SNAP = 40.0;
	/** How quickly the clock leans toward the world's time: speed = 1 + error (ticks) / LEAN, kept within 0..3. */
	private static final double LEAN = 10.0;

	private static double ticks = Double.NaN;
	private static long lastNanos;
	private static ClientLevel level;

	private WorldClock() {
	}

	/** World time in seconds (the same on every client, smooth on this one), or -1 off-world. */
	public static double seconds() {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel lvl = mc.level;
		if (lvl == null) {
			ticks = Double.NaN;
			level = null;
			return -1.0;
		}
		long now = System.nanoTime();
		double target = lvl.getGameTime() + (double) mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		if (Double.isNaN(ticks) || lvl != level) {
			ticks = target;
		} else if (now != lastNanos) {
			double dt = Math.min(0.25, Math.max(0.0, (now - lastNanos) / 1.0E9));
			double free = ticks + dt * 20.0;
			double err = target - free;
			if (Math.abs(err) > SNAP) {
				ticks = target;
			} else {
				ticks += dt * 20.0 * Math.max(0.0, Math.min(3.0, 1.0 + err / LEAN));
			}
		}
		lastNanos = now;
		level = lvl;
		return ticks / 20.0;
	}
}
