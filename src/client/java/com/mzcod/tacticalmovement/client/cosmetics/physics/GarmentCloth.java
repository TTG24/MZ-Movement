package com.mzcod.tacticalmovement.client.cosmetics.physics;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mzcod.tacticalmovement.TacticalMovement;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.reloader.SimpleReloadListener;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.item.equipment.EquipmentAsset;

import java.io.Reader;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Which loose cloth parts a worn cosmetic has (a shirt's hem, a pair of pants' cuffs). The Cosmetics plugin writes them
 * into the server's resource pack as assets/&lt;namespace&gt;/cloth/&lt;equipment asset&gt;.json, from each item's cloth
 * section, so a part is changed in the item's folder on the server and never in the mod.
 */
public final class GarmentCloth {
	public enum Type { HEM, CUFFS }

	/** The same four sides, in the same order, as {@link GarmentLayout.Side}. */
	public enum Side { FRONT, BACK, LEFT, RIGHT }

	/** One part; sides is never changed after loading (callers must not change it either). */
	public record Part(Type type, int length, EnumSet<Side> sides, float stiffness) {
	}

	private static volatile Map<Identifier, List<Part>> parts = Map.of();

	private GarmentCloth() {
	}

	/** The parts of a worn equipment asset, or an empty list. */
	public static List<Part> parts(ResourceKey<EquipmentAsset> asset) {
		if (asset == null) {
			return List.of();
		}
		return parts.getOrDefault(asset.identifier(), List.of());
	}

	/** Reads the parts again on every resource reload (joining a server with its pack, F3+T). */
	public static void register() {
		ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(TacticalMovement.id("garment_cloth"),
			new SimpleReloadListener<Map<Identifier, List<Part>>>() {
				@Override
				protected Map<Identifier, List<Part>> prepare(PreparableReloadListener.SharedState state) {
					return load(state.resourceManager().listResources("cloth", id -> id.getPath().endsWith(".json")));
				}

				@Override
				protected void apply(Map<Identifier, List<Part>> prepared, PreparableReloadListener.SharedState state) {
					parts = prepared;
					// new textures may differ in size, and the parts may have changed
					ClothGarments.clear();
				}
			});
	}

	private static Map<Identifier, List<Part>> load(Map<Identifier, Resource> files) {
		Map<Identifier, List<Part>> out = new HashMap<>();
		for (Map.Entry<Identifier, Resource> e : files.entrySet()) {
			Identifier file = e.getKey();
			// cloth/chest_field_jacket__none.json -> the equipment asset <namespace>:chest_field_jacket__none
			String path = file.getPath();
			String name = path.substring("cloth/".length(), path.length() - ".json".length());
			try (Reader reader = e.getValue().openAsReader()) {
				JsonElement root = JsonParser.parseReader(reader);
				JsonArray list = root.isJsonObject() && root.getAsJsonObject().has("parts") && root.getAsJsonObject().get("parts").isJsonArray()
					? root.getAsJsonObject().getAsJsonArray("parts") : null;
				if (list == null) {
					TacticalMovement.LOGGER.warn("Garment cloth {}: no \"parts\" list", file);
					continue;
				}
				java.util.ArrayList<Part> read = new java.util.ArrayList<>();
				for (JsonElement el : list) {
					Part part = part(file, el);
					if (part != null) {
						read.add(part);
					}
				}
				if (!read.isEmpty()) {
					out.put(Identifier.fromNamespaceAndPath(file.getNamespace(), name), Collections.unmodifiableList(read));
				}
			} catch (Exception ex) {
				TacticalMovement.LOGGER.warn("Garment cloth {} could not be read: {}", file, ex.toString());
			}
		}
		return Map.copyOf(out);
	}

	private static Part part(Identifier file, JsonElement el) {
		if (!el.isJsonObject()) {
			TacticalMovement.LOGGER.warn("Garment cloth {}: a part is not an object", file);
			return null;
		}
		JsonObject o = el.getAsJsonObject();
		Type type;
		try {
			type = Type.valueOf(o.get("type").getAsString().trim().toUpperCase(Locale.ROOT));
		} catch (RuntimeException ex) {
			TacticalMovement.LOGGER.warn("Garment cloth {}: unknown part type {}", file, o.get("type"));
			return null;
		}
		int length = o.has("length") ? Math.max(1, Math.min(8, o.get("length").getAsInt())) : 3;
		float stiffness = o.has("stiffness") ? Math.max(0, Math.min(1, o.get("stiffness").getAsFloat())) : 0.5F;
		EnumSet<Side> sides = EnumSet.noneOf(Side.class);
		if (o.has("sides") && o.get("sides").isJsonArray()) {
			for (JsonElement s : o.getAsJsonArray("sides")) {
				try {
					sides.add(Side.valueOf(s.getAsString().trim().toUpperCase(Locale.ROOT)));
				} catch (RuntimeException ex) {
					TacticalMovement.LOGGER.warn("Garment cloth {}: unknown side {}", file, s);
				}
			}
		} else {
			sides = EnumSet.allOf(Side.class);
		}
		return sides.isEmpty() ? null : new Part(type, length, sides, stiffness);
	}
}
