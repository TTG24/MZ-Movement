package com.mzcod.tacticalmovement.client.cosmetics;

import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.item.equipment.Equippable;

import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * The four worn items for a choice of cosmetics, made as the Cosmetics plugin makes them (its Dresser), so the dressing
 * room can show a choice before the server wears it. Keys of {@code chosen}: hat, face, shirt, pants, shoes, cloak.
 * Moving clothes show the frame of the given time (in ticks), as the plugin shows them on a player; hats and face items
 * are moved by the game itself. {@code items}: what is known about a cosmetic by its id, or null.
 */
final class Outfit {
	private Outfit() {
	}

	static ItemStack head(Map<String, String> chosen) {
		String hat = chosen.get("hat"), face = chosen.get("face");
		if (hat == null && face == null) {
			return ItemStack.EMPTY;
		}
		ItemStack stack = stack(EquipmentSlot.HEAD, id("worn_head"), null);
		stack.set(DataComponents.CUSTOM_MODEL_DATA,
			new CustomModelData(List.of(), List.of(), List.of(hat == null ? "" : hat, face == null ? "" : face), List.of()));
		return stack;
	}

	static ItemStack chest(Map<String, String> chosen, Function<String, RoomData.Entry> items, long time) {
		String shirt = chosen.get("shirt"), cloak = chosen.get("cloak");
		if (shirt == null && cloak == null) {
			return ItemStack.EMPTY;
		}
		return stack(EquipmentSlot.CHEST, id("icon/" + (shirt != null ? shirt : cloak)),
			id("chest_" + (shirt == null ? "none" : shirt) + "__" + (cloak == null ? "none" : cloak)
				+ frame(entry(items, shirt), entry(items, cloak), time)));
	}

	static ItemStack legs(Map<String, String> chosen, Function<String, RoomData.Entry> items, long time) {
		String pants = chosen.get("pants");
		return pants == null ? ItemStack.EMPTY
			: stack(EquipmentSlot.LEGS, id("icon/" + pants), id("legs_" + pants + frame(entry(items, pants), null, time)));
	}

	static ItemStack feet(Map<String, String> chosen, Function<String, RoomData.Entry> items, long time) {
		String shoes = chosen.get("shoes");
		return shoes == null ? ItemStack.EMPTY
			: stack(EquipmentSlot.FEET, id("icon/" + shoes), id("feet_" + shoes + frame(entry(items, shoes), null, time)));
	}

	private static RoomData.Entry entry(Function<String, RoomData.Entry> items, String id) {
		return id == null ? null : items.apply(id);
	}

	/**
	 * What follows the name of the asset showing now: nothing for the first frame (or a still one), else ".1", ".2"... Two
	 * things on one item (a shirt and a cloak) move together at the speed of the first that moves, as the plugin does it.
	 */
	private static String frame(RoomData.Entry first, RoomData.Entry second, long time) {
		int a = first == null ? 1 : first.frames(), b = second == null ? 1 : second.frames();
		int x = a, y = b;
		while (y != 0) {
			int rest = x % y;
			x = y;
			y = rest;
		}
		int both = a / x * b;
		int frames = both <= RoomData.MOST_FRAMES ? both : Math.max(a, b);
		if (frames <= 1) {
			return "";
		}
		int ticks = a > 1 ? first.frameTicks() : second.frameTicks();
		int k = (int) (time / ticks % frames);
		return k == 0 ? "" : "." + k;
	}

	/** An item showing this item model, for the list. */
	static ItemStack icon(Identifier model) {
		ItemStack stack = new ItemStack(Items.PAPER);
		stack.set(DataComponents.ITEM_MODEL, model);
		return stack;
	}

	static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(Clothing.NAMESPACE, path);
	}

	private static ItemStack stack(EquipmentSlot slot, Identifier model, Identifier asset) {
		ItemStack stack = icon(model);
		Equippable.Builder equippable = Equippable.builder(slot);
		if (asset != null) {
			equippable.setAsset(ResourceKey.create(EquipmentAssets.ROOT_ID, asset));
		}
		stack.set(DataComponents.EQUIPPABLE, equippable.build());
		return stack;
	}
}
