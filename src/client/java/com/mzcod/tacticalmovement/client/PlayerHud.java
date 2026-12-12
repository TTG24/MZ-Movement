package com.mzcod.tacticalmovement.client;

import com.mzcod.tacticalmovement.TacticalMovement;
import com.mzcod.tacticalmovement.client.animation.TacticalRenderStateAccess;
import com.mzcod.tacticalmovement.movement.MovementStance;
import com.mzcod.tacticalmovement.network.HudPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

// The zombies player panel, bottom-right, in the style of the Black Ops zombies HUD (dark and red, like the round tally in
// the bottom-left, RoundHud):
//  * a live 3D portrait of the player (head and shoulders, their own skin and worn cosmetics), turned a little towards the
//    middle of the screen and slowly swaying, in a dark red frame
//  * their points, big, and a "+10" / "-950" that floats away from them whenever they change (green for points earned, red
//    for points spent)
//  * a red health bar under the points: it eases to the new health, leaves a pale trail when hit that drains after it, flashes
//    white on a hit and pulses when low
//  * the teammates in the same game above it, one row each: name, points (in their colour) and their skin's face (red and
//    blinking while downed, greyed out while dead)
// The more hurt the player is, the more it shows (textures from tools/hurt_overlays.py):
//  * blood creeps in from the screen's edges (hurt_edges_1, then hurt_edges_2 further in), throbbing with a heartbeat that
//    quickens as health runs out; each hit flashes it and tints the screen red for a moment, more for a bigger hit
//  * the portrait's blood is alive: each hit bursts fresh splats onto it (bright, darkening as they dry) with runs of blood
//    trickling down from them and slowing to a stop; low on health, new runs start with the heartbeat
//  * the portrait gets bloodier in three stages (portrait_blood_1..3) and its frame darkens to red; the figure flinches at
//    each hit (the panel shakes, the head is knocked back, the red hurt flash), and the more hurt they are the lower it
//    slumps and the harder it breathes; downed (DownedPayload) it hangs its head
// Burnt (in fire, on fire, lava, a magma block: LivingEntityBurnMixin), flames creep in from the screen's edges over the
// blood (fire_edges_1..4 from tools/fire_overlays.py, crossfaded one into the next so they flicker) with a heat glow
// behind them that breathes; in lava more of it, thicker, and an orange cast over the screen. It stays while the player
// keeps burning and fades out over FIRE_FADE after the last burn.
// Only while the server says the player is in a game (HudPayload, from the MinecraftZombies plugin); while it is shown the
// vanilla hearts, hunger and armour are hidden. Hidden with the rest of the HUD (F1) and in the game-over cutscene.
// /tacticaledbg hud shows it with made-up points and teammates, to try it in singleplayer (hurt yourself: /damage @s 4).
public final class PlayerHud {
	private static final int RED = 0xA80F0F, DARK = 0x3A0000, WHITE = 0xF2E6E6;
	private static final int GAIN = 0x5FD85F, SPEND = 0xE23B30;
	/** Teammates' points colours, in order (the player's own is white), like the zombies scoreboard's. */
	private static final int[] MATE_COLOURS = {0x6FA8FF, 0xF2D16B, 0x7FD37F, 0xD98CFF, 0xFF9C5A, 0x6FE3E3, 0xFF7FA8};
	private static final int MARGIN = 6, PORTRAIT_W = 38, PORTRAIT_H = 44, BAR_W = 72, BAR_H = 5, PANEL_W = 124;
	private static final int ROW_H = 11, ROW_GAP = 2, ROW_W = 112, MAX_ROWS = 7;
	/** The portrait's camera: pixels per block, and the height (blocks) in the middle of the frame (the neck). */
	private static final float PORTRAIT_SCALE = 48.0F, PORTRAIT_MIDDLE = 1.55F;
	/** The portrait's figure: no real entity has this id, so nothing playing on the player (gun animations) plays on it. */
	private static final int PORTRAIT_ID = -2_000_001;
	private static final float FADE_IN = 0.35F, POPUP_TIME = 1.15F, TRAIL_HOLD = 0.45F, TRAIL_SPEED = 0.9F, HIT_FLASH = 0.25F;
	/** How long a hit's flash on the screen's edges and the panel's shake last (seconds). */
	private static final float HIT_EDGE = 0.7F, HIT_SHAKE = 0.45F;
	/** Below this share of health the heart beats on the screen's edges. */
	private static final float LOW = 0.45F;
	private static final Identifier EDGES_1 = TacticalMovement.id("textures/gui/hurt_edges_1.png");
	private static final Identifier EDGES_2 = TacticalMovement.id("textures/gui/hurt_edges_2.png");
	private static final Identifier[] FIRE = {
		TacticalMovement.id("textures/gui/fire_edges_1.png"),
		TacticalMovement.id("textures/gui/fire_edges_2.png"),
		TacticalMovement.id("textures/gui/fire_edges_3.png"),
		TacticalMovement.id("textures/gui/fire_edges_4.png")};
	private static final Identifier FIRE_GLOW = TacticalMovement.id("textures/gui/fire_glow.png");
	/**
	 * The fire on the screen's edges: how fast it moves from one of its four moments to the next (a second), how long it
	 * takes to fade out after the last burn (seconds), and how long it holds between burns while the player is still on
	 * fire, in lava or on a magma block (burning damage comes once a second on fire, more often in lava).
	 */
	private static final float FIRE_FPS = 8.0F, FIRE_FADE = 1.35F, FIRE_HOLD = 2.1F;
	private static final Identifier[] PORTRAIT_BLOOD = {
		TacticalMovement.id("textures/gui/portrait_blood_1.png"),
		TacticalMovement.id("textures/gui/portrait_blood_2.png"),
		TacticalMovement.id("textures/gui/portrait_blood_3.png")};

