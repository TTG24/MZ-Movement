package com.mzcod.tacticalmovement.client.cosmetics.physics;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * The player's own figure option: /mzfigure others on|off (whether other players are drawn with their female figure; off =
 * everyone else gets the normal body), /mzfigure alone prints it. Kept across restarts in
 * config/mz-movement-figure.properties, so a player who turned it off does not have to again.
 */
public final class FigureOptions {
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("mz-movement-figure.properties");
	private static final String OTHERS = "showOthers";

	private FigureOptions() {
	}

	/** Loads the saved option and registers /mzfigure (client init). */
	public static void register() {
		load();
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(ClientCommands.literal("mzfigure")
			.executes(FigureOptions::status)
			.then(ClientCommands.literal("others")
				.executes(FigureOptions::status)
				.then(ClientCommands.literal("on").executes(ctx -> setOthers(ctx, true)))
				.then(ClientCommands.literal("off").executes(ctx -> setOthers(ctx, false))))));
	}

	private static int setOthers(com.mojang.brigadier.context.CommandContext<FabricClientCommandSource> ctx, boolean on) {
		FigureSizes.setShowOthers(on);
		GarmentPhysics.clear();
		save();
		return status(ctx);
	}

	private static int status(com.mojang.brigadier.context.CommandContext<FabricClientCommandSource> ctx) {
		ctx.getSource().sendFeedback(Component.literal("[mzfigure] figures on other players: " + (FigureSizes.showOthers() ? "on" : "off")
			+ " (/mzfigure others on|off; your own figure is unaffected)"));
		return 1;
	}

	private static void load() {
		if (!Files.isRegularFile(FILE)) {
			return;
		}
		Properties p = new Properties();
		try (Reader r = Files.newBufferedReader(FILE)) {
			p.load(r);
			FigureSizes.setShowOthers(!"false".equalsIgnoreCase(p.getProperty(OTHERS, "true").trim()));
		} catch (IOException | IllegalArgumentException e) {
			// a broken file: keep the default (figures shown)
		}
	}

	private static void save() {
		Properties p = new Properties();
		p.setProperty(OTHERS, Boolean.toString(FigureSizes.showOthers()));
		try {
			Files.createDirectories(FILE.getParent());
			try (Writer w = Files.newBufferedWriter(FILE)) {
				p.store(w, "MZ-Movement female figure options (/mzfigure)");
			}
		} catch (IOException e) {
			// not saved: it still holds for this session
		}
	}
}
