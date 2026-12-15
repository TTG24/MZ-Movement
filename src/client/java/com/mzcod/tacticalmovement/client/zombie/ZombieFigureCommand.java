package com.mzcod.tacticalmovement.client.zombie;

import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.network.chat.Component;

/**
 * /tacticaledbg zombiefig ...: the mesh zombie body's debug switches.
 * <pre>
 *   zombiefig                  what is on, and the last second's cost (same as stats)
 *   zombiefig on|off           the mesh body, or the Blockbench boxes (live)
 *   zombiefig bones on|off     each bone's axes at its pivot (x red, y green, z blue)
 *   zombiefig wire on|off      the mesh's quads as lines (skin yellow, mouth red)
 *   zombiefig mouth 0..1|auto  every jaw held that far open (of its 34 degrees), or as it comes
 *   zombiefig kind screamer|giant|soldier|denizen|none|auto   every zombie drawn as that kind
 *   zombiefig look 1..16|auto  every ordinary zombie in that look
 *   zombiefig female 0..1|auto every zombie's female figure weight (auto: by its look, ZombieLooks)
 *   zombiefig detail 0|1|2|auto  mesh detail (high, medium, low) for every zombie, or by distance
 *   zombiefig shade on|off     the creases and cold shadows (off: plain)
 *   zombiefig stats            zombies a frame, build and draw ms a frame, vertices a zombie
 * </pre>
 */
public final class ZombieFigureCommand {
	private ZombieFigureCommand() {
	}

	public static LiteralArgumentBuilder<FabricClientCommandSource> build() {
		return ClientCommands.literal("zombiefig")
			.executes(ctx -> say(ctx, ZombieFigure.stats()))
			.then(ClientCommands.literal("stats").executes(ctx -> say(ctx, ZombieFigure.stats())))
			.then(ClientCommands.literal("on").executes(ctx -> {
				ZombieFigure.enabled = true;
				ZombieFigure.reset();
				return say(ctx, "mesh zombie body ON");
			}))
			.then(ClientCommands.literal("off").executes(ctx -> {
				ZombieFigure.enabled = false;
				return say(ctx, "mesh zombie body OFF (Blockbench boxes)");
			}))
			.then(toggle("bones", v -> ZombieFigure.showBones = v))
			.then(toggle("wire", v -> ZombieFigure.showWire = v))
			.then(toggle("shade", v -> ZombieShading.enabled = v))
			.then(ClientCommands.literal("mouth")
				.then(ClientCommands.literal("auto").executes(ctx -> {
					ZombieMouth.force = Float.NaN;
					return say(ctx, "mouths: as they come");
				}))
				.then(ClientCommands.argument("open", FloatArgumentType.floatArg(0, 1)).executes(ctx -> {
					ZombieMouth.force = FloatArgumentType.getFloat(ctx, "open");
					return say(ctx, "every jaw held " + ZombieMouth.force + " open");
				})))
			.then(ClientCommands.literal("kind")
				.then(ClientCommands.argument("kind", StringArgumentType.word()).executes(ctx -> {
					String k = StringArgumentType.getString(ctx, "kind");
					if (k.equals("auto")) {
						ZombieKinds.debugKind = null;
						return say(ctx, "zombie kinds: as they are");
					}
					if (!k.equals("none") && !k.equals(ZombieKinds.SCREAMER) && !k.equals(ZombieKinds.GIANT) && !k.equals(ZombieKinds.SOLDIER)
						&& !k.equals(ZombieKinds.DENIZEN)) {
						return say(ctx, "kind must be screamer, giant, soldier, denizen, none or auto");
					}
					ZombieKinds.debugKind = k;
					return say(ctx, "every zombie drawn as: " + k);
				})))
			.then(ClientCommands.literal("look")
				.then(ClientCommands.literal("auto").executes(ctx -> {
					ZombieModel.debugLook = 0;
					return say(ctx, "zombie looks: their own");
				}))
				.then(ClientCommands.argument("look", IntegerArgumentType.integer(1, 64)).executes(ctx -> {
					ZombieModel.debugLook = IntegerArgumentType.getInteger(ctx, "look");
					return say(ctx, "every ordinary zombie in look " + ZombieModel.debugLook);
				})))
			.then(ClientCommands.literal("female")
				.then(ClientCommands.literal("auto").executes(ctx -> {
					ZombieFigure.forceFemale = Float.NaN;
					return say(ctx, "female figure: by look (" + ZombieLooks.FEMALE_LOOKS + " at " + ZombieLooks.FEMALE_WEIGHT + ")");
				}))
				.then(ClientCommands.argument("weight", FloatArgumentType.floatArg(0, 1)).executes(ctx -> {
					ZombieFigure.forceFemale = FloatArgumentType.getFloat(ctx, "weight");
					return say(ctx, "every zombie's female figure weight: " + ZombieFigure.forceFemale);
				})))
			.then(ClientCommands.literal("detail")
				.then(ClientCommands.literal("auto").executes(ctx -> {
					ZombieFigure.forceDetail = -1;
					return say(ctx, "mesh detail by distance");
				}))
				.then(ClientCommands.argument("level", IntegerArgumentType.integer(0, 2)).executes(ctx -> {
					ZombieFigure.forceDetail = IntegerArgumentType.getInteger(ctx, "level");
					return say(ctx, "mesh detail " + ZombieFigure.forceDetail + " for every zombie");
				})));
	}

	private static LiteralArgumentBuilder<FabricClientCommandSource> toggle(String name, java.util.function.Consumer<Boolean> set) {
		return ClientCommands.literal(name)
			.then(ClientCommands.literal("on").executes(ctx -> {
				set.accept(true);
				return say(ctx, name + " on");
			}))
			.then(ClientCommands.literal("off").executes(ctx -> {
				set.accept(false);
				return say(ctx, name + " off");
			}));
	}

	private static int say(CommandContext<FabricClientCommandSource> ctx, String message) {
		ctx.getSource().sendFeedback(Component.literal("[zombiefig] " + message));
		return 1;
	}
}
