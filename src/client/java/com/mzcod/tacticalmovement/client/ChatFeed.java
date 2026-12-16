package com.mzcod.tacticalmovement.client;

import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.TextAlignment;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.joml.Matrix3x2f;

import java.util.ArrayList;
import java.util.List;

// Chat in a zombies game (PlayerHud.inGame), in place of the vanilla chat, as floating cards: each message on its own dark
// card with a red edge and a soft shadow under it, every card bobbing gently on its own.
//  * Chat closed: the last few messages, on the left above the perks. A new one swings in from the left (overshooting a
//    little, its edge flashing), pushes the older ones up (they glide), and after a few seconds drifts up and fades out.
//  * Chat open (T): the whole history (up to MAX_HISTORY), scrolled with the wheel. The cards cascade in as it opens. The
//    card under the mouse lifts towards it: it grows a little, its shadow drops further, its edge and body brighten, while
//    the others dim. The whole stack leans a little towards the mouse, the cards nearest it the most. Text in the cards
//    keeps its hover tooltips and clicks (ChatScreenFancyMixin).
//  * The chat's input line becomes a dark band with a red edge to match.
// Outside a game the vanilla chat is left alone.
public final class ChatFeed {
	private static final int RED = 0xA80F0F, BRIGHT = 0xE8402A, BODY = 0x1A0D0D, BODY_HOVER = 0x301414, WHITE_HOT = 0xFFD8C8;
	private static final int CORNER = 10, GAP = 3, PAD_L = 8, PAD_R = 10, LINE = 9, MAX_HISTORY = 100, FEED_MAX = 5;
	/** Chat closed: a message swings in over IN, stays STAY, then drifts away over OUT (seconds). */
	private static final float IN = 0.45F, STAY = 7.0F, OUT = 1.0F;
	/** How much a hovered card grows, and how far it moves towards the mouse (gui px). */
	private static final float HOVER_GROW = 0.08F, HOVER_SHIFT = 4.0F;

	private static final class Card {
		final Component text;
		final long at;
		final float phase;
		/** Where it is drawn (its top), easing to where it belongs: closed and open are separate. */
		float feedY = Float.NaN, openY = Float.NaN;
		/** 0..1: the mouse over it (eased). */
		float hover;
		/** How far it leans towards the mouse this frame (gui px). */
		float followX, followY;
		private List<FormattedCharSequence> lines = List.of();
		private int linesFor = -1;
		int lineW;

		Card(Component text, long at) {
			this.text = text;
			this.at = at;
			this.phase = (float) ((at / 1_000_000L) % 6283) / 1000.0F;
		}

		List<FormattedCharSequence> lines(Font font, int width) {
			if (width != linesFor) {
				lines = font.split(text, width);
				linesFor = width;
				lineW = 0;
				for (FormattedCharSequence line : lines) {
					lineW = Math.max(lineW, font.width(line));
				}
			}
			return lines;
		}

		int height() {
			return lines.size() * LINE + 5;
		}

		int width() {
			return lineW + PAD_L + PAD_R;
		}
	}

	/** A line of text as drawn with the chat open, to find what a click lands on. */
	private record Drawn(Matrix3x2f pose, int x, int y, FormattedCharSequence text) {
	}

	private static final List<Card> CARDS = new ArrayList<>();
	private static final List<Drawn> DRAWN = new ArrayList<>();
	private static long lastFrame, lastOpenFrame, openedAt;
	/** The open stack's lean towards the mouse (eased, gui px): FOLLOW px per px away, at most FOLLOW_MAX. */
	private static float followX, followY;
	private static final float FOLLOW = 0.03F, FOLLOW_MAX = 6.0F;
	private static int scroll;
	/** Dev client only (DevCommands #mouse): a pretend mouse for the cards, so hovering can be tried without the real one. */
	public static int devMouseX = -1, devMouseY = -1;

	private ChatFeed() {
	}

