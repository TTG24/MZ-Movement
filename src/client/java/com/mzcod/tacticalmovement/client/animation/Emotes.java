package com.mzcod.tacticalmovement.client.animation;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.ChatFormatting;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

/**
 * /e: every pose and animation of the local player under one command.
 *  * /e lists them (click one to fill it in)
 *  * /e &lt;pose&gt; [left|right] holds a pose on the ground (FigurePoses: sit, kneel, lounge, ...)
 *  * /e shake plays the shake (ShakeAnim; the camera goes to third person so it can be watched)
 *  * the same emote again, /e off, moving or jumping ends it
 * Local for now: other players see nothing.
 */
public final class Emotes {
	/** Animations (more than a held pose); everything else in FigurePoses.POSES is a plain pose. */
	private static final java.util.List<String> ANIMATIONS = java.util.List.of(ShakeAnim.POSE);

	private Emotes() {
	}

	public static LiteralArgumentBuilder<FabricClientCommandSource> command() {
		var cmd = ClientCommands.literal("e")
			.requires(source -> source.getPlayer() != null)
			.executes(ctx -> list(ctx.getSource()))
			.then(ClientCommands.literal("off").executes(ctx -> off(ctx.getSource())))
			.then(ClientCommands.literal("stop").executes(ctx -> off(ctx.getSource())));
		for (String name : FigurePoses.POSES.keySet()) {
			if (ANIMATIONS.contains(name)) {
				continue;
			}
			var lit = ClientCommands.literal(name).executes(ctx -> pose(ctx.getSource(), name, false));
			if (FigurePoses.isSided(name)) {
				lit.then(ClientCommands.literal("right").executes(ctx -> pose(ctx.getSource(), name, false)));
				lit.then(ClientCommands.literal("left").executes(ctx -> pose(ctx.getSource(), name, true)));
			}
			cmd.then(lit);
		}
		cmd.then(ClientCommands.literal(ShakeAnim.POSE).executes(ctx -> shake(ctx.getSource())));
		return cmd;
	}

	private static int pose(FabricClientCommandSource src, String name, boolean mirror) {
		int id = src.getPlayer().getId();
		if (FigurePoses.isPosed(id, name) && FigurePoses.isMirrored(id) == mirror) {
			return off(src);
		}
		FigurePoses.start(id, name, mirror);
		src.sendFeedback(Component.literal(name + (mirror ? " (left)" : "") + ": move, jump or /e off to stop")
			.withStyle(ChatFormatting.GRAY));
		return 1;
	}

	private static int shake(FabricClientCommandSource src) {
		int id = src.getPlayer().getId();
		if (ShakeAnim.isActive(id)) {
			return off(src);
		}
		ShakeAnim.start(id);
		// third person back, so the beat can actually be watched
		Minecraft.getInstance().options.setCameraType(CameraType.THIRD_PERSON_BACK);
		src.sendFeedback(Component.literal("shake: move, jump or /e off to stop").withStyle(ChatFormatting.GRAY));
		return 1;
	}

	private static int off(FabricClientCommandSource src) {
		boolean was = FigurePoses.stop(src.getPlayer().getId());
		src.sendFeedback(Component.literal(was ? "Back to normal." : "No emote is on.").withStyle(ChatFormatting.GRAY));
		return 1;
	}

	private static int list(FabricClientCommandSource src) {
		MutableComponent poses = Component.literal("Poses:").withStyle(ChatFormatting.GOLD);
		for (String name : FigurePoses.POSES.keySet()) {
			if (!ANIMATIONS.contains(name)) {
				poses.append(Component.literal(" ")).append(entry(name, FigurePoses.isSided(name)));
			}
		}
		MutableComponent anims = Component.literal("Animations:").withStyle(ChatFormatting.GOLD);
		for (String name : ANIMATIONS) {
			anims.append(Component.literal(" ")).append(entry(name, false));
		}
		src.sendFeedback(poses);
		src.sendFeedback(anims);
		src.sendFeedback(Component.literal("Click one or type /e <name> (* = add left or right); /e off, moving or jumping stops it")
			.withStyle(ChatFormatting.GRAY));
		return 1;
	}

	private static Component entry(String name, boolean sided) {
		return Component.literal(name + (sided ? "*" : "")).withStyle(s -> s.withColor(ChatFormatting.YELLOW)
			.withClickEvent(new ClickEvent.SuggestCommand("/e " + name))
			.withHoverEvent(new HoverEvent.ShowText(Component.literal("/e " + name + (sided ? " [left|right]" : "")))));
	}
}
