package com.mzcod.tacticalmovement.client.cosmetics;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mzcod.tacticalmovement.TacticalMovement;
import com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSizes;
import com.mzcod.tacticalmovement.network.FigureSizePayload;
import com.mzcod.tacticalmovement.network.FigureSizesPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import java.util.Locale;
import java.util.UUID;

/**
 * Players' figure sizes through the Cosmetics plugin: what the server says everyone chose goes into FigureSizes, and the
 * local player's choice from the dressing room goes to the server. Without the plugin nothing is sent or received, so
 * every figure keeps its default.
 */
public final class FigureSync {
	private FigureSync() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(FigureSizesPayload.TYPE, (payload, context) -> read(payload.json()));
		// a new server knows nothing of the last one's players
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> FigureSizes.clearAll());
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> FigureSizes.clearAll());
	}

	/** Whether the server takes figure sizes (the Cosmetics plugin with figure support is there). */
	public static boolean supported() {
		return ClientPlayNetworking.canSend(FigureSizePayload.TYPE);
	}

	/** Tells the server the local player's chosen body: the figure sizes (0 / 0: Male) and the male Muscles slider (sent
	 * with either pick, so switching back and forth keeps it). Does nothing when it would not understand. An older plugin
	 * ignores "muscle". */
	public static void send(float bust, float hips, float muscle) {
		if (!supported()) {
			return;
		}
		JsonObject o = new JsonObject();
		o.addProperty("bust", round(bust));
		o.addProperty("hips", round(hips));
		o.addProperty("muscle", round(muscle));
		ClientPlayNetworking.send(new FigureSizePayload(o.toString()));
	}

	/** Two decimals are all a slider can show; it keeps the message short. */
	private static float round(float v) {
		return Math.round(Math.max(0, Math.min(1, v)) * 100) / 100.0F;
	}

	private static void read(String json) {
		try {
			JsonObject root = JsonParser.parseString(json).getAsJsonObject();
			if (root.has("set")) {
				for (var e : root.getAsJsonObject("set").entrySet()) {
					UUID id = uuid(e.getKey());
					var pair = e.getValue().getAsJsonArray();
					if (id != null && pair.size() >= 2) {
						FigureSizes.setChosen(id, pair.get(0).getAsFloat(), pair.get(1).getAsFloat());
						// (an older plugin sends no muscle: the middle)
						FigureSizes.setMuscle(id, pair.size() >= 3 ? pair.get(2).getAsFloat() : FigureSizes.DEFAULT_SIZE);
					}
				}
			}
			if (root.has("clear")) {
				for (JsonElement e : root.getAsJsonArray("clear")) {
					FigureSizes.clearChosen(uuid(e.getAsString()));
				}
			}
		} catch (RuntimeException e) {
			TacticalMovement.LOGGER.warn("Could not read the figure sizes: {}", e.toString());
		}
	}

	private static UUID uuid(String text) {
		try {
			return UUID.fromString(text.toLowerCase(Locale.ROOT));
		} catch (IllegalArgumentException e) {
			return null;
		}
	}
}
