package com.mzcod.tacticalmovement.client;

import com.mzcod.tacticalmovement.TacticalMovement;
import com.mzcod.tacticalmovement.network.PowerUpsPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;

// The power-ups running in the zombies game (Insta-kill, Double points, Fire sale), as a row of icons centred just above the
// stamina bar (StaminaHud), with
// a thin bar under each that empties as it runs out. Near the end the icon blinks, faster in the last two seconds. The server
// sends the list (PowerUpsPayload) when it changes and once a second; between messages the time counts down here.
public final class PowerUpHud {
	private static final int SIZE = 26, GAP = 6, BAR_H = 2;
	/** The stamina bar's top, from the bottom of the screen (StaminaHud), and the space left above it. */
	private static final int STAMINA_Y = 66, ABOVE_STAMINA = 6;
	private static final Identifier[] ICONS = {null, TacticalMovement.id("textures/gui/powerup_insta_kill.png"),
		TacticalMovement.id("textures/gui/powerup_double_points.png"), TacticalMovement.id("textures/gui/powerup_fire_sale.png")};

	private record Running(int id, long endsAt, int lengthTicks, long since) {
	}

	private static final List<Running> RUNNING = new ArrayList<>();

	private PowerUpHud() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(PowerUpsPayload.TYPE, (payload, context) -> {
			long now = System.nanoTime();
			List<Integer> v = payload.values();
			List<Running> next = new ArrayList<>();
			for (int i = 0; i + 2 < v.size(); i += 3) {
				int id = v.get(i);
				if (id <= 0 || id >= ICONS.length) {
					continue;
				}
				long since = now;
				for (Running r : RUNNING) {
					if (r.id() == id) {
						since = r.since(); // the same one still running (or started over): it doesn't pop in again
					}
				}
				next.add(new Running(id, now + v.get(i + 1) * 50_000_000L, Math.max(1, v.get(i + 2)), since));
			}
			next.sort((a, b) -> Integer.compare(a.id(), b.id()));
			RUNNING.clear();
			RUNNING.addAll(next);
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> RUNNING.clear());
		HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, TacticalMovement.id("powerups"), HudSway.wrap(PowerUpHud::render));
	}

	private static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
		if (RUNNING.isEmpty()) {
			return;
		}
		long now = System.nanoTime();
		List<Running> shown = new ArrayList<>();
		for (Running r : RUNNING) {
			if (r.endsAt() > now) {
				shown.add(r);
			}
		}
		if (shown.isEmpty()) {
			return;
		}
		// Centred over the stamina bar, left to right in id order
		int total = shown.size() * SIZE + (shown.size() - 1) * GAP;
		int x = g.guiWidth() / 2 - total / 2;
		int y = g.guiHeight() - STAMINA_Y - ABOVE_STAMINA - BAR_H - 2 - SIZE;
		for (Running r : shown) {
			float left = (r.endsAt() - now) / 1.0E9F;
			// Pops in over a fifth of a second; blinks in the last 5 seconds (faster in the last 2)
			float age = (now - r.since()) / 1.0E9F;
			float pop = Mth.clamp(age / 0.2F, 0, 1);
			boolean on = left > 5 || ((int) (left * (left > 2 ? 4 : 10))) % 2 == 0;
			int size = Math.round(SIZE * (0.6F + 0.4F * pop));
			int cx = x + SIZE / 2, cy = y + SIZE / 2;
			if (on) {
				// a dark red glow behind it
				g.fill(cx - size / 2 - 2, cy - size / 2 - 2, cx + size / 2 + 2, cy + size / 2 + 2, 0x50300000);
				g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, ICONS[r.id()], cx - size / 2, cy - size / 2, 0.0F, 0.0F,
					size, size, 64, 64, 64, 64, (Math.round(255 * pop) << 24) | 0xFFFFFF);
			}
			float frac = Mth.clamp(left * 20 / r.lengthTicks(), 0, 1);
			int barY = y + SIZE + 2;
			g.fill(x, barY, x + SIZE, barY + BAR_H, 0x90200000);
			g.fill(x, barY, x + Math.round(SIZE * frac), barY + BAR_H, 0xFFD02018);
			x += SIZE + GAP;
		}
	}
}
