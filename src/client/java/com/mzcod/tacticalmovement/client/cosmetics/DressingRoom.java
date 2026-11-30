package com.mzcod.tacticalmovement.client.cosmetics;

import com.mzcod.tacticalmovement.TacticalMovement;
import com.mzcod.tacticalmovement.network.CosmeticRoomPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import java.io.IOException;

/** Opens and refreshes the dressing room as the Cosmetics plugin says. */
public final class DressingRoom {
	private DressingRoom() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(CosmeticRoomPayload.TYPE, (payload, context) -> {
			RoomData data;
			try {
				data = RoomData.read(payload.data());
			} catch (IOException e) {
				TacticalMovement.LOGGER.warn("Could not read the dressing room", e);
				return;
			}
			if (context.client().gui.screen() instanceof DressingRoomScreen screen) {
				screen.update(data);
			} else if (data.open() && context.client().player != null) {
				context.client().gui.setScreen(new DressingRoomScreen(data));
			}
		});
	}
}
