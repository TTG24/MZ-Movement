package com.mzcod.tacticalmovement.client;

import com.mzcod.tacticalmovement.TacticalMovement;
import com.mzcod.tacticalmovement.client.animation.GunAnim;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.Scoreboard;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// The zombies game HUD that takes the place of the vanilla one while the player is in a game (PlayerHud.inGame), in the
// same dark-and-red style as the round tally (RoundHud) and the player panel (PlayerHud):
//  * no hotbar, XP bar, effects, air, chat or sidebar: the vanilla elements are hidden (chat still opens with T, and shows
//    its whole history there)
//  * the weapon, bottom-middle, where the hotbar was: its name (Pack-a-Punched: shimmering blue-violet), the clip big and
//    the reserve small, the clip as a row of rounds that empty shot by shot and refill on a reload (and fill as a progress
//    bar while reloading), and under it the weapons carried (guns, knife, grenades) with a red marker sliding to the one in
//    hand. The plugin writes a gun's ammo into its name ("M1911 8/32", "Reloading!"), so nothing new comes from the server.
//  * RELOAD / LOW AMMO / NO AMMO under the crosshair
//  * the perks above the round tally, as coloured tiles that pop in, the new one's name beside them for a moment
//  * the zombies left beside the round tally, and a teleporter link's countdown top-left (both from the sidebar, which is
//    hidden)
//  * chat as floating cards on the left (ChatFeed)
public final class GameHud {
	private static final int RED = 0xA80F0F, DARK = 0x3A0000, WHITE = 0xF2E6E6, DIM = 0x9A8A8A, LOW = 0xE23B30, AMBER = 0xF2D16B;
	private static final int SPENT = 0x2A1616, PAP_A = 0x7FB2FF, PAP_B = 0xD08CFF, LINK = 0x6FE3E3;

	/** The plugin's perk items, by name (PerkType), and each one's colour. */
	private static final String[] PERKS = {"Juggernog", "Speed Cola", "Quick Revive", "Double Tap", "Stamina Up", "PHD Flopper",
		"Deadshot Daiquiri", "Mule Kick", "Electric Cherry"};
	private static final int[] PERK_COLOURS = {0xD8302A, 0x3DCB55, 0x5FC2F0, 0xF0A030, 0xF2D94A, 0x9A5CE8, 0x8FA3B5, 0x8DB04A,
		0x4A8CFF};

	/** A gun's name as the plugin writes it: "<gun> <clip>/<reserve>". */
	private static final Pattern AMMO = Pattern.compile("^(.*?)\\s+(\\d+)\\s*/\\s*(\\d+)$");

	private static final int BOTTOM = 6, ICON = 16, ICON_GAP = 7, BAR_MAX_W = 118, BAR_H = 3, CLIP_SCALE = 2;
	private static final int PERK = 18, PERK_GAP = 4, CORNER = 10;
	private static final float SWITCH_TIME = 0.2F, KICK_TIME = 0.13F, SPENT_FLASH = 0.3F, REFILL_TIME = 0.3F;
	private static final float POP_TIME = 0.45F, PERK_NAME_TIME = 3.5F;

	/** A gun as read from its item: name, clip and reserve (-1 for an item that is not a gun), reloading, Pack-a-Punched. */
	private record Gun(String name, int clip, int reserve, boolean reloading, boolean pap) {
		boolean isGun() {
			return clip >= 0;
		}
	}


	// What each hotbar slot last held, to see shots and reloads, and to keep a gun's name and ammo while it says "Reloading!"
	private static final String[] SLOT_NAME = new String[9];
	private static final int[] SLOT_CLIP = new int[9], SLOT_RESERVE = new int[9];
	/** The fullest clip seen for each gun (a gun is bought and reloaded full), for the clip's rounds and "low". */
	private static final Map<String, Integer> MAX_CLIP = new HashMap<>();

	private static int shownSlot = -1;
	private static String shownName = "";
	private static long switchAt, shotAt, refillAt, lastFrame;
	private static int spentRound = -1;
	/** The red marker under the weapons, easing to the one in hand (gui x, NaN until first drawn). */
	private static float markerX = Float.NaN;

