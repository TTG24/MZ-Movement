package com.mzcod.tacticalmovement.client.cosmetics;

import com.mzcod.tacticalmovement.client.cutscene.body.PlayerRig;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.Equippable;

/**
 * The server's cosmetic clothing (the Cosmetics plugin: worn items whose equipment asset is in its own namespace). The
 * game draws such a layer as armour on straight arms and legs; with this mod's bending limbs it is drawn on them instead
 * ({@link ClothingLayer}), closer to the body, and the cloak follows the torso. Real armour is left as the game draws it.
 */
public final class Clothing {
	public static final String NAMESPACE = "mzcos";

	private Clothing() {
	}

	/** The equipment asset of a worn cosmetic that this mod draws, or null (empty, real armour, or the bending body off). */
	public static ResourceKey<EquipmentAsset> asset(ItemStack stack) {
		if (!PlayerRig.enabled || stack == null || stack.isEmpty()) {
			return null;
		}
		Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
		if (equippable == null || equippable.assetId().isEmpty()) {
			return null;
		}
		ResourceKey<EquipmentAsset> asset = equippable.assetId().get();
		return asset.identifier().getNamespace().equals(NAMESPACE) ? asset : null;
	}
}
