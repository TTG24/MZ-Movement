package com.mzcod.tacticalmovement.client.cosmetics;

import com.mzcod.tacticalmovement.TacticalMovement;
import com.mzcod.tacticalmovement.network.CosmeticRoomPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import java.io.IOException;

/** Opens and refreshes the dressing room as the Cosmetics plugin says. */
public final class DressingRoom {
	private DressingRoom() {
	}

	/** Dev client only: the room was opened by /devdressingroom (no server plugin), so the body pick shows to be tried. */
	static boolean testRoom;

	public static void register() {
		FigureSync.register();
		if (net.fabricmc.loader.api.FabricLoader.getInstance().isDevelopmentEnvironment()) {
			// (development client only: opens an empty dressing room without the Cosmetics plugin, to look at the screen)
			net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
				dispatcher.register(net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal("devdressingroom")
					.executes(ctx -> testOpen(null))
					// as if the server had sent this body pick (as the Body buttons do)
					.then(net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal("male").executes(ctx -> testOpen(false))
						.then(net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument("muscle", com.mojang.brigadier.arguments.FloatArgumentType.floatArg(0, 1))
							.executes(ctx -> testOpen(false, 0, 0, com.mojang.brigadier.arguments.FloatArgumentType.getFloat(ctx, "muscle")))))
					.then(net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal("female").executes(ctx -> testOpen(true))
						.then(net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument("bust", com.mojang.brigadier.arguments.FloatArgumentType.floatArg(0, 1))
							.then(net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument("hips", com.mojang.brigadier.arguments.FloatArgumentType.floatArg(0, 1))
								.executes(ctx -> testOpen(true, com.mojang.brigadier.arguments.FloatArgumentType.getFloat(ctx, "bust"),
									com.mojang.brigadier.arguments.FloatArgumentType.getFloat(ctx, "hips"), -1)))))));
		}
		ClientPlayNetworking.registerGlobalReceiver(CosmeticRoomPayload.TYPE, (payload, context) -> {
			RoomData data;
			try {
				data = RoomData.read(payload.data());
			} catch (IOException e) {
				TacticalMovement.LOGGER.warn("Could not read the dressing room", e);
				return;
			}
			testRoom = false;
			if (context.client().gui.screen() instanceof DressingRoomScreen screen) {
				screen.update(data);
			} else if (data.open() && context.client().player != null) {
				context.client().gui.setScreen(new DressingRoomScreen(data));
			}
		});
	}

	private static int testOpen(Boolean female) {
		float size = com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSizes.DEFAULT_SIZE;
		return testOpen(female, size, size, -1);
	}

	/** muscle: the Male Muscles slider to start at, or below 0 to keep the player's. */
	private static int testOpen(Boolean female, float bust, float hips, float muscle) {
		net.minecraft.client.Minecraft client = net.minecraft.client.Minecraft.getInstance();
		// (after the chat screen has closed)
		client.execute(() -> {
			if (female != null && client.player != null) {
				com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSizes.setChosen(client.player.getUUID(), female ? bust : 0, female ? hips : 0);
			}
			if (muscle >= 0 && client.player != null) {
				com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSizes.setMuscle(client.player.getUUID(), muscle);
			}
			testRoom = true;
			client.gui.setScreen(new DressingRoomScreen(new RoomData(true, null, "", true, java.util.List.of(), java.util.Map.of())));
		});
		return 1;
	}
}