	public static void register() {
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			if (!overlay) {
				add(message);
			}
		});
		ClientReceiveMessageEvents.CHAT.register((message, signed, sender, type, time) -> add(message));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			CARDS.clear();
			DRAWN.clear();
		});
	}

	private static void add(Component message) {
		if (message.getString().isBlank()) {
			return;
		}
		CARDS.add(new Card(message, System.nanoTime()));
		while (CARDS.size() > MAX_HISTORY) {
			CARDS.remove(0);
		}
		if (scroll > 0) {
			scroll++;                                            // scrolled back: stay on the same messages
		}
	}

	private static float openShown;
	private static long openShownAt;

	/** 0..1: the chat open (eased), for what sits under its cards to fade out of their way (RoundHud, GameHud's perks). */
	public static float openAmount() {
		long now = System.nanoTime();
		float dt = openShownAt == 0 ? 0 : Math.clamp((now - openShownAt) / 1.0E9F, 0, 0.1F);
		openShownAt = now;
		boolean open = active() && Minecraft.getInstance().gui.screen() instanceof ChatScreen;
		openShown += ((open ? 1 : 0) - openShown) * Math.min(1, dt * 10);
		return openShown;
	}

	/** True while the chat cards are drawn instead of the vanilla chat (in a game). */
	public static boolean active() {
		return PlayerHud.inGame();
	}

	private static float frame(long now) {
		float dt = lastFrame == 0 ? 0 : Math.clamp((now - lastFrame) / 1.0E9F, 0, 0.1F);
		lastFrame = now;
		return dt;
	}

	// ---- chat closed: the last few, fading away ----

	/** The recent messages, bottom-left above `above` (GameHud). */
	static void renderFeed(GuiGraphicsExtractor g, Font font, int w, int above, long now, float fade) {
		if (Minecraft.getInstance().gui.screen() instanceof ChatScreen || CARDS.isEmpty()) {
			return;
		}
		float dt = frame(now);
		int width = Math.min(250, w / 3) - PAD_L - PAD_R;
		float bottom = above - 10;
		ActiveTextCollector text = g.textRenderer(GuiGraphicsExtractor.HoveredTextEffects.NONE);
		int shown = 0;
		for (int i = CARDS.size() - 1; i >= 0 && shown < FEED_MAX; i--) {
			Card c = CARDS.get(i);
			float s = since(c.at, now);
			if (s > STAY + OUT) {
				break;                                           // older ones are gone too
			}
			c.lines(font, width);
			int h = c.height();
			float target = bottom - h;
			if (target < 20) {
				break;
			}
			c.feedY = Float.isNaN(c.feedY) ? target : c.feedY + (target - c.feedY) * Math.min(1, dt * 12);
			float in = backOut(Math.clamp(s / IN, 0, 1));
			float out = ease(Math.clamp((s - STAY) / OUT, 0, 1));
			float alpha = fade * Math.clamp(s / 0.12F, 0, 1) * (1 - out);
			float fresh = 1 - Math.clamp(s / 0.7F, 0, 1);
			float x = CORNER - 2 + (1 - in) * -28;
			draw(g, text, c, x, c.feedY - out * 10, 0.9F + 0.1F * in, alpha, 0, fresh, now, false);
			bottom = target - GAP;
			shown++;
		}
	}

	// ---- chat open: the history, with the mouse ----

	/** With the chat open (ChatScreen, in a game), in place of the vanilla chat lines. */
	public static void renderOpen(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
		if (devMouseX >= 0) {
			mouseX = devMouseX;
			mouseY = devMouseY;
		}
		long now = System.nanoTime();
		float dt = frame(now);
		if (now - lastOpenFrame > 200_000_000L) {
			// just opened: start at the newest, and cascade in
			openedAt = now;
			scroll = 0;
			followX = followY = 0;
			for (Card c : CARDS) {
				c.openY = Float.NaN;
				c.hover = 0;
			}
		}
		lastOpenFrame = now;
		DRAWN.clear();
		if (CARDS.isEmpty()) {
			return;
		}
		int w = g.guiWidth(), h = g.guiHeight();
		int width = Math.min(320, w / 2) - PAD_L - PAD_R;
		scroll = Math.clamp(scroll, 0, CARDS.size() - 1);

		// where each card goes, newest at the bottom just above the input line, as many as fit
		List<Card> shown = new ArrayList<>();
		float bottom = h - 14 - 8;
		for (int i = CARDS.size() - 1 - scroll; i >= 0; i--) {
			Card c = CARDS.get(i);
			c.lines(font, width);
			float target = bottom - c.height();
			if (target < 12 && !shown.isEmpty()) {
				break;
			}
			c.openY = Float.isNaN(c.openY) ? target : c.openY + (target - c.openY) * Math.min(1, dt * 14);
			shown.add(c);
			bottom = target - GAP;
		}

		// the stack leans a little towards the mouse, the cards nearest it the most
		float stackTop = shown.get(shown.size() - 1).openY, stackBottom = h - 14 - 8;
		float targetX = Math.clamp((mouseX - (CORNER + width / 2.0F)) * FOLLOW, -FOLLOW_MAX, FOLLOW_MAX);
		float targetY = Math.clamp((mouseY - (stackTop + stackBottom) / 2.0F) * FOLLOW, -FOLLOW_MAX * 0.7F, FOLLOW_MAX * 0.7F);
		followX += (targetX - followX) * Math.min(1, dt * 6);
		followY += (targetY - followY) * Math.min(1, dt * 6);
		for (Card c : shown) {
			float near = 1 - Math.clamp(Math.abs(c.openY + c.height() / 2.0F - mouseY) / 90.0F, 0, 1);
			float lean = 0.6F + 0.4F * near;
			c.followX = followX * lean;
			c.followY = followY * lean;
		}

		// the one under the mouse (as it sits now, not grown)
		Card hovered = null;
		for (Card c : shown) {
			float x0 = CORNER - 2 + c.followX, x1 = x0 + c.width() + 16, y0 = c.openY + c.followY;
			if (mouseX >= x0 && mouseX < x1 && mouseY >= y0 && mouseY < y0 + c.height()) {
				hovered = c;
			}
		}
		ActiveTextCollector text = g.textRenderer(GuiGraphicsExtractor.HoveredTextEffects.TOOLTIP_AND_CURSOR);
		for (int k = 0; k < shown.size(); k++) {
			Card c = shown.get(k);
			c.hover += ((c == hovered ? 1 : 0) - c.hover) * Math.min(1, dt * 14);
			if (c == hovered) {
				continue;                                        // drawn last, over its neighbours
			}
			float in = backOut(Math.clamp((since(openedAt, now) - k * 0.03F) / 0.32F, 0, 1));
			float alpha = Math.clamp(in * 3, 0, 1) * (hovered != null ? 0.72F : 1.0F);
			draw(g, text, c, CORNER - 2 + (1 - in) * -24 + c.followX, c.openY + c.followY, 0.92F + 0.08F * in, alpha, c.hover, 0, now, true);
		}
		if (hovered != null) {
			g.nextStratum();
			int k = shown.indexOf(hovered);
			float in = backOut(Math.clamp((since(openedAt, now) - k * 0.03F) / 0.32F, 0, 1));
			draw(g, text, hovered, CORNER - 2 + (1 - in) * -24 + hovered.followX, hovered.openY + hovered.followY, 0.92F + 0.08F * in, 1,
				hovered.hover, 0, now, true);
		}

		// more above or below: a thin red track on the left with the part in view lit
		if (shown.size() < CARDS.size()) {
			int top = Math.round(shown.get(shown.size() - 1).openY), base = h - 14 - 8;
			int span = Math.max(1, base - top);
			float viewFrom = (CARDS.size() - scroll - shown.size()) / (float) CARDS.size();
			float viewTo = (CARDS.size() - scroll) / (float) CARDS.size();
			g.fill(2, top, 3, base, argb(0.35F, RED));
			g.fill(2, top + Math.round(span * viewFrom), 3, top + Math.round(span * viewTo), argb(1, BRIGHT));
		}
	}

	/** The mouse wheel with the chat open: up goes back through the history. */
	public static void scroll(int amount) {
		if (amount == 0) {
			return;
		}
		int step = Math.abs(amount) >= 7 ? 2 : 1;
		scroll = Math.max(0, scroll + (amount > 0 ? step : -step));
	}

	/** A click with the chat open: what text (and so what click action) is under it. */
	public static void findClicked(ActiveTextCollector finder) {
		for (Drawn d : DRAWN) {
			finder.accept(TextAlignment.LEFT, d.x(), d.y(), new ActiveTextCollector.Parameters(d.pose()), d.text());
		}
	}

	/** The chat's input line: a dark band with a red edge and a red line along its top, fading out to the right. */
	public static void inputBar(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1) {
		band(g, x0, y0, x1, y1, BODY, 0.85F);
		band(g, x0, y0 - 1, x0 + (x1 - x0) / 2, y0, RED, 0.9F);
		g.fill(x0, y0, x0 + 2, y1, argb(1, RED));
	}

	// ---- one card ----

	/**
	 * A card at (x, y) (its top-left, gui px, fractions kept so it floats smoothly), grown by `scale` round its left middle.
	 * hover 0..1 lifts it towards the mouse; fresh 0..1 lights its edge (a message just in).
	 */
	private static void draw(GuiGraphicsExtractor g, ActiveTextCollector text, Card c, float x, float y, float scale, float alpha,
		float hover, float fresh, long now, boolean clickable) {
		if (alpha <= 0.01F) {
			return;
		}
		float t = now / 1.0E9F;
		// every card bobs on its own, a fraction of a pixel, so the stack looks like it hangs in the air
		float bobY = Mth.sin(t * 1.5F + c.phase) * 0.7F, bobX = Mth.sin(t * 1.05F + c.phase * 1.7F) * 0.4F;
		int h = c.height(), cw = c.width();
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(x + bobX + hover * HOVER_SHIFT, y + bobY - hover * 1.5F);
		float s = scale * (1 + HOVER_GROW * hover);
		pose.translate(0, h / 2.0F);
		pose.scale(s, s);
		pose.translate(0, -h / 2.0F);

		// the shadow, a soft double one, further down the higher it floats
		int drop = 2 + Math.round(hover * 3);
		band(g, drop + 1, drop + 1, cw + 15 + drop, h + drop + 1, 0x000000, alpha * (0.22F + 0.1F * hover));
		band(g, drop - 1, drop, cw + 13 + drop, h + drop, 0x000000, alpha * (0.38F + 0.15F * hover));
		// the body: lit along its top edge, dark along its bottom one, like a thin slab
		band(g, 0, 0, cw + 14, h, mix(BODY, BODY_HOVER, hover), alpha * (0.84F + 0.1F * hover));
		band(g, 0, 0, cw + 14, 1, 0xFFE8E0, alpha * (0.13F + 0.15F * hover));
		band(g, 0, h - 1, cw + 14, h, 0x000000, alpha * 0.45F);
		// the red edge, wider and brighter when hovered, white-hot for a moment on a new message, glowing onto the body
		int edge = mix(mix(RED, BRIGHT, Math.max(hover, fresh)), WHITE_HOT, fresh * 0.7F);
		int ew = 2 + Math.round(hover);
		g.fill(0, 0, ew, h, argb(alpha, edge));
		for (int k = 0; k < 4; k++) {
			g.fill(ew + k, 0, ew + k + 1, h, argb(alpha * (0.22F + 0.2F * Math.max(hover, fresh)) * (1 - k / 4.0F), edge));
		}

		ActiveTextCollector.Parameters params = text.defaultParameters().withPose(new Matrix3x2f(pose)).withOpacity(Math.clamp(alpha, 0, 1));
		List<FormattedCharSequence> lines = c.lines;
		for (int l = 0; l < lines.size(); l++) {
			text.accept(TextAlignment.LEFT, PAD_L, 3 + l * LINE, params, lines.get(l));
			if (clickable) {
				DRAWN.add(new Drawn(new Matrix3x2f(pose), PAD_L, 3 + l * LINE, lines.get(l)));
			}
		}
		pose.popMatrix();
	}

	/** A band from x0 to x1, solid for most of the way and fading out at the right end. */
	private static void band(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int rgb, float alpha) {
		int solid = x0 + (x1 - x0) * 6 / 10;
		g.fill(x0, y0, solid, y1, argb(alpha, rgb));
		int steps = 10;
		for (int i = 0; i < steps; i++) {
			int a = solid + (x1 - solid) * i / steps, b = solid + (x1 - solid) * (i + 1) / steps;
			float k = 1 - (i + 0.5F) / steps;
			g.fill(a, y0, b, y1, argb(alpha * k * k, rgb));
		}
	}

	private static float since(long at, long now) {
		return at == 0 ? 99 : (now - at) / 1.0E9F;
	}

	private static float ease(float t) {
		t = Math.clamp(t, 0, 1);
		return t * t * (3 - 2 * t);
	}

	/** Eases out past 1 and back: the swing-in. */
	private static float backOut(float t) {
		float c1 = 1.70158F, c3 = c1 + 1, u = t - 1;
		return 1 + c3 * u * u * u + c1 * u * u;
	}

	private static int argb(float alpha, int rgb) {
		return (Math.round(255 * Math.clamp(alpha, 0, 1)) << 24) | (rgb & 0xFFFFFF);
	}

	private static int mix(int a, int b, float t) {
		t = Math.clamp(t, 0, 1);
		int r = Math.round(Mth.lerp(t, (a >> 16) & 0xFF, (b >> 16) & 0xFF));
		int gr = Math.round(Mth.lerp(t, (a >> 8) & 0xFF, (b >> 8) & 0xFF));
		int bl = Math.round(Mth.lerp(t, a & 0xFF, b & 0xFF));
		return (r << 16) | (gr << 8) | bl;
	}
}
