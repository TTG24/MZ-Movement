package com.mzcod.tacticalmovement.client.cosmetics.physics;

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

	/** The four sides a part may hang on. */
	public enum Side { FRONT, BACK, LEFT, RIGHT }

	/** One part; sides is never changed after loading (callers must not change it either). */
	public record Part(Type type, int length, EnumSet<Side> sides, float stiffness) {
	}

	/** A garment's settings: how loosely it moves (fit) and its loose parts. */
	public record Garment(GarmentFit.Fit fit, List<Part> parts) {
	}

	/** A shirt or pants with no file moves too, with a regular fit and no extra loose parts. */
	public static final Garment REGULAR = new Garment(GarmentFit.Fit.REGULAR, List.of());

	private static volatile Map<Identifier, Garment> garments = Map.of();

	private GarmentCloth() {
	}

	/** The parts of a worn equipment asset, or an empty list. */
	public static List<Part> parts(ResourceKey<EquipmentAsset> asset) {
		return garment(asset).parts();
	}

	/** The settings of a worn equipment asset (regular fit, no parts, when it has none). */
	public static Garment garment(ResourceKey<EquipmentAsset> asset) {
		if (asset == null) {
			return REGULAR;
		}
		return garments.getOrDefault(asset.identifier(), REGULAR);
	}

	/** Reads the parts again on every resource reload (joining a server with its pack, F3+T). */
	public static void register() {
		ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(TacticalMovement.id("garment_cloth"),
			new SimpleReloadListener<Map<Identifier, Garment>>() {
				@Override
				protected Map<Identifier, Garment> prepare(PreparableReloadListener.SharedState state) {
					return load(state.resourceManager().listResources("cloth", id -> id.getPath().endsWith(".json")));
				}

				@Override
				protected void apply(Map<Identifier, Garment> prepared, PreparableReloadListener.SharedState state) {
					garments = prepared;
					// new textures may differ in size, and the parts may have changed
					GarmentPhysics.clear();
				}
			});
	}

	private static Map<Identifier, Garment> load(Map<Identifier, Resource> files) {
		Map<Identifier, Garment> out = new HashMap<>();
		for (Map.Entry<Identifier, Resource> e : files.entrySet()) {
			Identifier file = e.getKey();
			// cloth/chest_field_jacket__none.json -> the equipment asset <namespace>:chest_field_jacket__none
			String path = file.getPath();
			String name = path.substring("cloth/".length(), path.length() - ".json".length());
			try (Reader reader = e.getValue().openAsReader()) {
				JsonElement root = JsonParser.parseReader(reader);
				if (!root.isJsonObject()) {
					TacticalMovement.LOGGER.warn("Garment cloth {}: not a JSON object", file);
					continue;
				}
				JsonObject o = root.getAsJsonObject();
				GarmentFit.Fit fit = o.has("fit") ? GarmentFit.fit(o.get("fit").getAsString()) : GarmentFit.Fit.REGULAR;
				java.util.ArrayList<Part> read = new java.util.ArrayList<>();
				if (o.has("parts") && o.get("parts").isJsonArray()) {
					for (JsonElement el : o.getAsJsonArray("parts")) {
						Part part = part(file, el);
						if (part != null) {
							read.add(part);
						}
					}
				}
				out.put(Identifier.fromNamespaceAndPath(file.getNamespace(), name), new Garment(fit, Collections.unmodifiableList(read)));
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