	/** Perks held, in slot order, and when each was first seen (for the pop). */
	private static final Map<String, Long> PERK_SINCE = new HashMap<>();
	private static int zombiesLeft = -1;
	private static long zombiesChangedAt;

	private GameHud() {
	}

	public static void register() {
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> reset());

		// While in a game the vanilla bits this replaces are hidden (hearts, hunger and armour: PlayerHud)
		for (Identifier vanilla : List.of(VanillaHudElements.HOTBAR, VanillaHudElements.INFO_BAR, VanillaHudElements.EXPERIENCE_LEVEL,
			VanillaHudElements.INFO_BAR_FOREGROUND, VanillaHudElements.HELD_ITEM_TOOLTIP, VanillaHudElements.SCOREBOARD,
			VanillaHudElements.CHAT, VanillaHudElements.MOB_EFFECTS, VanillaHudElements.AIR_BAR, VanillaHudElements.MOUNT_HEALTH)) {
			HudElementRegistry.replaceElement(vanilla, element -> (g, delta) -> {
				if (!PlayerHud.inGame()) {
					element.extractRenderState(g, delta);
				}
			});
		}
		HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, TacticalMovement.id("game_hud"), HudSway.wrap(GameHud::render));
	}

	private static void reset() {
		PERK_SINCE.clear();
		MAX_CLIP.clear();
		java.util.Arrays.fill(SLOT_NAME, null);
		shownSlot = -1;
		markerX = Float.NaN;
		zombiesLeft = -1;
	}

	private static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
		if (!PlayerHud.inGame()) {
			markerX = Float.NaN;
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		Font font = mc.font;
		long now = System.nanoTime();
		float dt = lastFrame == 0 ? 0 : Mth.clamp((now - lastFrame) / 1.0E9F, 0, 0.1F);
		lastFrame = now;
		float fade = PlayerHud.fadeIn();
		int w = g.guiWidth(), h = g.guiHeight();

		Inventory inv = player.getInventory();
		Gun[] slots = new Gun[9];
		List<Integer> weapons = new ArrayList<>();
		List<Integer> perks = new ArrayList<>();
		for (int i = 0; i < 9; i++) {
			ItemStack stack = inv.getItem(i);
			if (stack.isEmpty()) {
				SLOT_NAME[i] = null;
				continue;
			}
			slots[i] = read(i, stack);
			if (perkIndex(slots[i].name()) >= 0) {
				perks.add(i);
			} else {
				weapons.add(i);
			}
		}
		int selected = inv.getSelectedSlot();
		Gun held = slots[selected];
		ItemStack heldStack = inv.getItem(selected);
		if (held != null && perkIndex(held.name()) >= 0) {
			held = null;                                         // a perk in hand: nothing to show for it
		}
		weaponChanges(selected, held, now);

		weaponCard(g, font, player, inv, weapons, selected, held, heldStack, w, h, now, dt, fade);
		prompt(g, font, held, w, h, now, fade);
		int above = cornerTop(h);
		// the chat open over the bottom-left corner (ChatFeed's cards): its perks and zombies fade out of their way
		float corner = fade * (1 - ChatFeed.openAmount());
		above = zombies(g, font, mc, w, h, now, corner, above);
		above = perks(g, font, inv, slots, perks, h, now, corner, above);
		link(g, font, mc, w, fade);
		ChatFeed.renderFeed(g, font, w, above, now, fade);
	}

	// ---- reading the hotbar ----

	private static Gun read(int slot, ItemStack stack) {
		String raw = ChatFormatting.stripFormatting(stack.getHoverName().getString());
		raw = raw == null ? "" : raw.trim();
		boolean pap = false;
		ItemLore lore = stack.get(DataComponents.LORE);
		if (lore != null) {
			for (Component line : lore.lines()) {
				if (line.getString().toUpperCase().contains("PACK-A-PUNCH")) {
					pap = true;
				}
			}
		}
		Matcher m = AMMO.matcher(raw);
		if (m.matches()) {
			String name = m.group(1).trim();
			int clip = parse(m.group(2)), reserve = parse(m.group(3));
			MAX_CLIP.merge(name, clip, Math::max);
			if (name.equals(SLOT_NAME[slot]) && clip != SLOT_CLIP[slot]) {
				if (clip < SLOT_CLIP[slot]) {
					shotAt = System.nanoTime();
					spentRound = clip;
				} else {
					refillAt = System.nanoTime();
				}
			}
			SLOT_NAME[slot] = name;
			SLOT_CLIP[slot] = clip;
			SLOT_RESERVE[slot] = reserve;
			return new Gun(name, clip, reserve, false, pap);
		}
		if (GunItems.isGun(stack) && raw.toLowerCase().startsWith("reloading")) {
			String name = SLOT_NAME[slot] == null ? "" : SLOT_NAME[slot];
			return new Gun(name, Math.max(0, SLOT_CLIP[slot]), Math.max(0, SLOT_RESERVE[slot]), true, pap);
		}
		SLOT_NAME[slot] = null;
		return new Gun(raw, -1, -1, false, pap);
	}

	private static int parse(String digits) {
		try {
			return Integer.parseInt(digits);
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	/** The bottle of each perk (PERKS order) as PerkDrink shows it: the guns pack's mzguns:perk_<perk> model. */
	private static final String[] PERK_MODELS = {"juggernog", "speed_cola", "quick_revive", "double_tap", "stamin_up",
		"phd_flopper", "deadshot_daiq", "mule_kick", "electric_c"};
	private static final float BOTTLE_SCALE = 1.15F;
	private static final Map<String, ItemStack> BOTTLES = new HashMap<>();
	private static Object bottlesFor;

	/** The perk's bottle, or null when the guns pack (and so the model) is not loaded. */
	private static ItemStack bottle(String perk) {
		Minecraft mc = Minecraft.getInstance();
		if (bottlesFor != mc.getResourceManager()) {
			BOTTLES.clear();                                     // packs reloaded: look again
			bottlesFor = mc.getResourceManager();
		}
		return BOTTLES.computeIfAbsent(perk, p -> {
			String model = PERK_MODELS[perkIndex(p)];
			Identifier id = Identifier.fromNamespaceAndPath("mzguns", "perk_" + model);
			if (mc.getResourceManager().getResource(Identifier.fromNamespaceAndPath("mzguns", "items/perk_" + model + ".json")).isEmpty()) {
				return ItemStack.EMPTY;
			}
			ItemStack stack = new ItemStack(net.minecraft.world.item.Items.GLASS_BOTTLE);
			stack.set(DataComponents.ITEM_MODEL, id);
			return stack;
		}).isEmpty() ? null : BOTTLES.get(perk);
	}

	/**
	 * The mouse wheel in a game (MouseScrollWeaponsMixin): the next slot holding a weapon (not empty, not a perk) the way
	 * the wheel turned, round and round; -1 outside a game or with nothing to go to (the vanilla wheel then).
	 */
	public static int nextWeaponSlot(double wheel, int current) {
		Minecraft mc = Minecraft.getInstance();
		int step = (int) Math.signum(wheel);
		if (!PlayerHud.inGame() || mc.player == null || step == 0) {
			return -1;
		}
		Inventory inv = mc.player.getInventory();
		for (int k = 1; k <= 9; k++) {
			int slot = Math.floorMod(current - step * k, 9);
			ItemStack stack = inv.getItem(slot);
			if (!stack.isEmpty()) {
				String name = ChatFormatting.stripFormatting(stack.getHoverName().getString());
				if (name == null || perkIndex(name.trim()) < 0) {
					return slot;
				}
			}
		}
		return -1;
	}

	private static int perkIndex(String name) {
		for (int i = 0; i < PERKS.length; i++) {
			if (PERKS[i].equalsIgnoreCase(name)) {
				return i;
			}
		}
		return -1;
	}

	private static void weaponChanges(int selected, Gun held, long now) {
		String name = held == null ? "" : held.name();
		if (selected != shownSlot || !name.equals(shownName)) {
			// a gun turning into "Reloading!" and back keeps its name: no switch then
			shownSlot = selected;
			shownName = name;
			switchAt = now;
			spentRound = -1;
		}
	}

	// ---- the weapon, bottom-middle ----

	private static void weaponCard(GuiGraphicsExtractor g, Font font, LocalPlayer player, Inventory inv, List<Integer> weapons,
		int selected, Gun held, ItemStack heldStack, int w, int h, long now, float dt, float fade) {
		int cx = w / 2;
		int stripTop = h - BOTTOM - ICON;
		float sw = Mth.clamp(since(switchAt, now) / SWITCH_TIME, 0, 1);
		float swEase = ease(sw);

		// The weapons carried, the one in hand full size with the red marker under it; the rest smaller
		if (!weapons.isEmpty()) {
			int stripW = weapons.size() * ICON + (weapons.size() - 1) * ICON_GAP;
			int x = cx - stripW / 2;
			float target = Float.NaN;
			glow(g, cx, stripTop - 2, h - BOTTOM + 3, stripW / 2 + 26, 0x050101, fade * 0.55F);
			for (int slot : weapons) {
				ItemStack stack = inv.getItem(slot);
				boolean on = slot == selected;
				float s = on ? 1.0F : 0.72F;
				var pose = g.pose();
				pose.pushMatrix();
				pose.translate(x + ICON / 2.0F, stripTop + ICON / 2.0F + (on ? 0 : 1));
				pose.scale(s, s);
				pose.translate(-ICON / 2.0F, -ICON / 2.0F);
				g.item(stack, 0, 0);
				pose.popMatrix();
				if (on) {
					target = x + ICON / 2.0F;
				}
				x += ICON + ICON_GAP;
			}
			if (!Float.isNaN(target)) {
				markerX = Float.isNaN(markerX) ? target : markerX + (target - markerX) * Math.min(1, dt * 18);
				int mx = Math.round(markerX);
				g.fill(mx - 6, h - BOTTOM + 1, mx + 6, h - BOTTOM + 2, argb(fade, RED));
				g.fill(mx - 3, h - BOTTOM + 1, mx + 3, h - BOTTOM + 2, argb(fade, 0xE03020));
			}
		}
		if (held == null) {
			return;
		}

		int lift = Math.round((1 - swEase) * 5);
		float alpha = fade * swEase;
		int nameY;
		if (held.isGun()) {
			int barY = stripTop - 5 - BAR_H + lift;
			int rowBottom = barY - 3;                            // the ammo numbers' baseline
			nameY = rowBottom - 7 * CLIP_SCALE - 4 - 7;
			glow(g, cx, nameY - 3, barY + BAR_H + 3, 92, 0x050101, fade * 0.7F);
			ammo(g, font, player, held, cx, rowBottom, barY, now, alpha);
		} else {
			nameY = stripTop - 6 - 7 + lift;
			glow(g, cx, nameY - 3, nameY + 10, 70, 0x050101, fade * 0.6F);
		}

		// The name, spaced out, with a red rule either side that fades away (grenades and the like: how many, after it)
		String name = held.name().toUpperCase() + (!held.isGun() && heldStack.getCount() > 1 ? "  x" + heldStack.getCount() : "");
		int nameW = spacedWidth(font, name, 1);
		int nx = cx - nameW / 2;
		for (int side = -1; side <= 1; side += 2) {
			int from = side < 0 ? nx - 6 : nx + nameW + 6;
			rule(g, from, nameY + 3, side, 44, RED, alpha * 0.9F);
		}
		float t = now / 1.0E9F;
		final boolean pap = held.pap();
		spaced(g, font, name, nx, nameY, 1, i -> {
			if (!pap) {
				return argb(alpha, WHITE);
			}
			// Pack-a-Punched: the letters ripple blue to violet, and a white sheen runs across now and then
			float sheen = (float) Math.exp(-Math.pow(((t * 0.6F) % 1.6F) * (name.length() + 6) - 3 - i, 2) / 2.0F);
			int c = mix(PAP_A, PAP_B, 0.5F + 0.5F * Mth.sin(t * 2.2F + i * 0.45F));
			return argb(alpha, mix(c, 0xFFFFFF, sheen * 0.85F));
		});
	}

	/** The clip (big), the reserve (small) and the clip's rounds; while reloading, RELOADING and the reload's progress. */
	private static void ammo(GuiGraphicsExtractor g, Font font, LocalPlayer player, Gun gun, int cx, int rowBottom, int barY, long now,
		float alpha) {
		int max = Math.max(1, Math.max(gun.clip(), MAX_CLIP.getOrDefault(gun.name(), gun.clip())));
		boolean low = gun.clip() <= Math.max(1, max / 4);
		float t = now / 1.0E9F;
		float pulse = 0.5F + 0.5F * Mth.sin(t * 9.0F);

		// the clip's rounds (a bar when there are too many to draw one by one)
		int tick = max <= 60 ? Mth.clamp((BAR_MAX_W + 1) / max - 1, 1, 4) : 0;
		int barW = tick > 0 ? max * (tick + 1) - 1 : BAR_MAX_W;
		int bx = cx - barW / 2;
		g.fill(bx - 1, barY - 1, bx + barW + 1, barY + BAR_H + 1, argb(alpha * 0.75F, 0x000000));
		if (gun.reloading()) {
			float p = GunAnim.reload(player.getId());
			g.fill(bx, barY, bx + barW, barY + BAR_H, argb(alpha, SPENT));
			if (p >= 0) {
				int fill = Math.round(barW * Mth.clamp(p, 0, 1));
				g.fillGradient(bx, barY, bx + fill, barY + BAR_H, argb(alpha, 0xE03020), argb(alpha, 0x8A0E0A));
				g.fill(bx + Math.max(0, fill - 2), barY, bx + fill, barY + BAR_H, argb(alpha, WHITE));
			} else {
				// no progress from the server: a light sweeping along
				int at = Math.round(((t * 0.9F) % 1.0F) * (barW + 20)) - 10;
				for (int k = -10; k <= 10; k++) {
					int x = bx + at + k;
					if (x >= bx && x < bx + barW) {
						g.fill(x, barY, x + 1, barY + BAR_H, argb(alpha * (1 - Math.abs(k) / 10.0F), 0xE03020));
					}
				}
			}
			String text = "RELOADING";
			int tw = spacedWidth(font, text, 2);
			spaced(g, font, text, cx - tw / 2, rowBottom - 9, 2, i -> argb(alpha, mix(DIM, WHITE, 0.5F + 0.5F * Mth.sin(t * 6 - i * 0.5F))));
			return;
		}
		float refill = Mth.clamp(since(refillAt, now) / REFILL_TIME, 0, 1);
		float spent = since(shotAt, now) / SPENT_FLASH;
		int full = low ? LOW : WHITE;
		for (int i = 0; i < (tick > 0 ? max : 1); i++) {
			if (tick == 0) {
				int fill = Math.round(barW * gun.clip() / (float) max * refill);
				g.fill(bx, barY, bx + barW, barY + BAR_H, argb(alpha, SPENT));
				g.fill(bx, barY, bx + fill, barY + BAR_H, argb(alpha, full));
				break;
			}
			int x = bx + i * (tick + 1);
			boolean in = i < Math.round(gun.clip() * refill);   // a reload fills them in left to right
			int c = in ? full : SPENT;
			if (!in && i == spentRound && spent < 1) {
				c = mix(SPENT, 0xFFFFFF, 1 - spent);
			}
			g.fill(x, barY, x + tick, barY + BAR_H, argb(alpha * (in ? 0.95F : 0.9F), c));
		}

		// the clip, big, right of the middle's slash; a little kick and a flash with every shot
		float k = since(shotAt, now) / KICK_TIME;
		float kick = k < 1 ? Mth.sin(k * Mth.PI) : 0;
		float scale = CLIP_SCALE + 0.22F * kick;
		String clip = Integer.toString(gun.clip());
		int clipColour = gun.clip() == 0 ? LOW : low ? mix(WHITE, LOW, pulse) : WHITE;
		clipColour = mix(clipColour, 0xFFFFFF, kick * 0.6F);
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(cx - 5 - font.width(clip) * scale, rowBottom - 7 * scale);
		pose.scale(scale, scale);
		g.text(font, clip, 1, 1, argb(alpha * 0.85F, DARK), false);
		g.text(font, clip, 0, 0, argb(alpha, clipColour), false);
		pose.popMatrix();

		// a slanted slash between them
		for (int row = 0; row < 12; row++) {
			int x = cx + 1 - row / 4;
			g.fill(x, rowBottom - 12 + row, x + 1, rowBottom - 11 + row, argb(alpha * 0.9F, RED));
		}
		// the reserve, small
		String reserve = Integer.toString(gun.reserve());
		g.text(font, reserve, cx + 5, rowBottom - 8, argb(alpha, gun.reserve() == 0 ? LOW : DIM), true);
	}

	/** Under the crosshair: RELOAD (clip low, rounds left to load), LOW AMMO (the last few rounds), NO AMMO. */
	private static void prompt(GuiGraphicsExtractor g, Font font, Gun held, int w, int h, long now, float fade) {
		if (held == null || !held.isGun() || held.reloading()) {
			return;
		}
		int max = Math.max(1, Math.max(held.clip(), MAX_CLIP.getOrDefault(held.name(), held.clip())));
		boolean low = held.clip() <= Math.max(1, max / 4);
		String text;
		int colour;
		float t = now / 1.0E9F;
		if (held.clip() == 0 && held.reserve() == 0) {
			text = "NO AMMO";
			colour = LOW;
		} else if (low && held.reserve() > 0) {
			text = "RELOAD";
			colour = mix(WHITE, LOW, 0.5F + 0.5F * Mth.sin(t * 7.0F));
		} else if (low) {
			text = "LOW AMMO";
			colour = AMBER;
		} else {
			return;
		}
		int tw = spacedWidth(font, text, 2);
		int x = w / 2 - tw / 2, y = h / 2 + 16;
		glow(g, w / 2, y - 3, y + 10, tw / 2 + 18, 0x050101, fade * 0.5F);
		spaced(g, font, text, x, y, 2, i -> argb(fade, colour));
	}

	// ---- bottom-left: round, zombies left, perks ----

	/** The top of the round tally in the corner (or the corner itself with none there). */
	private static int cornerTop(int h) {
		int[] size = RoundHud.cornerSize();
		return h - CORNER - (size == null ? 0 : size[1]);
	}

	/** The zombies still to kill (the sidebar's "Zombies Left"), beside the round tally. */
	private static int zombies(GuiGraphicsExtractor g, Font font, Minecraft mc, int w, int h, long now, float fade, int above) {
		int left = sidebar(mc, "Zombies Left");
		if (left != zombiesLeft) {
			zombiesChangedAt = now;
			zombiesLeft = left;
		}
		int[] size = RoundHud.cornerSize();
		if (left < 0 || size == null) {
			return above;
		}
		int x = CORNER + size[0] + 12, bottom = h - CORNER;
		float flash = 1 - Mth.clamp(since(zombiesChangedAt, now) / 0.35F, 0, 1);
		String count = Integer.toString(left);
		g.text(font, count, x, bottom - 17, argb(fade, mix(WHITE, LOW, flash)), true);
		spaced(g, font, "ZOMBIES", x, bottom - 7, 1, i -> argb(fade * 0.9F, DIM));
		return above;
	}

	/** The perks, as tiles above the round tally; returns the top of what is drawn. */
	private static int perks(GuiGraphicsExtractor g, Font font, Inventory inv, Gun[] slots, List<Integer> perkSlots, int h, long now,
		float fade, int above) {
		List<String> held = new ArrayList<>();
		for (int slot : perkSlots) {
			held.add(PERKS[perkIndex(slots[slot].name())]);
		}
		PERK_SINCE.keySet().removeIf(p -> !held.contains(p));
		if (held.isEmpty()) {
			return above;
		}
		int y = above - 8 - PERK;
		String newest = null;
		long newestAt = 0;
		for (int i = 0; i < held.size(); i++) {
			String perk = held.get(i);
			long at = PERK_SINCE.computeIfAbsent(perk, p -> now);
			if (at >= newestAt) {
				newestAt = at;
				newest = perk;
			}
			int colour = PERK_COLOURS[perkIndex(perk)];
			int x = CORNER + i * (PERK + PERK_GAP);
			float s = since(at, now);
			float pop = Mth.clamp(s / POP_TIME, 0, 1);
			// pops in big, dips a little under its size, settles
			float scale = 1 + 0.7F * (1 - pop) * (1 - pop) * Mth.cos(pop * Mth.PI * 2.5F);
			float a = fade * Mth.clamp(s / 0.12F, 0, 1);
			if (a <= 0.02F) {
				continue;                                        // the bottle would not fade with it
			}
			float shine = (1 - pop) * 0.8F;
			var pose = g.pose();
			pose.pushMatrix();
			pose.translate(x + PERK / 2.0F, y + PERK / 2.0F);
			pose.scale(scale, scale);
			pose.translate(-PERK / 2.0F, -PERK / 2.0F);
			// a dark tile, the perk's colour glowing up from its bottom like the drink in the bottle, its colour round the edge
			g.fill(0, 0, PERK, PERK, argb(a * 0.85F, 0x0A0505));
			g.fillGradient(1, 5, PERK - 1, PERK - 1, argb(0, colour), argb(a * 0.55F, colour));
			g.fill(0, 0, PERK, 1, argb(a, colour));
			g.fill(0, PERK - 1, PERK, PERK, argb(a, colour));
			g.fill(0, 1, 1, PERK - 1, argb(a, colour));
			g.fill(PERK - 1, 1, PERK, PERK - 1, argb(a, colour));
			if (shine > 0.01F) {
				g.fill(1, 1, PERK - 1, PERK - 1, argb(a * shine, 0xFFFFFF));
			}
			// the perk's own bottle from the server's gun pack (a little bigger than the tile), or the plain item without it
			ItemStack bottle = bottle(perk);
			if (bottle != null) {
				pose.pushMatrix();
				pose.translate(PERK / 2.0F, PERK / 2.0F);
				pose.scale(BOTTLE_SCALE * a, BOTTLE_SCALE * a);                 // shrinks away as its tile fades
				g.item(bottle, -8, -8);
				pose.popMatrix();
			} else {
				g.item(inv.getItem(perkSlots.get(i)), 1, 1);
			}
			pose.popMatrix();
		}
		// the newest perk's name beside the row for a few seconds
		float s = since(newestAt, now);
		if (newest != null && s < PERK_NAME_TIME) {
			float a = fade * Mth.clamp((s - 0.15F) / 0.25F, 0, 1) * Mth.clamp((PERK_NAME_TIME - s) / 0.8F, 0, 1);
			int x = CORNER + held.size() * (PERK + PERK_GAP) + 4 + Math.round((1 - ease(Mth.clamp(s / 0.4F, 0, 1))) * -8);
			int colour = PERK_COLOURS[perkIndex(newest)];
			if (a > 0.02F) {
				spaced(g, font, newest.toUpperCase(), x, y + 5, 1, i -> argb(a, mix(colour, 0xFFFFFF, 0.25F)));
			}
		}
		return y;
	}

	// ---- top: the teleporter link countdown ----

	private static void link(GuiGraphicsExtractor g, Font font, Minecraft mc, int w, float fade) {
		int seconds = sidebar(mc, "Link Teleporter");
		if (seconds < 0) {
			return;
		}
		// top-left, clear of the boss bars in the middle: a dark band with a teal edge, the time ticking down (red at the end)
		String label = "LINK";
		String time = seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
		int lw = spacedWidth(font, label, 2), tw = font.width(time);
		int x = CORNER - 2, y = 8;
		fadeRight(g, x, y - 3, x + lw + tw + 44, y + 10, 0x050101, fade * 0.72F);
		g.fill(x, y - 3, x + 2, y + 10, argb(fade, LINK));
		spaced(g, font, label, x + 7, y, 2, i -> argb(fade, LINK));
		float blink = seconds <= 10 ? 0.5F + 0.5F * Mth.sin(System.nanoTime() / 1.0E9F * 8.0F) : 0;
		g.text(font, time, x + 7 + lw + 8, y, argb(fade, mix(WHITE, LOW, seconds <= 10 ? 0.6F + 0.4F * blink : 0)), true);
	}

	/** A line of the sidebar (shown by the plugin, hidden here) by its name, or -1 when it is not there. */
	private static int sidebar(Minecraft mc, String name) {
		if (mc.level == null) {
			return -1;
		}
		Scoreboard board = mc.level.getScoreboard();
		Objective objective = board.getDisplayObjective(DisplaySlot.SIDEBAR);
		if (objective == null) {
			return -1;
		}
		for (PlayerScoreEntry entry : board.listPlayerScores(objective)) {
			String owner = ChatFormatting.stripFormatting(entry.ownerName().getString());
			if (owner != null && owner.trim().equalsIgnoreCase(name)) {
				return entry.value();
			}
		}
		return -1;
	}

	// ---- drawing ----

	/** A band in one colour centred on cx, solid in the middle and fading out to both sides. */
	private static void glow(GuiGraphicsExtractor g, int cx, int y0, int y1, int half, int rgb, float alpha) {
		int steps = 14;
		for (int i = 0; i < steps; i++) {
			int a = half * i / steps, b = half * (i + 1) / steps;
			float k = 1 - i / (float) steps;
			int c = argb(alpha * k * (0.4F + 0.6F * k), rgb);
			g.fill(cx - b, y0, cx - a, y1, c);
			g.fill(cx + a, y0, cx + b, y1, c);
		}
	}

	/** A band from x0 to x1, solid on the left and fading out to the right. */
	private static void fadeRight(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int rgb, float alpha) {
		int steps = 14;
		for (int i = 0; i < steps; i++) {
			int a = x0 + (x1 - x0) * i / steps, b = x0 + (x1 - x0) * (i + 1) / steps;
			float k = Mth.clamp((steps - i) / (steps * 0.55F), 0, 1);
			g.fill(a, y0, b, y1, argb(alpha * k * k, rgb));
		}
	}

	/** A 1 px line from x going `len` px to one side (dir -1 left, 1 right), fading out. */
	private static void rule(GuiGraphicsExtractor g, int x, int y, int dir, int len, int rgb, float alpha) {
		int steps = 12;
		for (int i = 0; i < steps; i++) {
			int a = len * i / steps, b = len * (i + 1) / steps;
			int c = argb(alpha * (1 - i / (float) steps), rgb);
			if (dir < 0) {
				g.fill(x - b, y, x - a, y + 1, c);
			} else {
				g.fill(x + a, y, x + b, y + 1, c);
			}
		}
	}

	private static int spacedWidth(Font font, String text, int spacing) {
		int width = 0;
		for (int i = 0; i < text.length(); i++) {
			width += font.width(String.valueOf(text.charAt(i))) + spacing;
		}
		return Math.max(0, width - spacing);
	}

	/** Text with extra room between the letters, each letter in its own colour (by index), with a dark shadow. */
	private static void spaced(GuiGraphicsExtractor g, Font font, String text, int x, int y, int spacing,
		java.util.function.IntUnaryOperator colour) {
		for (int i = 0; i < text.length(); i++) {
			String c = String.valueOf(text.charAt(i));
			int argb = colour.applyAsInt(i);
			int alpha = (argb >>> 24) & 0xFF;
			if (alpha > 3) {
				g.text(font, c, x + 1, y + 1, ((alpha * 0xC0 / 255) << 24) | 0x100000, false);
				g.text(font, c, x, y, argb, false);
			}
			x += font.width(c) + spacing;
		}
	}

	private static float since(long at, long now) {
		return at == 0 ? 99 : (now - at) / 1.0E9F;
	}

	private static float ease(float t) {
		t = Mth.clamp(t, 0, 1);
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