	private record Popup(String text, int rgb, long at, float drop) {
	}

	/** Fresh blood on the portrait, in its own pixels (0,0 its top-left corner), so it shakes along with the panel. */
	private static final class Splat {
		final int x, y;
		/** The splat's pixels: dx, dy, shade (0 darkest .. 2 lightest), three ints each. */
		final int[] pixels;
		final float life;
		float age;

		Splat(int x, int y, int[] pixels, float life) {
			this.x = x;
			this.y = y;
			this.pixels = pixels;
			this.life = life;
		}
	}

	/** A run of blood trickling down the portrait from (x, y): it starts quick, slows, stutters, and stops at `max`. */
	private static final class Drip {
		final int x, y, width;
		final float max, life;
		float length, speed, pause, age;

		Drip(int x, int y, int width, float speed, float max, float life) {
			this.x = x;
			this.y = y;
			this.width = width;
			this.speed = speed;
			this.max = max;
			this.life = life;
		}
	}

	private static final List<Splat> SPLATS = new ArrayList<>();
	private static final List<Drip> DRIPS = new ArrayList<>();
	private static final int MAX_SPLATS = 14, MAX_DRIPS = 24;
	/** The heartbeat as it was last frame, to start a run on each beat. */
	private static float lastBeat;

	private static boolean active;
	private static long activeSince;
	private static int points;
	private static List<HudPayload.Mate> mates = List.of();
	private static final List<Popup> POPUPS = new ArrayList<>();
	private static final Random JITTER = new Random();

	/** The health bar as drawn: the fill, the pale trail behind it, and when the player was last hit (nanos, 0 = never). */
	private static float shownHealth = -1, trailHealth = -1, lastHealth = -1;
	private static long hitAt, lastUpdate;
	/** The last hit: how much of the player's health it took (0..1), and which way it knocked the panel and head (+-1). */
	private static float hitSize, hitSide = 1;
	/** How downed the portrait looks (eases to 1 while downed). */
	private static float downedShown;
	private static boolean downed;
	/**
	 * The last burn (nanos, 0 = never), whether it was lava, how much of the fire shows (0..1, fading out over FIRE_FADE)
	 * and how much of the lava's extra; and whether the last hit was a burn (it does not flash the blood on the edges).
	 */
	private static long burnAt;
	private static boolean burnLava, hitBurn;
	private static float fireShown, lavaShown;
	/** /tacticaledbg hud: shown with made-up points and teammates, whatever the server says. */
	private static boolean preview;

