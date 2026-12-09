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
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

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
// Only while the server says the player is in a game (HudPayload, from the MinecraftZombies plugin); while it is shown the
// vanilla hearts, hunger and armour are hidden. Hidden with the rest of the HUD (F1) and in the game-over cutscene.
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

	private record Popup(String text, int rgb, long at, float drop) {
	}

	private static boolean active;
	private static long activeSince;
	private static int points;
	private static List<HudPayload.Mate> mates = List.of();
	private static final List<Popup> POPUPS = new ArrayList<>();
	private static final Random JITTER = new Random();

	/** The health bar as drawn: the fill, the pale trail behind it, and when the player was last hit (nanos, 0 = never). */
	private static float shownHealth = -1, trailHealth = -1, lastHealth = -1;
	private static long hitAt, lastFrame;

	private PlayerHud() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(HudPayload.TYPE, (payload, context) -> {
			long now = System.nanoTime();
			if (!payload.active()) {
				clear();
				return;
			}
			if (!active) {
				active = true;
				activeSince = now;
				shownHealth = trailHealth = lastHealth = -1;
				POPUPS.clear();
			} else if (payload.points() != points) {
				int change = payload.points() - points;
				POPUPS.add(new Popup((change > 0 ? "+" : "") + change, change > 0 ? GAIN : SPEND, now, JITTER.nextFloat() * 6.0F - 3.0F));
				while (POPUPS.size() > 8) {
					POPUPS.remove(0);
				}
			}
			points = payload.points();
			mates = payload.mates();
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clear());
		HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, TacticalMovement.id("player_panel"), PlayerHud::render);
		// The panel shows the health: no hearts, hunger or armour while it is up
		for (Identifier vanilla : List.of(VanillaHudElements.HEALTH_BAR, VanillaHudElements.FOOD_BAR, VanillaHudElements.ARMOR_BAR)) {
			HudElementRegistry.replaceElement(vanilla, element -> (g, delta) -> {
				if (!shown()) {
					element.extractRenderState(g, delta);
				}
			});
		}
	}

	private static void clear() {
		active = false;
		mates = List.of();
		POPUPS.clear();
	}

	private static boolean shown() {
		return active && Minecraft.getInstance().player != null;
	}

	private static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
		if (!shown()) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		Font font = mc.font;
		long now = System.nanoTime();
		float dt = lastFrame == 0 ? 0 : Mth.clamp((now - lastFrame) / 1.0E9F, 0, 0.1F);
		lastFrame = now;
		float fade = Mth.clamp((now - activeSince) / 1.0E9F / FADE_IN, 0, 1);

		// Where: the bottom-right corner, lifted above the hotbar when the screen is too narrow for both side by side
		int w = g.guiWidth(), h = g.guiHeight();
		int right = w - MARGIN, bottom = h - MARGIN;
		if (right - PANEL_W < w / 2 + 91 + 4) {
			bottom = h - 30;
		}
		int px1 = right - 2, px0 = px1 - PORTRAIT_W, py1 = bottom - 2, py0 = py1 - PORTRAIT_H;
		int infoRight = px0 - 5;

		// Health: eased towards the real value; a hit leaves a pale trail that drains after a moment
		float max = Math.max(1, player.getMaxHealth());
		float health = Mth.clamp(player.getHealth() / max, 0, 1);
		if (shownHealth < 0) {
			shownHealth = trailHealth = health;
			lastHealth = player.getHealth();
		}
		if (player.getHealth() < lastHealth - 0.01F) {
			hitAt = now;
		}
		lastHealth = player.getHealth();
		shownHealth += (health - shownHealth) * Math.min(1, dt * (health < shownHealth ? 14 : 5));
		float sinceHit = hitAt == 0 ? 99 : (now - hitAt) / 1.0E9F;
		if (trailHealth < shownHealth) {
			trailHealth = shownHealth;
		} else if (sinceHit > TRAIL_HOLD) {
			trailHealth = Math.max(shownHealth, trailHealth - TRAIL_SPEED * dt);
		}
		float flash = sinceHit < HIT_FLASH ? 1 - sinceHit / HIT_FLASH : 0;

		// The panel's backing: dark, fading out to the left, with a thin red line along its top
		int top = py0 - 3;
		plate(g, right - PANEL_W, top, right, bottom, fade, 0xC8);
		strip(g, right - PANEL_W, top, right, top + 1, RED, fade * 0.9F);

		// The portrait: a dark red backdrop in a frame (red for a moment when hit), the player in it
		int frame = mix(0x1A0505, 0xE03020, flash);
		g.fill(px0 - 1, py0 - 1, px1 + 1, py1 + 1, argb(fade, frame));
		g.fillGradient(px0, py0, px1, py1, argb(fade, 0x2E0B0B), argb(fade, 0x070202));
		if (fade > 0.5F) {
			portrait(g, delta, player, px0, py0, px1, py1, now);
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
		g.fill(bx0 - 1, by0 - 1, bx1 + 1, by1 + 1, argb(fade, mix(0x000000, 0x9A1010, low * 0.8F)));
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
			boolean downed = m.state() == 1, dead = m.state() == 2;
			float blink = downed ? 0.5F + 0.5F * Mth.sin(now / 1.0E9F * 7.0F) : 0;
			int colour = dead ? 0x6A6060 : MATE_COLOURS[i % MATE_COLOURS.length];
			// the face, centred over the portrait
			int hx = (px0 + px1) / 2 - 4, hy = ry0 + 1;
			g.fill(hx - 1, hy - 1, hx + 9, hy + 9, argb(fade, downed ? mix(0x1A0505, 0xE03020, blink) : 0x120404));
			face(g, m, hx, hy, argb(fade, dead ? 0x555555 : downed ? mix(0xFFFFFF, 0xFF5040, blink) : 0xFFFFFF));
			String pts = Integer.toString(m.points());
			int ptsW = font.width(pts);
			g.text(font, pts, infoRight - ptsW + 1, ry0 + 2, argb(fade * 0.8F, DARK), false);
			g.text(font, pts, infoRight - ptsW, ry0 + 1, argb(fade, colour), false);
			int nameRight = infoRight - ptsW - 6, nameLeft = right - ROW_W + 4;
			String name = font.plainSubstrByWidth(m.name(), Math.max(0, nameRight - nameLeft));
			int nameColour = dead ? 0x5A5050 : downed ? mix(0xB8AFAF, 0xFF4030, blink) : 0xB8AFAF;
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

	/** The player's own figure, head and shoulders, standing at ease and lit, whatever they are doing in the world. */
	private static void portrait(GuiGraphicsExtractor g, DeltaTracker delta, LocalPlayer player, int x0, int y0, int x1, int y1, long now) {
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
		// turned a little towards the middle of the screen, swaying slowly; the head looking about a little
		avatar.bodyRot = 180.0F + 14.0F + Mth.sin(t * 0.4F) * 5.0F;
		avatar.yRot = 4.0F + Mth.sin(t * 0.55F + 1.0F) * 5.0F;
		avatar.xRot = -2.0F + Mth.sin(t * 0.3F) * 2.0F;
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
		Quaternionf tilt = new Quaternionf().rotateX(4.0F * Mth.DEG_TO_RAD);
		Quaternionf upright = new Quaternionf().rotateZ(Mth.PI).mul(tilt);
		g.entity(state, PORTRAIT_SCALE, new Vector3f(0.0F, PORTRAIT_MIDDLE, 0.0F), upright, tilt, x0, y0, x1, y1);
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
