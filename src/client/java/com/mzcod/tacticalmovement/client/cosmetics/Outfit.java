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

/**
 * The four worn items for a choice of cosmetics, made as the Cosmetics plugin makes them (its Dresser), so the dressing
 * room can show a choice before the server wears it. Keys of {@code chosen}: hat, face, shirt, pants, shoes, cloak.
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

	static ItemStack chest(Map<String, String> chosen) {
		String shirt = chosen.get("shirt"), cloak = chosen.get("cloak");
		if (shirt == null && cloak == null) {
			return ItemStack.EMPTY;
		}
		return stack(EquipmentSlot.CHEST, id("icon/" + (shirt != null ? shirt : cloak)),
			id("chest_" + (shirt == null ? "none" : shirt) + "__" + (cloak == null ? "none" : cloak)));
	}

	static ItemStack legs(Map<String, String> chosen) {
		String pants = chosen.get("pants");
		return pants == null ? ItemStack.EMPTY : stack(EquipmentSlot.LEGS, id("icon/" + pants), id("legs_" + pants));
	}

	static ItemStack feet(Map<String, String> chosen) {
		String shoes = chosen.get("shoes");
		return shoes == null ? ItemStack.EMPTY : stack(EquipmentSlot.FEET, id("icon/" + shoes), id("feet_" + shoes));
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