	private PlayerHud() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(HudPayload.TYPE, (payload, context) -> {
			if (!preview) {
				show(payload.active(), payload.points(), payload.mates());
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			preview = false;
			downed = false;
			clear();
		});
		// the blood on the screen's edges goes under the rest of the HUD (with the vanilla vignette and pumpkin)
		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, TacticalMovement.id("hurt_edges"), PlayerHud::renderEdges);
		// moves with the player (HudSway) by whole pixels, so the 3D portrait (which cannot follow fractions) stays in its frame
		HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, TacticalMovement.id("player_panel"), HudSway.wrap(PlayerHud::render, true));
		// The panel shows the health: no hearts, hunger or armour while it is up
		for (Identifier vanilla : List.of(VanillaHudElements.HEALTH_BAR, VanillaHudElements.FOOD_BAR, VanillaHudElements.ARMOR_BAR)) {
			HudElementRegistry.replaceElement(vanilla, element -> (g, delta) -> {
				if (!shown()) {
					element.extractRenderState(g, delta);
				}
			});
		}
	}

	private static void show(boolean on, int newPoints, List<HudPayload.Mate> newMates) {
		long now = System.nanoTime();
		if (!on) {
			clear();
			return;
		}
		if (!active) {
			active = true;
			activeSince = now;
			shownHealth = trailHealth = lastHealth = -1;
			hitAt = 0;
			POPUPS.clear();
		} else if (newPoints != points) {
			int change = newPoints - points;
			POPUPS.add(new Popup((change > 0 ? "+" : "") + change, change > 0 ? GAIN : SPEND, now, JITTER.nextFloat() * 6.0F - 3.0F));
			while (POPUPS.size() > 8) {
				POPUPS.remove(0);
			}
		}
		points = newPoints;
		mates = newMates;
	}

	/** /tacticaledbg hud: the panel with made-up points and teammates (on), or back to what the server says (off). */
	public static void preview(boolean on) {
		preview = on;
		if (on) {
			show(true, 1250, List.of(
				new HudPayload.Mate(UUID.nameUUIDFromBytes("tzit".getBytes()), "tzit", 2780, 0),
				new HudPayload.Mate(UUID.nameUUIDFromBytes("A_Ver".getBytes()), "A_Ver", 940, 1),
				new HudPayload.Mate(UUID.nameUUIDFromBytes("sooyu".getBytes()), "sooyu", 3310, 2)));
		} else {
			clear();
		}
	}

	/** /tacticaledbg hud points: a points change in the preview, to see the popups. */
	public static void previewPoints(int change) {
		if (preview) {
			show(true, Math.max(0, points + change), mates);
		}
	}

	/** Downed (the server's DownedPayload, any level above 0) or back up. */
	public static void setDowned(boolean value) {
		downed = value;
	}

	/** The local player took burning damage (LivingEntityBurnMixin): lava, or in fire, on fire, a magma block. */
	public static void burned(boolean lava) {
		LocalPlayer player = Minecraft.getInstance().player;
		burnAt = System.nanoTime();
		burnLava = lava || (player != null && player.isInLava());
	}

	private static void clear() {
		active = false;
		burnAt = 0;
		fireShown = lavaShown = 0;
		mates = List.of();
		POPUPS.clear();
		SPLATS.clear();
		DRIPS.clear();
	}

	private static boolean shown() {
		return active && Minecraft.getInstance().player != null;
	}

	/** In a zombies game (the server's HudPayload, or the /tacticaledbg hud preview): GameHud takes over the HUD. */
	public static boolean inGame() {
		return shown();
	}

	/**
	 * How hard the HUD shakes from the last hit (gui px, 0 once it has died down), for HudSway: a quick shudder that eases
	 * out over HIT_SHAKE, harder for a bigger hit.
	 */
	public static float hitShake(long now) {
		return shown() ? hitFade(now, HIT_SHAKE) * (1.5F + 5.0F * Mth.clamp(hitSize * 3, 0, 1)) : 0;
	}

	/** Seconds since the last hit, and which way it knocked (+-1), for the shake's motion. */
	public static float sinceHitSeconds(long now) {
		return sinceHit(now);
	}

	public static float hitSide() {
		return hitSide;
	}

	/** 0..1: how low the health is (0 above LOW, rising to 1 near none, and downed), for the HUD's wateriness (HudSway). */
	public static float lowHealth() {
		if (!shown() || shownHealth < 0) {
			return 0;
		}
		return Math.max(smooth(0, 1, 1 - Mth.clamp(shownHealth / LOW, 0, 1)), downedShown * 0.8F);
	}

	/** 0..1: the game HUD fading in after a game starts. */
	public static float fadeIn() {
		return Mth.clamp((System.nanoTime() - activeSince) / 1.0E9F / FADE_IN, 0, 1);
	}

	/**
	 * The health as shown, once a frame (from whichever of the two elements is drawn first): eased towards the real value;
	 * a hit leaves a pale trail that drains after a moment, and is remembered (when, how big, which way it knocks).
	 *
	 * @return seconds since the last frame
	 */
	private static float update(LocalPlayer player, long now) {
		if (now - lastUpdate < 1_000_000L && lastUpdate != 0) {
			return 0;
		}
		float dt = lastUpdate == 0 ? 0 : Mth.clamp((now - lastUpdate) / 1.0E9F, 0, 0.1F);
		lastUpdate = now;
		float max = Math.max(1, player.getMaxHealth());
		float health = Mth.clamp(player.getHealth() / max, 0, 1);
		if (shownHealth < 0) {
			shownHealth = trailHealth = health;
			lastHealth = player.getHealth();
		}
		if (player.getHealth() < lastHealth - 0.01F) {
			float size = (lastHealth - player.getHealth()) / max;
			// hits close together add up (a zombie swiping twice still looks like one big hit)
			float since = hitAt == 0 ? 99 : (now - hitAt) / 1.0E9F;
			hitSize = Mth.clamp(since < HIT_SHAKE ? hitSize * (1 - since / HIT_SHAKE) + size : size, 0, 1);
			hitSide = JITTER.nextBoolean() ? 1 : -1;
			hitAt = now;
			// (the damage event comes before the health: a burn has just been told of)
			hitBurn = burnAt != 0 && now - burnAt < 400_000_000L;
			bleed(size);
		}
		lastHealth = player.getHealth();
		shownHealth += (health - shownHealth) * Math.min(1, dt * (health < shownHealth ? 14 : 5));
		float sinceHit = sinceHit(now);
		if (trailHealth < shownHealth) {
			trailHealth = shownHealth;
		} else if (sinceHit > TRAIL_HOLD) {
			trailHealth = Math.max(shownHealth, trailHealth - TRAIL_SPEED * dt);
		}
		downedShown += ((downed ? 1 : 0) - downedShown) * Math.min(1, dt * 3);
		animateBlood(dt, now);
		animateFire(player, dt, now);
		return dt;
	}

	/** A hit: fresh splats on the portrait (more for a bigger hit), most with a run of blood down from them. */
	private static void bleed(float size) {
		int count = Mth.clamp(1 + Math.round(size * 10), 1, 4);
		for (int i = 0; i < count; i++) {
			// mostly over the face and chest, some anywhere
			int x = 5 + JITTER.nextInt(PORTRAIT_W - 10), y = 6 + JITTER.nextInt(PORTRAIT_H - 18);
			int r = 1 + JITTER.nextInt(2) + (size > 0.2F ? 1 : 0);
			addSplat(x, y, r);
			if (JITTER.nextFloat() < 0.75F) {
				addDrip(x - 1 + JITTER.nextInt(3), y + r);
			}
		}
	}

	private static void addSplat(int x, int y, int r) {
		List<Integer> px = new ArrayList<>();
		for (int dy = -r - 1; dy <= r + 1; dy++) {
			for (int dx = -r - 1; dx <= r + 1; dx++) {
				float d = (float) Math.sqrt(dx * dx + dy * dy * 1.2F) + (JITTER.nextFloat() - 0.5F) * 0.9F;
				if (d <= r) {
					px.add(dx);
					px.add(dy);
					px.add(d < r * 0.45F ? 2 : d < r * 0.8F ? 1 : 0);
				}
			}
		}
		// spatter: a few lone droplets round it
		for (int k = 0, n = 2 + JITTER.nextInt(3); k < n; k++) {
			double a = JITTER.nextDouble() * Math.PI * 2;
			float d = r + 1.5F + JITTER.nextFloat() * (r + 2);
			px.add((int) Math.round(Math.cos(a) * d));
			px.add((int) Math.round(Math.sin(a) * d));
			px.add(JITTER.nextInt(2));
		}
		int[] pixels = px.stream().mapToInt(Integer::intValue).toArray();
		SPLATS.add(new Splat(x, y, pixels, 9.0F + JITTER.nextFloat() * 6.0F));
		while (SPLATS.size() > MAX_SPLATS) {
			SPLATS.remove(0);
		}
	}

	private static void addDrip(int x, int y) {
		if (x < 0 || x >= PORTRAIT_W || y >= PORTRAIT_H - 2) {
			return;
		}
		float max = 4 + JITTER.nextFloat() * (PORTRAIT_H - y - 2) * 0.8F;
		DRIPS.add(new Drip(x, y, JITTER.nextFloat() < 0.3F ? 2 : 1, 9 + JITTER.nextFloat() * 9, max, 9.0F + JITTER.nextFloat() * 6.0F));
		while (DRIPS.size() > MAX_DRIPS) {
			DRIPS.remove(0);
		}
	}

	/**
	 * Moves the portrait's blood on: runs trickle down, slowing, now and then stopping for a moment before going on; all of
	 * it fades away in time, faster once the player has healed. Low on health, each heartbeat may start a new run from the
	 * edge of the blood already there.
	 */
	private static void animateBlood(float dt, long now) {
		float hurt = Mth.clamp(1 - shownHealth, 0, 1);
		float healing = hurt < 0.1F ? 3.0F : 1.0F;              // healed up: it dries away quicker
		for (Splat sp : SPLATS) {
			sp.age += dt * healing;
		}
		SPLATS.removeIf(sp -> sp.age > sp.life);
		for (Drip d : DRIPS) {
			d.age += dt * healing;
			if (d.length >= d.max) {
				continue;
			}
			if (d.pause > 0) {
				d.pause -= dt;
				continue;
			}
			d.length = Math.min(d.max, d.length + d.speed * dt);
			d.speed = Math.max(1.5F, d.speed * (float) Math.exp(-dt * 0.9F));
			if (JITTER.nextFloat() < dt * 0.8F) {
				d.pause = 0.2F + JITTER.nextFloat() * 0.6F;     // the run catches, then goes on
			}
		}
		DRIPS.removeIf(d -> d.age > d.life);
		float beat = heartbeat(now);
		if (beat > 0.6F && lastBeat <= 0.6F && hurt > 0.5F && DRIPS.size() < 12 && JITTER.nextFloat() < 0.25F + hurt * 0.35F) {
			// from the blood round the frame's top half, or from a splat still there
			if (!SPLATS.isEmpty() && JITTER.nextBoolean()) {
				Splat sp = SPLATS.get(JITTER.nextInt(SPLATS.size()));
				addDrip(sp.x - 1 + JITTER.nextInt(3), sp.y + 1);
			} else {
				addDrip(2 + JITTER.nextInt(PORTRAIT_W - 4), 1 + JITTER.nextInt(8));
			}
		}
		lastBeat = beat;
	}

	/**
	 * The fire on the screen's edges: up quickly at a burn; held while the player is still burning (on fire, in lava, on a
	 * magma block) and burns keep coming; else fading out over FIRE_FADE. Lava burns show it fuller.
	 */
	private static void animateFire(LocalPlayer player, float dt, long now) {
		float since = burnAt == 0 ? 99 : (now - burnAt) / 1.0E9F;
		boolean burning = player.isOnFire() || player.isInLava()
			|| (player.onGround() && !player.isSteppingCarefully() && player.getBlockStateOn().is(Blocks.MAGMA_BLOCK));
		float target = since < 0.3F || (burning && since < FIRE_HOLD) ? 1 : 0;
		fireShown = target > fireShown ? Math.min(target, fireShown + dt * 6) : Math.max(target, fireShown - dt / FIRE_FADE);
		float lava = burnLava && fireShown > 0 ? 1 : 0;
		lavaShown += (lava - lavaShown) * Math.min(1, dt * (lava > lavaShown ? 6 : 1.5F));
	}

	/** The portrait's live blood, over the figure, inside its frame. */
	private static void drawBlood(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, float fade) {
		if (SPLATS.isEmpty() && DRIPS.isEmpty()) {
			return;
		}
		g.enableScissor(x0, y0, x1, y1);
		for (Drip d : DRIPS) {
			float alpha = fade * Mth.clamp((d.life - d.age) / 2.5F, 0, 1);
			int len = Math.round(d.length);
			if (alpha <= 0.02F || len <= 0) {
				continue;
			}
			float dry = Mth.clamp(d.age / 6.0F, 0, 1);
			int x = x0 + d.x, top = y0 + d.y, bottom = top + len;
			// the run: darker where it has been longest, thinning to one pixel along the way
			g.fill(x, top, x + 1, bottom, argb(alpha * 0.9F, mix(0x8E0B08, 0x4A0303, dry)));
			if (d.width > 1 && len > 2) {
				g.fill(x + 1, top, x + 2, top + len / 2, argb(alpha * 0.8F, mix(0x7A0806, 0x400202, dry)));
			}
			// the bead at its tip, still wet: a bright pixel on it while it runs
			boolean running = d.length < d.max;
			g.fill(x, bottom - 1, x + 2, bottom + 1, argb(alpha, mix(0xA8120C, 0x520404, dry)));
			if (running) {
				g.fill(x, bottom - 1, x + 1, bottom, argb(alpha, 0xE0402E));
			}
		}
		for (Splat sp : SPLATS) {
			float alpha = fade * Mth.clamp((sp.life - sp.age) / 2.5F, 0, 1);
			if (alpha <= 0.02F) {
				continue;
			}
			// bursts out over the first few hundredths of a second, then dries darker
			float grow = Mth.clamp(sp.age / 0.09F, 0.35F, 1);
			float dry = Mth.clamp(sp.age / 5.0F, 0, 1);
			int[] shades = {mix(0x7A0806, 0x3A0202, dry), mix(0xA30F0A, 0x520404, dry), mix(0xD8281A, 0x6A0606, dry)};
			for (int i = 0; i + 2 < sp.pixels.length; i += 3) {
				int px = x0 + sp.x + Math.round(sp.pixels[i] * grow), py = y0 + sp.y + Math.round(sp.pixels[i + 1] * grow);
				g.fill(px, py, px + 1, py + 1, argb(alpha * (sp.pixels[i + 2] == 0 ? 0.85F : 0.95F), shades[sp.pixels[i + 2]]));
			}
		}
		g.disableScissor();
	}

	private static float sinceHit(long now) {
		return hitAt == 0 ? 99 : (now - hitAt) / 1.0E9F;
	}

	/** 0 at full health, 1 with none left (as shown, so it eases). */
	private static float hurt() {
		return Mth.clamp(1 - shownHealth, 0, 1);
	}

	/**
	 * A heartbeat, 0..1: two quick throbs ("lub-dub") then a rest, faster the less health is left; 0 above LOW health.
	 */
	private static float heartbeat(long now) {
		float health = Mth.clamp(shownHealth, 0, 1);
		if (health >= LOW) {
			return 0;
		}
		float urgency = 1 - health / LOW;                       // 0 just below LOW, 1 at no health
		float bps = 1.0F + 1.2F * urgency;                      // beats a second
		float phase = (now / 1.0E9F * bps) % 1.0F;
		float lub = (float) Math.exp(-Math.pow((phase - 0.08F) / 0.05F, 2));
		float dub = 0.7F * (float) Math.exp(-Math.pow((phase - 0.30F) / 0.06F, 2));
		return Mth.clamp((lub + dub) * (0.5F + 0.5F * urgency), 0, 1);
	}

	/** How strongly the last hit still shows: 1 right after it, easing out over `length` seconds. */
	private static float hitFade(long now, float length) {
		float t = sinceHit(now) / length;
		return t >= 1 ? 0 : (1 - t) * (1 - t);
	}

	/** Blood creeping in from the screen's edges as health drops, throbbing when low, flaring at each hit. */
	private static void renderEdges(GuiGraphicsExtractor g, DeltaTracker delta) {
		if (!shown()) {
			return;
		}
		long now = System.nanoTime();
		update(Minecraft.getInstance().player, now);
		float fade = Mth.clamp((now - activeSince) / 1.0E9F / FADE_IN, 0, 1);
		float hurt = Math.max(hurt(), downedShown * 0.75F);
		float beat = heartbeat(now);
		// (a burn flares the fire, not the blood)
		float hit = hitBurn ? 0 : hitFade(now, HIT_EDGE);
		float big = Mth.clamp(0.4F + hitSize * 4, 0, 1);       // a hit of a quarter of the health or more: the full flash
		int w = g.guiWidth(), h = g.guiHeight();

		// a red wash over everything for a moment after a hit
		float wash = hit * big * 0.16F;
		if (wash > 0.005F) {
			g.fill(0, 0, w, h, argb(fade * wash, 0x8A0000));
		}
		// the blood: a thin rim from a little hurt, deeper in from half hurt; the heartbeat swells it, a hit flares it
		float rim = smooth(0.12F, 0.45F, hurt) * (0.85F + 0.15F * beat);
		rim = Math.max(rim, hit * big * 0.9F);
		float deep = smooth(0.45F, 0.85F, hurt) * (0.8F + 0.2F * beat);
		deep = Math.max(deep, hit * Mth.clamp(hitSize * 3 - 0.3F, 0, 1) * 0.8F);
		blitScreen(g, EDGES_1, w, h, fade * Math.min(1, rim));
		blitScreen(g, EDGES_2, w, h, fade * Math.min(1, deep));
		// low on health: the edges darken in time with the heart
		if (beat > 0.01F) {
			blitScreen(g, EDGES_2, w, h, fade * beat * 0.35F * (0.4F + 0.6F * smooth(0.55F, 1.0F, hurt)));
		}
		renderFire(g, w, h, now, fade);
	}

	/**
	 * Burning: a heat glow from the edges that breathes, and flames over it, each of the fire's four moments crossfading
	 * into the next, flickering; in lava an orange cast over the screen and a second, later layer of flames to thicken it.
	 */
	private static void renderFire(GuiGraphicsExtractor g, int w, int h, long now, float fade) {
		if (fireShown <= 0.004F) {
			return;
		}
		float t = (now % 3_600_000_000_000L) / 1.0E9F;
		float flicker = 0.88F + 0.12F * Mth.sin(t * 13.0F) * Mth.sin(t * 7.3F + 1.0F);
		// fire 0.75, lava all of it
		float a = fade * fireShown * (0.75F + 0.25F * lavaShown) * flicker;
		float breath = 0.5F + 0.5F * Mth.sin(t * 2.6F);
		blitScreen(g, FIRE_GLOW, w, h, a * (0.5F + 0.35F * lavaShown) * (0.75F + 0.25F * breath));
		if (lavaShown > 0.01F) {
			g.fill(0, 0, w, h, argb(a * lavaShown * (0.10F + 0.04F * breath), 0xFF5A10));
		}
		// the flames: this moment, and the next one fading in over it (so the fire never thins out between them)
		float phase = t * FIRE_FPS;
		int i = (int) Math.floor(phase) % FIRE.length;
		float f = phase - (float) Math.floor(phase);
		blitScreen(g, FIRE[i], w, h, a);
		blitScreen(g, FIRE[(i + 1) % FIRE.length], w, h, a * f);
		if (lavaShown > 0.01F) {
			blitScreen(g, FIRE[(i + 2) % FIRE.length], w, h, a * lavaShown * 0.6F);
		}
	}

	private static void blitScreen(GuiGraphicsExtractor g, Identifier texture, int w, int h, float alpha) {
		int a = Math.round(Mth.clamp(alpha, 0, 1) * 255);
		if (a > 2) {
			g.blit(RenderPipelines.GUI_TEXTURED, texture, 0, 0, 0.0F, 0.0F, w, h, 512, 512, 512, 512, (a << 24) | 0xFFFFFF);
		}
	}

	private static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
		if (!shown()) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		Font font = mc.font;
		long now = System.nanoTime();
		update(player, now);
		float fade = Mth.clamp((now - activeSince) / 1.0E9F / FADE_IN, 0, 1);
		float max = Math.max(1, player.getMaxHealth());
		float health = Mth.clamp(player.getHealth() / max, 0, 1);
		float sinceHit = sinceHit(now);
		float flash = sinceHit < HIT_FLASH ? 1 - sinceHit / HIT_FLASH : 0;
		float hurt = Math.max(hurt(), downedShown * 0.75F);
		float beat = heartbeat(now);

		// Where: the bottom-right corner, lifted above the hotbar when the screen is too narrow for both side by side; shaken
		// for a moment by a hit (harder for a bigger one)
		int w = g.guiWidth(), h = g.guiHeight();
		int right = w - MARGIN, bottom = h - MARGIN;
		if (right - PANEL_W < w / 2 + 91 + 4) {
			bottom = h - 30;
		}
		// (a hit shakes the panel along with the rest of the HUD: HudSway)
		int px1 = right - 2, px0 = px1 - PORTRAIT_W, py1 = bottom - 2, py0 = py1 - PORTRAIT_H;
		int infoRight = px0 - 5;

		// The panel's backing: dark, fading out to the left, with a thin red line along its top
		int top = py0 - 3;
		plate(g, right - PANEL_W, top, right, bottom, fade, 0xC8);
		strip(g, right - PANEL_W, top, right, top + 1, RED, fade * 0.9F);

		// The portrait: a dark red backdrop in a frame (redder the more hurt, throbbing when low, bright red for a moment when
		// hit), the player in it
		int frame = mix(mix(0x1A0505, 0x5C0909, hurt), 0x9A1010, beat * 0.6F);
		frame = mix(frame, 0xE03020, flash);
		g.fill(px0 - 1, py0 - 1, px1 + 1, py1 + 1, argb(fade, frame));
		g.fillGradient(px0, py0, px1, py1, argb(fade, mix(0x2E0B0B, 0x4A0808, hurt)), argb(fade, 0x070202));
		if (fade > 0.5F) {
			portrait(g, delta, player, px0, py0, px1, py1, now, hurt, sinceHit);
		}
		// blood over it, more the more hurt (each stage has all of the one before)
		float[] stages = {smooth(0.12F, 0.28F, hurt), smooth(0.38F, 0.55F, hurt), smooth(0.62F, 0.8F, hurt)};
		for (int i = 0; i < PORTRAIT_BLOOD.length; i++) {
			int a = Math.round(255 * fade * stages[i]);
			if (a > 2) {
				g.blit(RenderPipelines.GUI_TEXTURED, PORTRAIT_BLOOD[i], px0, py0, 0.0F, 0.0F, PORTRAIT_W, PORTRAIT_H, PORTRAIT_W, PORTRAIT_H,
					(a << 24) | 0xFFFFFF);
			}
		}
		// the live blood: splats from the hits, runs trickling down
		drawBlood(g, px0, py0, px1, py1, fade);
		// a red veil over the figure that throbs with the heart, and flashes with a hit
		float veil = beat * 0.22F + flash * 0.3F + hurt * 0.08F;
		if (veil > 0.01F) {
			g.fill(px0, py0, px1, py1, argb(fade * veil, 0x7A0000));
		}
		// a dark band along the portrait's bottom, so the chest fades into the frame
		g.fillGradient(px0, py1 - 8, px1, py1, argb(0, 0), argb(fade * 0.75F, 0x050101));

		// Points: big, right-aligned next to the portrait
		String text = Integer.toString(points);
		int textW = font.width(text) * 2;
		int textY = py0 + 7;
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(infoRight - textW, textY);
		pose.scale(2, 2);
		g.text(font, text, 1, 1, argb(fade * 0.85F, DARK), false);
		g.text(font, text, 0, 0, argb(fade, WHITE), false);
		pose.popMatrix();

		// Points changing: "+10" / "-950" floating away up and to the left of them
		int anchorX = infoRight - textW - 5, anchorY = textY + 4;
		POPUPS.removeIf(p -> (now - p.at()) / 1.0E9F > POPUP_TIME);
		for (Popup p : POPUPS) {
			float t = (now - p.at()) / 1.0E9F / POPUP_TIME;
			float out = 1 - (1 - t) * (1 - t);
			float alpha = fade * Mth.clamp(t / 0.08F, 0, 1) * Mth.clamp((1 - t) / 0.45F, 0, 1);
			if (alpha <= 0.02F) {
				continue;
			}
			int x = Math.round(anchorX - font.width(p.text()) - out * 12);
			int y = Math.round(anchorY + p.drop() - out * 14);
			g.text(font, p.text(), x + 1, y + 1, argb(alpha * 0.8F, 0x100000), false);
			g.text(font, p.text(), x, y, argb(alpha, p.rgb()), false);
		}

		// Health bar
		int bx1 = infoRight, bx0 = bx1 - BAR_W, by1 = py1 - 2, by0 = by1 - BAR_H;
		float low = health < 0.35F ? 0.5F + 0.5F * Mth.sin(now / 1.0E9F * 8.0F) : 0;
		g.fill(bx0 - 1, by0 - 1, bx1 + 1, by1 + 1, argb(fade, mix(0x000000, 0x9A1010, Math.max(low * 0.8F, beat))));
		g.fill(bx0, by0, bx1, by1, argb(fade, 0x2A0606));
		int trailW = Math.round(BAR_W * trailHealth), fillW = Math.round(BAR_W * shownHealth);
		if (trailW > fillW) {
			g.fill(bx0 + fillW, by0, bx0 + trailW, by1, argb(fade, 0xE8CFC0));
		}
		if (fillW > 0) {
			g.fillGradient(bx0, by0, bx0 + fillW, by1, argb(fade, mix(0xD8301F, 0xFFFFFF, flash)), argb(fade, mix(0x8A0E0A, 0xFFFFFF, flash * 0.6F)));
			g.fill(bx0, by0, bx0 + fillW, by0 + 1, argb(fade * 0.25F, 0xFFFFFF));
		}
		// a notch for every two health (a heart's worth), while there are few enough to read
		int hearts = Math.round(max / 2);
		if (hearts > 1 && hearts <= 20) {
			for (int k = 1; k < hearts; k++) {
				int x = bx0 + Math.round(BAR_W * k / (float) hearts);
				g.fill(x, by0, x + 1, by1, argb(fade * 0.45F, 0x000000));
			}
		}

		// Teammates, above the panel: their face, name and points
		int count = Math.min(MAX_ROWS, mates.size());
		for (int i = 0; i < count; i++) {
			HudPayload.Mate m = mates.get(i);
			int ry1 = top - 3 - i * (ROW_H + ROW_GAP), ry0 = ry1 - ROW_H;
			plate(g, right - ROW_W, ry0, right, ry1, fade, 0xA8);
			boolean mateDowned = m.state() == 1, dead = m.state() == 2;
			float blink = mateDowned ? 0.5F + 0.5F * Mth.sin(now / 1.0E9F * 7.0F) : 0;
			int colour = dead ? 0x6A6060 : MATE_COLOURS[i % MATE_COLOURS.length];
			// the face, centred over the portrait
			int hx = (px0 + px1) / 2 - 4, hy = ry0 + 1;
			g.fill(hx - 1, hy - 1, hx + 9, hy + 9, argb(fade, mateDowned ? mix(0x1A0505, 0xE03020, blink) : 0x120404));
			face(g, m, hx, hy, argb(fade, dead ? 0x555555 : mateDowned ? mix(0xFFFFFF, 0xFF5040, blink) : 0xFFFFFF));
			String pts = Integer.toString(m.points());
			int ptsW = font.width(pts);
			g.text(font, pts, infoRight - ptsW + 1, ry0 + 2, argb(fade * 0.8F, DARK), false);
			g.text(font, pts, infoRight - ptsW, ry0 + 1, argb(fade, colour), false);
			int nameRight = infoRight - ptsW - 6, nameLeft = right - ROW_W + 4;
			String name = font.plainSubstrByWidth(m.name(), Math.max(0, nameRight - nameLeft));
			int nameColour = dead ? 0x5A5050 : mateDowned ? mix(0xB8AFAF, 0xFF4030, blink) : 0xB8AFAF;
			g.text(font, name, nameRight - font.width(name), ry0 + 1, argb(fade, nameColour), false);
		}
	}

	/** A dark backing from x0 to x1, solid on the right and fading out to the left. */
	private static void plate(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, float fade, int alpha) {
		strip(g, x0, y0, x1, y1, 0x050101, fade * alpha / 255.0F);
	}

	/** A band in one colour from x0 to x1 that fades out to the left (full from 45% of the way across). */
	private static void strip(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int rgb, float alpha) {
		int steps = 16;
		for (int i = 0; i < steps; i++) {
			int a = x0 + (x1 - x0) * i / steps, b = x0 + (x1 - x0) * (i + 1) / steps;
			float k = Mth.clamp((i + 1) / (steps * 0.45F), 0, 1);
			g.fill(a, y0, b, y1, argb(alpha * k * k, rgb));
		}
	}

	/** A teammate's face from their skin (the tab list knows it), or their initial if it does not. */
	private static void face(GuiGraphicsExtractor g, HudPayload.Mate m, int x, int y, int colour) {
		Minecraft mc = Minecraft.getInstance();
		PlayerInfo info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(m.id());
		if (info != null) {
			PlayerFaceExtractor.extractRenderState(g, info.getSkin().body().texturePath(), x, y, 8, info.showHat(), false, colour);
			return;
		}
		g.fill(x, y, x + 8, y + 8, 0xFF2A1010);
		String initial = m.name().isEmpty() ? "?" : m.name().substring(0, 1);
		g.text(mc.font, initial, x + 4 - mc.font.width(initial) / 2, y, colour, false);
	}

	/**
	 * The player's own figure, head and shoulders, standing at ease and lit, whatever they are doing in the world. The more
	 * hurt (0..1), the lower it slumps, the more its head hangs and the faster and deeper it breathes; a hit knocks the
	 * head back and to one side and flashes it red.
	 */
	private static void portrait(GuiGraphicsExtractor g, DeltaTracker delta, LocalPlayer player, int x0, int y0, int x1, int y1, long now,
		float hurt, float sinceHit) {
		Minecraft mc = Minecraft.getInstance();
		@SuppressWarnings({"unchecked", "rawtypes"})
		EntityRenderer<LocalPlayer, EntityRenderState> renderer = (EntityRenderer) mc.getEntityRenderDispatcher().getRenderer(player);
		EntityRenderState state = renderer.createRenderState(player, delta.getGameTimeDeltaPartialTick(false));
		if (!(state instanceof AvatarRenderState avatar)) {
			return;
		}
		float t = now / 1.0E9F;
		avatar.shadowPieces.clear();
		avatar.outlineColor = 0;
		avatar.nameTag = null;
		avatar.scoreText = null;
		avatar.displayFireAnimation = false;
		avatar.isInvisible = false;
		avatar.isInvisibleToPlayer = false;
		avatar.isSpectator = false;
		avatar.deathTime = 0.0F;
		avatar.pose = Pose.STANDING;
		avatar.isCrouching = false;
		avatar.isDiscrete = false;
		avatar.isPassenger = false;
		avatar.isFallFlying = false;
		avatar.isVisuallySwimming = false;
		avatar.swimAmount = 0.0F;
		avatar.walkAnimationSpeed = 0.0F;
		avatar.isAutoSpinAttack = false;
		avatar.bedOrientation = null;
		// the red hurt flash, briefly after each hit
		avatar.hasRedOverlay = sinceHit < 0.3F;
		// the knock of a hit: the head snaps back and away, and comes back
		float knock = sinceHit < 0.6F ? (float) Math.exp(-sinceHit * 9.0F) * Mth.sin(Math.min(sinceHit * 18.0F, Mth.PI) + 0.4F) : 0;
		knock *= 0.5F + Mth.clamp(hitSize * 3, 0, 1) * 0.5F;
		// turned a little towards the middle of the screen, swaying slowly (unsteadier when badly hurt); the head looking about
		// a little, hanging lower the more hurt they are, right down while downed
		float wobble = hurt * hurt * Mth.sin(t * 1.7F + 0.5F) * 4.0F;
		avatar.bodyRot = 180.0F + 14.0F + Mth.sin(t * 0.4F) * 5.0F + wobble + knock * hitSide * 6.0F;
		avatar.yRot = 4.0F + Mth.sin(t * 0.55F + 1.0F) * 5.0F * (1 - 0.5F * hurt) + knock * hitSide * 18.0F;
		float breathRate = 1.3F + 3.2F * hurt * hurt;           // radians a second: calm to panting
		float breath = Mth.sin(t * breathRate);
		avatar.xRot = -2.0F + Mth.sin(t * 0.3F) * 2.0F * (1 - hurt) + hurt * 16.0F + downedShown * 18.0F
			+ breath * hurt * 2.5F - knock * 22.0F;
		avatar.scale = 1.0F;
		avatar.boundingBoxWidth = 0.6F;
		avatar.boundingBoxHeight = 1.8F;
		avatar.swingAnimation = 0.0F;
		avatar.currentSwing = null;
		avatar.isUsingItem = false;
		// empty hands, arms at the sides
		avatar.rightArmPose = HumanoidModel.ArmPose.EMPTY;
		avatar.leftArmPose = HumanoidModel.ArmPose.EMPTY;
		avatar.rightHandItemStack = ItemStack.EMPTY;
		avatar.leftHandItemStack = ItemStack.EMPTY;
		avatar.rightHandItemState.clear();
		avatar.leftHandItemState.clear();
		avatar.id = PORTRAIT_ID;
		TacticalRenderStateAccess stance = (TacticalRenderStateAccess) avatar;
		stance.tacticalMovement$setStance(MovementStance.STANDING);
		stance.tacticalMovement$setProneBlend(0.0F);
		stance.tacticalMovement$setProneMove(0.0F);
		stance.tacticalMovement$setCrouchBlend(0.0F);
		stance.tacticalMovement$setCrouchMove(0.0F);
		stance.tacticalMovement$setSprintBlend(0.0F);
		stance.tacticalMovement$setSneakBlend(0.0F);
		stance.tacticalMovement$setHoldingSword(false);
		stance.tacticalMovement$setLocalPlayer(false);
		// slumped: the figure sits lower in the frame and leans forward, its shoulders rising and falling with each breath
		float slump = hurt * 0.07F + downedShown * 0.08F;
		float middle = PORTRAIT_MIDDLE + slump - breath * (0.008F + 0.03F * hurt) + knock * 0.03F;
		Quaternionf tilt = new Quaternionf().rotateX((4.0F + hurt * 9.0F + downedShown * 8.0F) * Mth.DEG_TO_RAD);
		Quaternionf upright = new Quaternionf().rotateZ(Mth.PI).mul(tilt);
		// the 3D picture is placed in screen pixels, without the pose: shift it by the pose's offset (HudSway) by hand
		int dx = Math.round(g.pose().m20()), dy = Math.round(g.pose().m21());
		g.entity(state, PORTRAIT_SCALE, new Vector3f(0.0F, middle, 0.0F), upright, tilt, x0 + dx, y0 + dy, x1 + dx, y1 + dy);
	}

	private static float smooth(float a, float b, float x) {
		float t = Mth.clamp((x - a) / (b - a), 0, 1);
		return t * t * (3 - 2 * t);
	}

	private static int argb(float alpha, int rgb) {
		return (Math.round(255 * Mth.clamp(alpha, 0, 1)) << 24) | (rgb & 0xFFFFFF);
	}

	private static int mix(int a, int b, float t) {
		t = Mth.clamp(t, 0, 1);
		int r = Math.round(Mth.lerp(t, (a >> 16) & 0xFF, (b >> 16) & 0xFF));
		int gr = Math.round(Mth.lerp(t, (a >> 8) & 0xFF, (b >> 8) & 0xFF));
		int bl = Math.round(Mth.lerp(t, a & 0xFF, b & 0xFF));
		return (r << 16) | (gr << 8) | bl;
	}
}
