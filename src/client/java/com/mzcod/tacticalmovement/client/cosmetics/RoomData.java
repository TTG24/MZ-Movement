package com.mzcod.tacticalmovement.client.cosmetics;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * What the Cosmetics plugin says the dressing room holds.
 *
 * @param open    show the screen (otherwise only refresh it if it is up)
 * @param money   the player's money as text, or null with no money plugin
 * @param message what happened to the last action ("" for nothing), and whether it worked
 */
record RoomData(boolean open, String money, String message, boolean worked, List<Entry> items, Map<String, String> worn) {
	/**
	 * @param price  as text, or null when it cannot be bought
	 * @param cost   the price as a number (sent back when buying, so a changed price is noticed), -1 when not for sale
	 * @param unlock the feat that gives it, or null; {@code have} of {@code need} done (-1: unknown)
	 * @param icon   a game item to show instead of the cosmetic's own picture, or null
	 * @param frames the frames its pictures move through (1: still), each shown for {@code frameTicks} ticks
	 */
	record Entry(String id, String name, String slot, String price, int cost, boolean owned, boolean affordable, String unlock,
		long have, int need, String icon, int frames, int frameTicks) {
	}

	/** The most frames a moving cosmetic has. */
	static final int MOST_FRAMES = 64;

	/** More than this much unpacked is not a dressing room. */
	private static final int MOST = 4 * 1024 * 1024;

	static RoomData read(byte[] gzipped) throws IOException {
		byte[] json;
		try (var in = new GZIPInputStream(new ByteArrayInputStream(gzipped))) {
			json = in.readNBytes(MOST + 1);
		}
		if (json.length > MOST) {
			throw new IOException("the message is too big");
		}
		try (Reader reader = new InputStreamReader(new ByteArrayInputStream(json), StandardCharsets.UTF_8)) {
			JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
			List<Entry> items = new ArrayList<>();
			for (JsonElement e : root.getAsJsonArray("items")) {
				JsonObject o = e.getAsJsonObject();
				items.add(new Entry(o.get("id").getAsString(), o.get("name").getAsString(), o.get("slot").getAsString(), text(o, "priceText"),
					o.has("price") ? o.get("price").getAsInt() : -1, o.get("owned").getAsBoolean(), o.get("affordable").getAsBoolean(),
					text(o, "unlock"), o.has("have") ? o.get("have").getAsLong() : -1, o.has("need") ? o.get("need").getAsInt() : 0,
					text(o, "icon"), number(o, "frames", 1, MOST_FRAMES), number(o, "frameTicks", 3, 100)));
			}
			Map<String, String> worn = new HashMap<>();
			for (var e : root.getAsJsonObject("worn").entrySet()) {
				worn.put(e.getKey(), e.getValue().getAsString());
			}
			return new RoomData(root.get("open").getAsBoolean(), text(root, "money"), root.get("message").getAsString(),
				root.get("ok").getAsBoolean(), List.copyOf(items), Map.copyOf(worn));
		} catch (RuntimeException e) {
			throw new IOException("not a dressing room message: " + e.getMessage(), e);
		}
	}

	/** A whole number from 1 to {@code most}; {@code otherwise} when the message has none. */
	private static int number(JsonObject o, String key, int otherwise, int most) {
		JsonElement e = o.get(key);
		return e == null || e.isJsonNull() ? otherwise : Math.max(1, Math.min(most, e.getAsInt()));
	}

	private static String text(JsonObject o, String key) {
		JsonElement e = o.get(key);
		return e == null || e.isJsonNull() ? null : e.getAsString();
	}
}
