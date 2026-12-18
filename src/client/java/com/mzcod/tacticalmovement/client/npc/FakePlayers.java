package com.mzcod.tacticalmovement.client.npc;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * Server plugins' NPCs that look like players (FancyNpcs, Citizens, ...) are drawn the plain Minecraft way: the vanilla
 * player model with their skin and vanilla's animation, none of the mod's body, female or male figure, cloth, stances,
 * poses or gun and sword holds. Real players (you, everyone else), mirror images (mannequins: no players) and the mod's own
 * cutscene bodies keep all of it.
 *
 * The rule is FakePlayerRule; it is asked once per draw, when the render state is extracted (AvatarRenderStateMixin), and
 * the answer bounces on the state (NPC): every layer asks {@link #is(AvatarRenderState)}. Nothing is cached between frames, so
 * a player whose tab-list entry changes is drawn by the new answer at once.
 */
public final class FakePlayers {
	/** Set on every player's render state: whether it is a plugin's NPC. */
	public static final RenderStateDataKey<Boolean> NPC = RenderStateDataKey.create(() -> "tacticalmovement:plugin_npc");

	private FakePlayers() {
	}

	/** Whether this avatar is drawn as a plain Minecraft player (a plugin's NPC). */
	public static boolean is(AvatarRenderState state) {
		return state != null && Boolean.TRUE.equals(state.getData(NPC));
	}

	/** Whether this entity is a plugin's NPC (FakePlayerRule on what the client knows of it; a few map lookups). */
	public static boolean isNpc(Entity entity) {
		if (!(entity instanceof Player player)) {
			return false; // mannequins (mirror images of players) and every other entity
		}
		Minecraft mc = Minecraft.getInstance();
		ClientPacketListener connection = mc.getConnection();
		boolean exempt = connection == null || player instanceof LocalPlayer
			|| player instanceof com.mzcod.tacticalmovement.client.cutscene.CutsceneClone
			|| com.mzcod.tacticalmovement.client.cutscene.body.BodyRig.has(player.getId());
		PlayerInfo info = exempt ? null : connection.getPlayerInfo(player.getUUID());
		return FakePlayerRule.npc(exempt, info != null, info != null && connection.getListedOnlinePlayers().contains(info), player.getUUID());
	}

	// ---- /tacticaledbg npc ----

	/** The test NPCs spawned by /tacticaledbg npc spawn (client only). */
	private static final java.util.List<Integer> SPAWNED = new java.util.ArrayList<>();
	private static int nextId = -4_000_000;

	/**
	 * /tacticaledbg npc: every player in sight and what the rule says of them; npc test: the rule's cases; npc spawn: a
	 * client-only player wearing your skin, with no tab-list entry (as a plugin's NPC), in front of you; npc clear: away again.
	 */
	public static LiteralArgumentBuilder<FabricClientCommandSource> command() {
		return ClientCommands.literal("npc")
			.executes(FakePlayers::list)
			.then(ClientCommands.literal("test").executes(ctx -> {
				String fails = FakePlayerRule.check();
				return say(ctx, fails.isEmpty() ? "NPC rule: all cases pass" : fails.trim());
			}))
			.then(ClientCommands.literal("spawn").executes(FakePlayers::spawn))
			.then(ClientCommands.literal("clear").executes(ctx -> {
				Minecraft mc = Minecraft.getInstance();
				for (int id : SPAWNED) {
					if (mc.level != null) {
						mc.level.removeEntity(id, Entity.RemovalReason.DISCARDED);
					}
				}
				int n = SPAWNED.size();
				SPAWNED.clear();
				return say(ctx, n + " test NPC(s) removed");
			}));
	}

	private static int list(CommandContext<FabricClientCommandSource> ctx) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.getConnection() == null) {
			return 0;
		}
		int n = 0;
		for (Player p : mc.level.players()) {
			PlayerInfo info = mc.getConnection().getPlayerInfo(p.getUUID());
			String entry = info == null ? "no tab entry" : mc.getConnection().getListedOnlinePlayers().contains(info) ? "listed" : "unlisted";
			say(ctx, p.getGameProfile().name() + " #" + p.getId() + " (uuid v" + p.getUUID().version() + ", " + entry + "): "
				+ (isNpc(p) ? "NPC, drawn plain" : "player, the mod's body"));
			n++;
		}
		return say(ctx, n + " player(s)");
	}

	private static int spawn(CommandContext<FabricClientCommandSource> ctx) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null || mc.getConnection() == null) {
			return 0;
		}
		PlayerInfo skin = mc.getConnection().getPlayerInfo(mc.player.getUUID());
		TestNpc npc = new TestNpc(mc, skin);
		npc.setId(nextId--);
		Vec3 look = mc.player.getLookAngle();
		Vec3 flat = new Vec3(look.x, 0, look.z).normalize();
		Vec3 at = mc.player.position().add(flat.scale(3));
		float yaw = mc.player.getYRot() + 180.0F;
		npc.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		npc.setYHeadRot(yaw);
		npc.setYBodyRot(yaw);
		mc.level.addEntity(npc);
		SPAWNED.add(npc.getId());
		return say(ctx, "test NPC #" + npc.getId() + " in front of you (your skin, no tab entry): "
			+ (isNpc(npc) ? "NPC, drawn plain" : "player (the rule did not catch it!)"));
	}

	private static int say(CommandContext<FabricClientCommandSource> ctx, String message) {
		ctx.getSource().sendFeedback(Component.literal("[tacticaledbg] " + message));
		return 1;
	}

	/** A client-only player as an NPC plugin makes one: its own random UUID, no tab-list entry of its own, a borrowed skin. */
	private static final class TestNpc extends RemotePlayer {
		private final PlayerInfo skin;

		TestNpc(Minecraft mc, PlayerInfo skin) {
			super(mc.level, new GameProfile(UUID.randomUUID(), "TestNpc"));
			this.skin = skin;
			getEntityData().set(DATA_PLAYER_MODE_CUSTOMISATION, mc.player.getEntityData().get(DATA_PLAYER_MODE_CUSTOMISATION));
		}

		@Override
		protected PlayerInfo getPlayerInfo() {
			return skin;
		}

		@Override
		public boolean isSpectator() {
			return false;
		}

		@Override
		public boolean isCreative() {
			return false;
		}
	}
}
