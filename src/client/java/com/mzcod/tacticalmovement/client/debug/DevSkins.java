package com.mzcod.tacticalmovement.client.debug;

import com.mzcod.tacticalmovement.TacticalMovement;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

/**
 * Dev-only skin override for the local player ("#skin &lt;name&gt;" in devcmds.txt): the mod's own
 * textures/entity/&lt;name&gt;.png (e.g. ref, a reference skin with every outer layer) drawn as a slim skin,
 * so the female figure and every pose / animation can be checked on a known skin. "#skin off" goes back to the real skin.
 */
public final class DevSkins {
	/** The override, or null for the player's own skin. */
	public static PlayerSkin override;

	private DevSkins() {
	}

	public static void set(String name) {
		if (name.equalsIgnoreCase("off")) {
			override = null;
			return;
		}
		Identifier id = TacticalMovement.id("entity/" + name);
		override = new PlayerSkin(new ClientAsset.ResourceTexture(id,
			TacticalMovement.id("textures/entity/" + name + ".png")), null, null, PlayerModelType.SLIM, true);
	}
}