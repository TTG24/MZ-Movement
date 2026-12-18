package com.mzcod.tacticalmovement.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mzcod.tacticalmovement.TacticalMovement;
import com.mzcod.tacticalmovement.client.animation.TacticalAnimations;
import com.mzcod.tacticalmovement.client.animation.TacticalArmRender;
import com.mzcod.tacticalmovement.client.debug.TacticalCrouchDebug;
import com.mzcod.tacticalmovement.client.debug.TacticalPoseDebug;
import com.mzcod.tacticalmovement.movement.MovementStance;
import com.mzcod.tacticalmovement.movement.MovementAction;
import com.mzcod.tacticalmovement.movement.MovementStateAccess;
import com.mzcod.tacticalmovement.network.MovementRequestPayload;
import com.mzcod.tacticalmovement.network.MovementStatePayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.network.chat.Component;

public final class TacticalMovementClient implements ClientModInitializer {
	private static final int PRONE_HOLD_TICKS = 8;
	// Sprint waits until the get-up out of a crouch or prone has eased this close to upright (about 0.4s).
	private static final float RISE_SPRINT_BLEND = 0.1F;
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(TacticalMovement.id("movement"));
	private static KeyMapping stanceKey;
	private static KeyMapping crouchKey;
	private static KeyMapping reloadKey;
	private static KeyMapping grenadeKey;
	private static KeyMapping inspectKey;
	private static KeyMapping inspectGunKey;
	private static KeyMapping noclipKey;
	private static boolean crouchWasDown;
	private static boolean stanceWasDown;
	private static boolean proneTriggered;
	private static boolean jumpWasDown;
	private static boolean shiftWasDown;
	private static boolean sprintWasDown;
	private static int stanceHeldTicks;
	private static boolean textureRegistered;
	/** The gun held on the previous client tick, to notice a weapon switch and drop the old gun's queued handling sounds. */
	private static String lastHeldGun;

	@Override
	public void onInitializeClient() {
		// Dev convenience: start the game window maximized (windowed, with its title bar/border).
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STARTED.register(
			client -> org.lwjgl.sdl.SDLVideo.SDL_MaximizeWindow(client.getWindow().handle()));

		stanceKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.tacticalmovement.stance", InputConstants.Type.KEYBOARD, InputConstants.KEY_C, CATEGORY));
		// Tactical crouch (toggle). Separate from vanilla shift-sneaking, which is untouched.
		crouchKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.tacticalmovement.crouch", InputConstants.Type.KEYBOARD, InputConstants.KEY_X, CATEGORY));

		// Reload (R): sent to the server, where the MinecraftZombies plugin reloads the held gun.
		reloadKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.tacticalmovement.reload", InputConstants.Type.KEYBOARD, InputConstants.KEY_R, CATEGORY));
		// Grenade (G): sent to the server, where the MinecraftZombies plugin throws one of the player's grenades.
		grenadeKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.tacticalmovement.grenade", InputConstants.Type.KEYBOARD, InputConstants.KEY_G, CATEGORY));
		// Noclip (`): sent to the server, where the NoClip plugin toggles it for operators.
		noclipKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.tacticalmovement.noclip", InputConstants.Type.KEYBOARD, InputConstants.KEY_GRAVE, CATEGORY));

		// Zombies: glowing eyes over the reworked dead face (the face itself is a texture override in the mod's assets).
		net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback.EVENT.register(
			(entityType, renderer, helper, context) -> {
				// Players (and mannequins): cosmetic clothing on the bending body
				if (renderer instanceof net.minecraft.client.renderer.entity.player.AvatarRenderer<?> avatar) {
					// (the debug figure first: clothing drapes over it)
					helper.register(new com.mzcod.tacticalmovement.client.cosmetics.physics.FigureLayer(avatar));
					helper.register(new com.mzcod.tacticalmovement.client.cosmetics.ClothingLayer(avatar, context));
				}
				if (entityType == net.minecraft.world.entity.EntityTypes.ZOMBIE) {
					@SuppressWarnings({"rawtypes", "unchecked"})
					var layer = new com.mzcod.tacticalmovement.client.animation.ZombieEyesLayer((net.minecraft.client.renderer.entity.RenderLayerParent) renderer);
					helper.register(layer);
					@SuppressWarnings({"rawtypes", "unchecked"})
					var wounds = new com.mzcod.tacticalmovement.client.wounds.WoundLayer((net.minecraft.client.renderer.entity.RenderLayerParent) renderer);
					helper.register(wounds);
				}
			});

		// Inspect the sword (first person only, nothing is sent to the server).
		inspectKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.tacticalmovement.inspect", InputConstants.Type.KEYBOARD, InputConstants.KEY_V, CATEGORY));
		// Inspect the held gun (I): looked over in first person, with its handling sounds
		inspectGunKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.tacticalmovement.inspect_gun", InputConstants.Type.KEYBOARD, InputConstants.KEY_I, CATEGORY));

		ClientPlayNetworking.registerGlobalReceiver(MovementStatePayload.TYPE, (payload, context) -> {
			if (context.client().level == null) {
				return;
			}
			var entity = context.client().level.getEntity(payload.entityId());
			if (entity instanceof MovementStateAccess state) {
				state.tacticalMovement$setStance(payload.stance());
				state.tacticalMovement$setDiveTicks(payload.diveTicks());
				entity.refreshDimensions();
			} else {
				// Not a player: a mannequin (a mirror's reflection of a player) or an avatar not spawned yet
				com.mzcod.tacticalmovement.client.animation.AvatarStances.set(payload.entityId(), payload.stance(), payload.diveTicks());
			}
		});

		// Stamina is server-authoritative; the owning client just mirrors it for the HUD and for blocking sprint.
		ClientPlayNetworking.registerGlobalReceiver(com.mzcod.tacticalmovement.network.StaminaPayload.TYPE, (payload, context) -> {
			if (context.client().player instanceof MovementStateAccess state) {
				state.tacticalMovement$setStamina(payload.stamina());
				state.tacticalMovement$setExhausted(payload.exhausted());
			}
		});
		StaminaHud.register();
		BloodFx.register();
		com.mzcod.tacticalmovement.client.animation.ZombieRise.register();
		com.mzcod.tacticalmovement.client.zombie.ZombieCrawlers.register();
		com.mzcod.tacticalmovement.client.zombie.ZombieModel.register();
		com.mzcod.tacticalmovement.client.zombie.ZombieFx.register();
		com.mzcod.tacticalmovement.client.animation.GunAnim.register();
		com.mzcod.tacticalmovement.client.animation.GunFirstPerson.registerDebug();
		com.mzcod.tacticalmovement.client.animation.GunTracers.register();
		com.mzcod.tacticalmovement.client.zombie.ZombieShock.register();
		com.mzcod.tacticalmovement.client.zombie.ZombieBurn.register();
		com.mzcod.tacticalmovement.client.zombie.ZombieKinds.register();
		com.mzcod.tacticalmovement.client.animation.GunSounds.register();
		com.mzcod.tacticalmovement.client.wounds.GoreChunks.register();
		com.mzcod.tacticalmovement.client.wounds.WoundFx.register();
		com.mzcod.tacticalmovement.client.zombie.HitAnswers.register();
		com.mzcod.tacticalmovement.client.wounds.BlockMarks.register();
		com.mzcod.tacticalmovement.client.cosmetics.DressingRoom.register();
		com.mzcod.tacticalmovement.client.wounds.Corpses.register();
		RoundHud.register();
		PowerUpHud.register();
		PlayerHud.register();
		GameHud.register();
		ChatFeed.register();
		com.mzcod.tacticalmovement.client.debug.DevCommands.register();
		// /e: the local player's poses and animations (sit, kneel, lounge, ..., shake), see Emotes
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
			dispatcher.register(com.mzcod.tacticalmovement.client.animation.Emotes.command()));
		ScreenFx.register();
		ScopeHud.register();
		NoclipClient.register();
		BusPlatform.register();
		com.mzcod.tacticalmovement.client.cutscene.GameOverCutscene.register();

		// Last stand: the server says the player is downed, so the screen turns black and white (a post-processing shader).
		ClientPlayNetworking.registerGlobalReceiver(com.mzcod.tacticalmovement.network.DownedPayload.TYPE, (payload, context) -> {
			if (context.client().player != null) {
				int level = Math.max(0, Math.min(9, payload.level()));
				PlayerHud.setDowned(level > 0);
				ScreenFx.base(level == 0
					? java.util.List.of()
					: java.util.List.of(TacticalMovement.id("grayscale_" + level)));
			}
		});

		// Tell a companion Paper plugin that this client has the mod, so it hides its fallback models/HUD from us.
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.JOIN.register(
			(handler, sender, client) -> send(MovementAction.HELLO));

		ClientTickEvents.START_CLIENT_TICK.register(TacticalMovementClient::tickInput);
		ClientTickEvents.END_CLIENT_TICK.register(TacticalMovementClient::tickStanceVisual);
		ClientTickEvents.END_CLIENT_TICK.register(com.mzcod.tacticalmovement.client.animation.AvatarStances::tick);
		registerDebugCommands();
		// Loose cloth of cosmetic shirts and pants (from the server's resource pack)
		com.mzcod.tacticalmovement.client.cosmetics.physics.GarmentCloth.register();
		com.mzcod.tacticalmovement.client.cosmetics.physics.FigureOptions.register();
	}

	/** /tacticaledbg screenfx on|off, or preview one: screenfx &lt;effect&gt; [strength] [seconds]. */
	private static com.mojang.brigadier.builder.LiteralArgumentBuilder<FabricClientCommandSource> screenFxCommand() {
		var command = ClientCommands.literal("screenfx")
			.then(ClientCommands.literal("on").executes(ctx -> { ScreenFx.setEnabled(true); send(ctx, "screen effects on"); return 1; }))
			.then(ClientCommands.literal("off").executes(ctx -> { ScreenFx.setEnabled(false); send(ctx, "screen effects off"); return 1; }));
		for (ScreenFx.Fx fx : ScreenFx.Fx.values()) {
			command.then(ClientCommands.literal(fx.name().toLowerCase(java.util.Locale.ROOT))
				.executes(ctx -> previewFx(ctx, fx, 1.0F, 8.0F))
				.then(ClientCommands.argument("strength", FloatArgumentType.floatArg(0.0F, 1.0F))
					.executes(ctx -> previewFx(ctx, fx, FloatArgumentType.getFloat(ctx, "strength"), 8.0F))
					.then(ClientCommands.argument("seconds", FloatArgumentType.floatArg(0.5F, 120.0F))
						.executes(ctx -> previewFx(ctx, fx, FloatArgumentType.getFloat(ctx, "strength"),
							FloatArgumentType.getFloat(ctx, "seconds"))))));
		}
		return command;
	}

	private static int previewFx(com.mojang.brigadier.context.CommandContext<FabricClientCommandSource> ctx, ScreenFx.Fx fx,
		float strength, float seconds) {
		ScreenFx.force(fx, strength, seconds);
		send(ctx, "screen effect " + fx.name().toLowerCase(java.util.Locale.ROOT) + " at " + strength + " for " + seconds + "s");
		return 1;
	}

	// Ease the per-entity prone blend toward 1 while low-profile, toward 0 otherwise.
	// Drop-in is a touch faster than the get-up for a tactical feel. Purely visual, so it is
	// applied to every player in the client world (local + remote). Speed is live-tunable via
	// /tacticaledbg pronespeed <rate> (TacticalPoseDebug.proneBlendRate).
	private static int swapHeldTicks;

	/**
	 * Holding F (swap hands) only repeats from the keyboard while no other key is pressed, so hold-to-repair stopped as soon
	 * as the player moved. While F is down and a movement key is too, resend the swap every few ticks ourselves.
	 */
	private static void keepSwapHeld(Minecraft client) {
		if (client.player == null || client.gui.screen() != null || !client.options.keySwapOffhand.isDown()) {
			swapHeldTicks = 0;
			return;
		}
		swapHeldTicks++;
		var o = client.options;
		boolean moving = o.keyUp.isDown() || o.keyDown.isDown() || o.keyLeft.isDown() || o.keyRight.isDown();
		if (moving && swapHeldTicks > 6 && swapHeldTicks % 4 == 0) {
			client.player.connection.send(new net.minecraft.network.protocol.game.ServerboundPlayerActionPacket(
				net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND,
				net.minecraft.core.BlockPos.ZERO, net.minecraft.core.Direction.DOWN));
		}
	}

	private static void tickStanceVisual(Minecraft client) {
		if (client.level == null) {
			return;
		}
		float dropRate = TacticalPoseDebug.proneBlendRate;
		float upRate = TacticalPoseDebug.proneGetUpRate;
		for (var player : client.level.players()) {
			if (!(player instanceof MovementStateAccess state)) {
				continue;
			}
			boolean low = state.tacticalMovement$getStance().isLowProfile();
			boolean crouchingNow = state.tacticalMovement$getStance() == MovementStance.CROUCHING;
			float target = low ? 1.0F : 0.0F;
			float rate = low ? dropRate : upRate;
			float prevProne = state.tacticalMovement$getProneBlend();
			float next = prevProne + (target - prevProne) * rate;
			if (Math.abs(target - next) < 0.002F) {
				next = target;
			}
			// Prone -> crouch: hold the prone pose as the cross-fade's start point until the crouch blend
			// has fully taken over (see PlayerModelMixin), then drop it.
			if (crouchingNow && prevProne > 0.0F) {
				next = state.tacticalMovement$getCrouchBlend() >= 0.999F ? 0.0F : prevProne;
			}
			state.tacticalMovement$setProneBlend(next);

			// Tactical crouch blend: eases toward 1 while CROUCHING, toward 0 otherwise.
			boolean crouching = state.tacticalMovement$getStance() == MovementStance.CROUCHING;
			float crouchTarget = crouching ? 1.0F : 0.0F;
			float crouchNext = state.tacticalMovement$getCrouchBlend()
				+ (crouchTarget - state.tacticalMovement$getCrouchBlend()) * TacticalCrouchDebug.blendRate;
			if (Math.abs(crouchTarget - crouchNext) < 0.002F) {
				crouchNext = crouchTarget;
			}
			// Crouch -> prone: hold the crouch pose as the cross-fade's start point until the prone blend has
			// fully taken over (see PlayerModelMixin), then drop it.
			if (low && state.tacticalMovement$getCrouchBlend() > 0.0F) {
				crouchNext = next >= 0.999F ? 0.0F : state.tacticalMovement$getCrouchBlend();
			}
			state.tacticalMovement$setCrouchBlend(crouchNext);
		}
	}

	private static void tickInput(Minecraft client) {
		com.mzcod.tacticalmovement.client.KnifeEditor.tick(client);
		keepSwapHeld(client);
		if (!textureRegistered && client.getTextureManager() != null) {
			textureRegistered = true;
			NativeImage pixel = new NativeImage(1, 1, false);
			pixel.setPixelABGR(0, 0, (255 << 24) | (55 << 16) | (80 << 8) | 70);
			TextureResources res = TextureResources.from2dImage(() -> "tacticalmovement_uniform_arm", pixel);
			client.getTextureManager().registerProvider(TacticalArmRender.UNIFORM_TEXTURE, new ExternalTextureProvider(res));
		}

		// Sprinting waits for the get-up out of a crouch or prone to finish (the stance itself is already STANDING).
		com.mzcod.tacticalmovement.movement.SprintLock.rising = client.player instanceof MovementStateAccess rs
			&& (rs.tacticalMovement$getProneBlend() > RISE_SPRINT_BLEND || rs.tacticalMovement$getCrouchBlend() > RISE_SPRINT_BLEND);

		if (client.player == null || client.gui.screen() != null) {
			resetInput();
			return;
		}

		// A reload and an inspect belong to the gun they started on: switched to another weapon (or put the gun down)
		// and they are over, not kept playing on whatever is held now. The gun's handling sounds that were still queued
		// (magazine, bolt, shells...) are dropped at the same moment, so they aren't heard on the gun held now.
		{
			int me = client.player.getId();
			String held = com.mzcod.tacticalmovement.client.animation.GunAnim.gunId(client.player.getMainHandItem());
			if (!java.util.Objects.equals(lastHeldGun, held)) {
				if (lastHeldGun != null) {
					com.mzcod.tacticalmovement.client.animation.GunSounds.cancel(me);
				}
				lastHeldGun = held;
			}
			com.mzcod.tacticalmovement.client.animation.GunAnim.checkReload(me, held);
			if (com.mzcod.tacticalmovement.client.animation.GunAnim.look(me) >= 0
					&& !java.util.Objects.equals(com.mzcod.tacticalmovement.client.animation.GunAnim.lookGun(me), held)) {
				com.mzcod.tacticalmovement.client.animation.GunAnim.stopLook(me);
			}
		}

		if (((MovementStateAccess) client.player).tacticalMovement$isExhausted()) {
			com.mzcod.tacticalmovement.movement.SprintLock.locked = true;
		} else if (com.mzcod.tacticalmovement.movement.SprintLock.locked && !client.options.keySprint.isDown()) {
			com.mzcod.tacticalmovement.movement.SprintLock.locked = false;
		}

		while (inspectGunKey.consumeClick()) {
			if (client.player != null && com.mzcod.tacticalmovement.client.animation.GunAnim.style(client.player.getMainHandItem()) != null) {
				int me = client.player.getId();
				boolean was = com.mzcod.tacticalmovement.client.animation.GunAnim.look(me) >= 0;
				com.mzcod.tacticalmovement.client.animation.GunAnim.inspect(me);
				if (!was && com.mzcod.tacticalmovement.client.animation.GunAnim.look(me) >= 0) {
					com.mzcod.tacticalmovement.client.animation.GunSounds.inspect(me);
				}
			}
		}
		while (inspectKey.consumeClick()) {
			com.mzcod.tacticalmovement.client.animation.SwordInspect.begin();
		}
		com.mzcod.tacticalmovement.client.animation.SwordInspect.tick(client);

		while (noclipKey.consumeClick()) {
			if (ClientPlayNetworking.canSend(com.mzcod.tacticalmovement.network.NoclipTogglePayload.TYPE)) {
				ClientPlayNetworking.send(new com.mzcod.tacticalmovement.network.NoclipTogglePayload());
			}
		}
		while (grenadeKey.consumeClick()) {
			if (ClientPlayNetworking.canSend(com.mzcod.tacticalmovement.network.GrenadeRequestPayload.TYPE)) {
				ClientPlayNetworking.send(new com.mzcod.tacticalmovement.network.GrenadeRequestPayload());
			}
		}
		while (reloadKey.consumeClick()) {
			try {
				ClientPlayNetworking.send(new com.mzcod.tacticalmovement.network.ReloadRequestPayload());
			} catch (RuntimeException e) {
				TacticalMovement.LOGGER.warn("[tactical] could not send reload ({})", e.getMessage());
			}
		}

		boolean stanceDown = stanceKey.isDown();
		if (stanceDown) {
			stanceHeldTicks++;
			if (!proneTriggered && stanceHeldTicks >= PRONE_HOLD_TICKS) {
				proneTriggered = true;
				send(MovementAction.ENTER_PRONE);
			}
		} else if (stanceWasDown) {
			// A quick TAP of C (released before the prone hold threshold) toggles the tactical crouch;
			// holding it still goes prone.
			if (!proneTriggered && stanceHeldTicks < PRONE_HOLD_TICKS) {
				toggleCrouch((MovementStateAccess) client.player);
			}
			stanceHeldTicks = 0;
			proneTriggered = false;
		}
		stanceWasDown = stanceDown;

		MovementStateAccess state = (MovementStateAccess) client.player;
		boolean crouchDown = crouchKey.isDown();
		if (crouchDown && !crouchWasDown) {
			toggleCrouch(state);
		}
		crouchWasDown = crouchDown;

		boolean jumpDown = client.options.keyJump.isDown();
		if (jumpDown && !jumpWasDown) {
			if (state.tacticalMovement$getStance() == MovementStance.CROUCHING) {
				// Space stands you back up instead of jumping (the jump is cancelled in LivingEntityJumpMixin).
				send(MovementAction.EXIT_CROUCH);
			}
			if (state.tacticalMovement$getStance().isLowProfile()) {
				if (roomFor(client.player, 1.8)) {
					send(MovementAction.EXIT_PRONE);
				} else {
					noRoom(client.player);
				}
			}
		}
		jumpWasDown = jumpDown;

		// Sprinting and then pressing shift does the dolphin dive (space is a normal jump again). Checked at the start of the
		// tick, before vanilla turns the shift press into "stop sprinting".
		boolean shiftDown = client.options.keyShift.isDown();
		if (shiftDown && !shiftWasDown && client.player.isSprinting() && state.tacticalMovement$getStance() == MovementStance.STANDING) {
			send(MovementAction.DOLPHIN_DIVE);
		}
		shiftWasDown = shiftDown;

		// Pressing sprint while crouched or prone stands you up; holding it starts the sprint once you're up.
		boolean sprintDown = client.options.keySprint.isDown();
		if (sprintDown && !sprintWasDown) {
			if (state.tacticalMovement$getStance() == MovementStance.CROUCHING) {
				send(MovementAction.EXIT_CROUCH);
			} else if (state.tacticalMovement$getStance() == MovementStance.PRONE) {
				if (roomFor(client.player, 1.8)) {
					send(MovementAction.EXIT_PRONE);
				} else {
					noRoom(client.player);
				}
			}
		}
		sprintWasDown = sprintDown;
	}

	private static void send(MovementAction action) {
		// Not gated on canSend: a Paper/Purpur server running the companion plugin receives this as a plain plugin
		// message and does not always advertise the channel to Fabric clients.
		try {
			ClientPlayNetworking.send(new MovementRequestPayload(action));
		} catch (RuntimeException e) {
			TacticalMovement.LOGGER.warn("[tactical] client could not send {} ({})", action, e.getMessage());
		}
	}

	/** Is there room above the player's feet for a body this tall? (Prone under a block can't get up.) */
	public static boolean roomFor(net.minecraft.world.entity.player.Player player, double height) {
		net.minecraft.world.phys.Vec3 p = player.position();
		double half = player.getBbWidth() / 2.0;
		return player.level().noCollision(player, new net.minecraft.world.phys.AABB(p.x - half, p.y, p.z - half, p.x + half, p.y + height, p.z + half).deflate(1.0E-7))
			// (and the bus's roof: getting up under it shoved the player out through its wall)
			&& (!(player instanceof net.minecraft.client.player.LocalPlayer lp) || BusPlatform.fits(lp, half * 2, height));
	}

	private static void noRoom(net.minecraft.world.entity.player.Player player) {
		net.minecraft.client.Minecraft.getInstance().gui.hud.setOverlayMessage(net.minecraft.network.chat.Component.literal("Not enough room to get up"), false);
	}

	private static void toggleCrouch(MovementStateAccess state) {
		if (state.tacticalMovement$getStance() == MovementStance.PRONE && state instanceof net.minecraft.world.entity.player.Player player
			&& !roomFor(player, 1.5)) {
			noRoom(player);
			return;
		}
		send(state.tacticalMovement$getStance() == MovementStance.CROUCHING
			? MovementAction.EXIT_CROUCH
			: MovementAction.ENTER_CROUCH);
	}

	private static void resetInput() {
		crouchWasDown = false;
		stanceWasDown = false;
		proneTriggered = false;
		jumpWasDown = false;
		shiftWasDown = false;
		sprintWasDown = false;
		stanceHeldTicks = 0;
	}

	// ---- Live pose editor (accurate debugging) ------------------------------------

	private static void registerDebugCommands() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
			dispatcher.register(ClientCommands.literal("tacticaledbg")
				.requires(source -> source.getPlayer() != null)
				.then(ClientCommands.literal("on").executes(TacticalMovementClient::cmdOn))
				.then(ClientCommands.literal("off").executes(TacticalMovementClient::cmdOff))
				.then(ClientCommands.literal("prone").executes(TacticalMovementClient::cmdProne))
				.then(ClientCommands.literal("copy").executes(TacticalMovementClient::cmdCopy))
				.then(ClientCommands.literal("reset").executes(TacticalMovementClient::cmdReset))
				.then(ClientCommands.literal("dump").executes(TacticalMovementClient::cmdDump))
				.then(ClientCommands.literal("headcam")
					.then(ClientCommands.literal("on").executes(TacticalMovementClient::cmdHeadcamOn))
					.then(ClientCommands.literal("off").executes(TacticalMovementClient::cmdHeadcamOff)))
				.then(ClientCommands.literal("downed")
					.then(ClientCommands.literal("rarm").then(ClientCommands.argument("rad", FloatArgumentType.floatArg()).executes(ctx -> {
						com.mzcod.tacticalmovement.client.animation.DownedTune.rightArm = FloatArgumentType.getFloat(ctx, "rad");
						return 1;
					})))
					.then(ClientCommands.literal("larm").then(ClientCommands.argument("rad", FloatArgumentType.floatArg()).executes(ctx -> {
						com.mzcod.tacticalmovement.client.animation.DownedTune.leftArm = FloatArgumentType.getFloat(ctx, "rad");
						return 1;
					})))
					.then(ClientCommands.literal("rleg").then(ClientCommands.argument("rad", FloatArgumentType.floatArg()).executes(ctx -> {
						com.mzcod.tacticalmovement.client.animation.DownedTune.rightLeg = FloatArgumentType.getFloat(ctx, "rad");
						return 1;
					})))
					.then(ClientCommands.literal("rshin").then(ClientCommands.argument("rad", FloatArgumentType.floatArg()).executes(ctx -> {
						com.mzcod.tacticalmovement.client.animation.DownedTune.rightShin = FloatArgumentType.getFloat(ctx, "rad");
						return 1;
					}))))
				.then(ClientCommands.literal("headpitch").then(ClientCommands.argument("factor", FloatArgumentType.floatArg()).executes(TacticalMovementClient::cmdHeadPitch)))
				.then(ClientCommands.literal("headoffset").then(ClientCommands.argument("deg", FloatArgumentType.floatArg()).executes(TacticalMovementClient::cmdHeadOffset)))
				.then(ClientCommands.literal("swordamp").then(ClientCommands.argument("rad", FloatArgumentType.floatArg()).executes(TacticalMovementClient::cmdSwordAmp)))
				.then(ClientCommands.literal("swordlift").then(ClientCommands.argument("rad", FloatArgumentType.floatArg()).executes(TacticalMovementClient::cmdSwordLift)))
				.then(ClientCommands.literal("standingswordamp").then(ClientCommands.argument("rad", FloatArgumentType.floatArg()).executes(TacticalMovementClient::cmdStandingSwordAmp)))
				.then(ClientCommands.literal("swordtwist").then(ClientCommands.argument("rad", FloatArgumentType.floatArg()).executes(TacticalMovementClient::cmdSwordTwist)))
				.then(ClientCommands.literal("cstance").executes(TacticalMovementClient::cmdCrouchStance))
				.then(ClientCommands.literal("cswing")
					.then(ClientCommands.argument("sweep", FloatArgumentType.floatArg())
						.then(ClientCommands.argument("twist", FloatArgumentType.floatArg())
							.then(ClientCommands.argument("lift", FloatArgumentType.floatArg()).executes(ctx -> {
								TacticalCrouchDebug.swingSweep = FloatArgumentType.getFloat(ctx, "sweep");
								TacticalCrouchDebug.swingTwist = FloatArgumentType.getFloat(ctx, "twist");
								TacticalCrouchDebug.swingLift = FloatArgumentType.getFloat(ctx, "lift");
								send(ctx, "crouch sword swing: sweep=" + TacticalCrouchDebug.swingSweep
									+ " twist=" + TacticalCrouchDebug.swingTwist + " lift=" + TacticalCrouchDebug.swingLift);
								return 1;
							})))))
				.then(ClientCommands.literal("cshin").then(ClientCommands.argument("rad", FloatArgumentType.floatArg()).executes(ctx -> {
					TacticalCrouchDebug.shinBend = FloatArgumentType.getFloat(ctx, "rad");
					send(ctx, "crouch knee bend (shin vs thigh) = " + TacticalCrouchDebug.shinBend + " rad");
					return 1;
				})))
				.then(ClientCommands.literal("ceye").then(ClientCommands.argument("height", FloatArgumentType.floatArg(0.3F, 1.8F)).executes(ctx -> {
					float h = FloatArgumentType.getFloat(ctx, "height");
					com.mzcod.tacticalmovement.movement.CrouchConfig.eyeHeight = h;
					com.mzcod.tacticalmovement.movement.CrouchConfig.boxHeight = Math.max(1.0F, h + 0.27F);
					var p = Minecraft.getInstance().player;
					if (p != null) {
						p.refreshDimensions();
					}
					send(ctx, "crouch camera/eye height = " + h);
					return 1;
				})))
				.then(ClientCommands.literal("fpbob")
					.then(ClientCommands.argument("kind", StringArgumentType.word())
						.then(ClientCommands.argument("camY", FloatArgumentType.floatArg())
							.then(ClientCommands.argument("pitch", FloatArgumentType.floatArg())
								.then(ClientCommands.argument("handY", FloatArgumentType.floatArg()).executes(ctx -> {
									String kind = StringArgumentType.getString(ctx, "kind");
									String[] names = com.mzcod.tacticalmovement.client.animation.FpStanceAnim.BOB_NAMES;
									for (int i = 0; i < names.length; i++) {
										if (names[i].equalsIgnoreCase(kind)) {
											float[] b = com.mzcod.tacticalmovement.client.animation.FpStanceAnim.bob[i];
											b[0] = FloatArgumentType.getFloat(ctx, "camY");
											b[1] = FloatArgumentType.getFloat(ctx, "pitch");
											b[2] = FloatArgumentType.getFloat(ctx, "handY");
											send(ctx, "1p bob " + names[i] + " set (negative = dips first, positive = lifts first)");
											return 1;
										}
									}
									send(ctx, "kind must be one of: entercrouch, enterprone, exitcrouch, exitprone");
									return 0;
								}))))))
				.then(ClientCommands.literal("fpbobtime")
					.then(ClientCommands.argument("decay", FloatArgumentType.floatArg(0.5F, 30.0F))
						.then(ClientCommands.argument("freq", FloatArgumentType.floatArg(1.0F, 40.0F)).executes(ctx -> {
							com.mzcod.tacticalmovement.client.animation.FpStanceAnim.bobDecay = FloatArgumentType.getFloat(ctx, "decay");
							com.mzcod.tacticalmovement.client.animation.FpStanceAnim.bobFreq = FloatArgumentType.getFloat(ctx, "freq");
							send(ctx, "1p transition bob decay/freq set");
							return 1;
						}))))
				.then(ClientCommands.literal("fpidle")
					.then(ClientCommands.argument("cam", FloatArgumentType.floatArg())
						.then(ClientCommands.argument("hand", FloatArgumentType.floatArg())
							.then(ClientCommands.argument("rate", FloatArgumentType.floatArg()).executes(ctx -> {
								com.mzcod.tacticalmovement.client.animation.FpStanceAnim.idleCam = FloatArgumentType.getFloat(ctx, "cam");
								com.mzcod.tacticalmovement.client.animation.FpStanceAnim.idleHand = FloatArgumentType.getFloat(ctx, "hand");
								com.mzcod.tacticalmovement.client.animation.FpStanceAnim.idleRate = FloatArgumentType.getFloat(ctx, "rate");
								send(ctx, "1p standing idle breathing set");
								return 1;
							})))))
				.then(ClientCommands.literal("stamina")
					.executes(ctx -> {
						send(ctx, String.format(java.util.Locale.ROOT,
							"stamina: max=%.0f sprintDrain=%.2f/tick regen=%.2f/tick regenDelay=%d diveCost=%.0f recover=%.0f",
							com.mzcod.tacticalmovement.movement.StaminaConfig.max,
							com.mzcod.tacticalmovement.movement.StaminaConfig.sprintDrain,
							com.mzcod.tacticalmovement.movement.StaminaConfig.regen,
							com.mzcod.tacticalmovement.movement.StaminaConfig.regenDelay,
							com.mzcod.tacticalmovement.movement.StaminaConfig.diveCost,
							com.mzcod.tacticalmovement.movement.StaminaConfig.recoverThreshold));
						return 1;
					})
					.then(ClientCommands.argument("sprintDrain", FloatArgumentType.floatArg(0.0F))
						.then(ClientCommands.argument("regen", FloatArgumentType.floatArg(0.0F))
							.then(ClientCommands.argument("diveCost", FloatArgumentType.floatArg(0.0F)).executes(ctx -> {
								com.mzcod.tacticalmovement.movement.StaminaConfig.sprintDrain = FloatArgumentType.getFloat(ctx, "sprintDrain");
								com.mzcod.tacticalmovement.movement.StaminaConfig.regen = FloatArgumentType.getFloat(ctx, "regen");
								com.mzcod.tacticalmovement.movement.StaminaConfig.diveCost = FloatArgumentType.getFloat(ctx, "diveCost");
								send(ctx, "stamina drain/regen/dive cost set (per tick; single-player/integrated server)");
								return 1;
							})))))
				// /tacticaledbg rise [seconds]: nearby zombies (24 blocks) play the spawn dig-up animation now, on this client only;
				// /tacticaledbg rise hold <t>: every zombie is held at t seconds into it (0..2.5), /tacticaledbg rise hold -1 to stop
				// /tacticaledbg vanilla: see what players without the mod see. Zombies drop this mod's animations (walk, attack, rise)
				// and the server sends you its BetterModel models instead (/tmove nomod, needs op). Run again to go back.
				.then(ClientCommands.literal("vanilla").executes(ctx -> {
					boolean on = com.mzcod.tacticalmovement.client.animation.ZombieRise.enabled;
					com.mzcod.tacticalmovement.client.animation.ZombieRise.enabled = !on;
					com.mzcod.tacticalmovement.client.animation.ZombieAnim.enabled = !on;
					var mc = Minecraft.getInstance();
					if (mc.player != null) {
						mc.player.connection.sendCommand("tmove nomod " + (on ? "on" : "off"));
					}
					send(ctx, on ? "no-mod view ON: vanilla zombies, the server's models" : "no-mod view OFF: this mod's animations again");
					return 1;
				}))
				.then(ClientCommands.literal("rise")
					.executes(ctx -> {
						int n = com.mzcod.tacticalmovement.client.animation.ZombieRise.debugRise(Minecraft.getInstance(), 24,
							com.mzcod.tacticalmovement.client.animation.ZombieRiseKeys.LENGTH);
						send(ctx, n + " zombie(s) rising");
						return 1;
					})
					.then(ClientCommands.literal("hold")
						.then(ClientCommands.argument("t", FloatArgumentType.floatArg(-1.0F, 10.0F)).executes(ctx -> {
							com.mzcod.tacticalmovement.client.animation.ZombieRise.freezeAt = FloatArgumentType.getFloat(ctx, "t");
							send(ctx, com.mzcod.tacticalmovement.client.animation.ZombieRise.freezeAt < 0 ? "rise hold off"
								: "every zombie held at " + com.mzcod.tacticalmovement.client.animation.ZombieRise.freezeAt + " s of the rise");
							return 1;
						})))
					.then(ClientCommands.argument("seconds", FloatArgumentType.floatArg(0.1F, 60.0F)).executes(ctx -> {
						int n = com.mzcod.tacticalmovement.client.animation.ZombieRise.debugRise(Minecraft.getInstance(), 24,
							FloatArgumentType.getFloat(ctx, "seconds"));
						send(ctx, n + " zombie(s) rising over " + FloatArgumentType.getFloat(ctx, "seconds") + " s");
						return 1;
					})))
				.then(screenFxCommand())
				.then(com.mzcod.tacticalmovement.client.zombie.ZombieFigureCommand.build())
				// /tacticaledbg npc [test|spawn|clear]: which players count as a plugin's NPC (drawn plain), the rule's cases, a test NPC
				.then(com.mzcod.tacticalmovement.client.npc.FakePlayers.command())
				// /tacticaledbg figure <bust 0-1> <hips 0-1> | off | default: overrides YOUR OWN female figure for this session (by
				// default players have it by their dressing-room choice, else by skin: slim = 0.5 / 0.5, wide = none)
				.then(ClientCommands.literal("figure")
					.then(ClientCommands.literal("off").executes(ctx -> {
						com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSizes.setLocalOverride(new com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSizes.Size(0, 0));
						com.mzcod.tacticalmovement.client.cosmetics.physics.GarmentPhysics.clear();
						send(ctx, "your figure: off (override; /tacticaledbg figure default to go back to the default)");
						return 1;
					}))
					.then(ClientCommands.literal("default").executes(ctx -> {
						com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSizes.setLocalOverride(null);
						com.mzcod.tacticalmovement.client.cosmetics.physics.GarmentPhysics.clear();
						send(ctx, "your figure: default (your dressing-room choice, else your skin: slim = 0.5 / 0.5, wide = the male body)");
						return 1;
					}))
					.then(ClientCommands.argument("bust", FloatArgumentType.floatArg(0.0F, 1.0F))
						.then(ClientCommands.argument("hips", FloatArgumentType.floatArg(0.0F, 1.0F)).executes(ctx -> {
							float b = FloatArgumentType.getFloat(ctx, "bust"), h = FloatArgumentType.getFloat(ctx, "hips");
							com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSizes.setLocalOverride(new com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSizes.Size(b, h));
							com.mzcod.tacticalmovement.client.cosmetics.physics.GarmentPhysics.clear();
							send(ctx, "your figure: bust " + b + ", hips " + h + " (override, any skin; /tacticaledbg figure default to undo)");
							return 1;
						}))))
				// /tacticaledbg male <muscle 0-1> | off | default: overrides YOUR OWN body for this session as the male body with that
				// muscle (any skin), or the plain body (off); default = by your dressing-room choice, else your skin (wide = male)
				.then(ClientCommands.literal("male")
					.then(ClientCommands.literal("off").executes(ctx -> {
						com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSizes.setLocalMale(-1F);
						com.mzcod.tacticalmovement.client.cosmetics.physics.GarmentPhysics.clear();
						send(ctx, "your male body: off (override; /tacticaledbg male default to go back to the default)");
						return 1;
					}))
					.then(ClientCommands.literal("default").executes(ctx -> {
						com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSizes.setLocalMale(null);
						com.mzcod.tacticalmovement.client.cosmetics.physics.GarmentPhysics.clear();
						send(ctx, "your body: default (your dressing-room choice, else your skin: slim = female figure, wide = male)");
						return 1;
					}))
					.then(ClientCommands.argument("muscle", FloatArgumentType.floatArg(0.0F, 1.0F)).executes(ctx -> {
						float m = FloatArgumentType.getFloat(ctx, "muscle");
						com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSizes.setLocalMale(m);
						com.mzcod.tacticalmovement.client.cosmetics.physics.GarmentPhysics.clear();
						send(ctx, "your male body: muscle " + m + " (override, any skin; /tacticaledbg male default to undo)");
						return 1;
					})))
				// /tacticaledbg figidle <0-4> [phase 0-1]: debug, every figure player plays that idle on a loop (1 weight shift,
				// 2 hand on hip, 3 look around, 4 stretch), or frozen at that point of it; 0 = the normal random idles
				.then(ClientCommands.literal("figidle")
					.then(ClientCommands.argument("kind", IntegerArgumentType.integer(0, 4)).executes(ctx -> {
						com.mzcod.tacticalmovement.client.animation.FigureIdleStance.forceIdle = IntegerArgumentType.getInteger(ctx, "kind");
						com.mzcod.tacticalmovement.client.animation.FigureIdleStance.forcePhase = -1.0F;
						send(ctx, "figure idle: " + com.mzcod.tacticalmovement.client.animation.FigureIdleStance.forceIdle + " (0 = normal)");
						return 1;
					})
						.then(ClientCommands.argument("phase", FloatArgumentType.floatArg(0.0F, 1.0F)).executes(ctx -> {
							com.mzcod.tacticalmovement.client.animation.FigureIdleStance.forceIdle = IntegerArgumentType.getInteger(ctx, "kind");
							com.mzcod.tacticalmovement.client.animation.FigureIdleStance.forcePhase = FloatArgumentType.getFloat(ctx, "phase");
							send(ctx, "figure idle: " + com.mzcod.tacticalmovement.client.animation.FigureIdleStance.forceIdle + " frozen at "
								+ com.mzcod.tacticalmovement.client.animation.FigureIdleStance.forcePhase);
							return 1;
						}))))
				// /tacticaledbg joints on|off|default: limbs joined to the body (shoulders on the chest, hips under the pelvis)
				// instead of hinged boxes. By default only figure players have them; on / off forces it for everyone (debug)
				.then(ClientCommands.literal("joints")
					.then(ClientCommands.literal("on").executes(ctx -> forceBody(ctx, true, Boolean.TRUE, "joined limbs ON for everyone")))
					.then(ClientCommands.literal("off").executes(ctx -> forceBody(ctx, true, Boolean.FALSE, "joined limbs OFF for everyone")))
					.then(ClientCommands.literal("default").executes(ctx -> forceBody(ctx, true, null,
						"joined limbs: default (figure players only)"))))
				// /tacticaledbg human on|off|default: a human torso, an hourglass with a narrower waist, the skin's pixels kept.
				// By default only figure players have it; on / off forces it for everyone (debug)
				.then(ClientCommands.literal("human")
					.then(ClientCommands.literal("on").executes(ctx -> forceBody(ctx, false, Boolean.TRUE, "human body ON for everyone")))
					.then(ClientCommands.literal("off").executes(ctx -> forceBody(ctx, false, Boolean.FALSE, "human body OFF for everyone")))
					.then(ClientCommands.literal("default").executes(ctx -> forceBody(ctx, false, null,
						"human body: default (figure players only)"))))
				// /tacticaledbg cloth on|off: cloaks as simulated cloth, or the rigid cloak (to compare)
				.then(ClientCommands.literal("cloth")
					.then(ClientCommands.literal("on").executes(ctx -> {
						com.mzcod.tacticalmovement.client.cosmetics.physics.ClothCloaks.enabled = true;
						send(ctx, "cloth cloaks on");
						return 1;
					}))
					.then(ClientCommands.literal("off").executes(ctx -> {
						com.mzcod.tacticalmovement.client.cosmetics.physics.ClothCloaks.enabled = false;
						com.mzcod.tacticalmovement.client.cosmetics.physics.ClothCloaks.clear();
						com.mzcod.tacticalmovement.client.cosmetics.physics.GarmentPhysics.clear();
						send(ctx, "cloth cloaks off");
						return 1;
					})))
				// /tacticaledbg hud [on|off|points <change>]: the player panel with made-up points and teammates
				.then(ClientCommands.literal("hud")
					.executes(ctx -> { PlayerHud.preview(true); send(ctx, "player panel preview on (hurt yourself: /damage @s 4)"); return 1; })
					.then(ClientCommands.literal("on").executes(ctx -> { PlayerHud.preview(true); send(ctx, "player panel preview on"); return 1; }))
					.then(ClientCommands.literal("off").executes(ctx -> { PlayerHud.preview(false); send(ctx, "player panel preview off"); return 1; }))
					.then(ClientCommands.literal("points")
						.then(ClientCommands.argument("change", com.mojang.brigadier.arguments.IntegerArgumentType.integer())
							.executes(ctx -> {
								PlayerHud.previewPoints(com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "change"));
								return 1;
							}))))
				.then(ClientCommands.literal("round")
					.then(ClientCommands.argument("round", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0))
						.executes(ctx -> {
							RoundHud.preview(com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "round"));
							return 1;
						})))
				.then(ClientCommands.literal("zombie")
					.executes(ctx -> {
						send(ctx, "zombie anim " + (com.mzcod.tacticalmovement.client.animation.ZombieAnim.enabled ? "on" : "off")
							+ ", last walk speed " + String.format("%.2f", com.mzcod.tacticalmovement.client.animation.ZombieAnim.lastSpeed)
							+ ", sprint " + com.mzcod.tacticalmovement.client.animation.ZombieAnim.sprintFrom + " -> " + com.mzcod.tacticalmovement.client.animation.ZombieAnim.sprintTo);
						return 1;
					})
					.then(ClientCommands.literal("on").executes(ctx -> { com.mzcod.tacticalmovement.client.animation.ZombieAnim.enabled = true; send(ctx, "zombie anim on"); return 1; }))
					.then(ClientCommands.literal("off").executes(ctx -> { com.mzcod.tacticalmovement.client.animation.ZombieAnim.enabled = false; send(ctx, "zombie anim off"); return 1; }))
					.then(ClientCommands.literal("sprint")
						.then(ClientCommands.argument("from", FloatArgumentType.floatArg(0.0F, 2.0F))
							.then(ClientCommands.argument("to", FloatArgumentType.floatArg(0.0F, 2.0F)).executes(ctx -> {
								com.mzcod.tacticalmovement.client.animation.ZombieAnim.sprintFrom = FloatArgumentType.getFloat(ctx, "from");
								com.mzcod.tacticalmovement.client.animation.ZombieAnim.sprintTo = FloatArgumentType.getFloat(ctx, "to");
								send(ctx, "zombie sprint blend set");
								return 1;
							})))))
				.then(ClientCommands.literal("inspect")
					.then(ClientCommands.literal("reset").executes(ctx -> {
						com.mzcod.tacticalmovement.client.animation.SwordInspect.reset();
						send(ctx, "inspect values reset");
						return 1;
					}))
					.then(ClientCommands.argument("name", com.mojang.brigadier.arguments.StringArgumentType.word())
						.then(ClientCommands.argument("value", FloatArgumentType.floatArg()).executes(ctx -> {
							String name = com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "name");
							var names = com.mzcod.tacticalmovement.client.animation.SwordInspect.NAMES;
							for (int i = 0; i < names.length; i++) {
								if (names[i].equals(name)) {
									com.mzcod.tacticalmovement.client.animation.SwordInspect.p[i] = FloatArgumentType.getFloat(ctx, "value");
									send(ctx, "inspect " + name + " set");
									return 1;
								}
							}
							send(ctx, "name must be one of: " + String.join(", ", names));
							return 0;
						}))))
				.then(ClientCommands.literal("fpdive")
					.then(ClientCommands.argument("reach", FloatArgumentType.floatArg())
						.then(ClientCommands.argument("lift", FloatArgumentType.floatArg())
							.then(ClientCommands.argument("impact", FloatArgumentType.floatArg()).executes(ctx -> {
								com.mzcod.tacticalmovement.client.animation.FpStanceAnim.diveReach = FloatArgumentType.getFloat(ctx, "reach");
								com.mzcod.tacticalmovement.client.animation.FpStanceAnim.diveLift = FloatArgumentType.getFloat(ctx, "lift");
								com.mzcod.tacticalmovement.client.animation.FpStanceAnim.diveImpact = FloatArgumentType.getFloat(ctx, "impact");
								send(ctx, "1p dive: reach/lift/impact set");
								return 1;
							})))))
				.then(ClientCommands.literal("fpcrouch")
					.then(ClientCommands.argument("x", FloatArgumentType.floatArg())
						.then(ClientCommands.argument("y", FloatArgumentType.floatArg())
							.then(ClientCommands.argument("z", FloatArgumentType.floatArg())
								.then(ClientCommands.argument("pitch", FloatArgumentType.floatArg())
									.then(ClientCommands.argument("yaw", FloatArgumentType.floatArg())
										.then(ClientCommands.argument("roll", FloatArgumentType.floatArg()).executes(ctx -> {
											com.mzcod.tacticalmovement.client.animation.FpStanceAnim.crouchX = FloatArgumentType.getFloat(ctx, "x");
											com.mzcod.tacticalmovement.client.animation.FpStanceAnim.crouchY = FloatArgumentType.getFloat(ctx, "y");
											com.mzcod.tacticalmovement.client.animation.FpStanceAnim.crouchZ = FloatArgumentType.getFloat(ctx, "z");
											com.mzcod.tacticalmovement.client.animation.FpStanceAnim.crouchPitch = FloatArgumentType.getFloat(ctx, "pitch");
											com.mzcod.tacticalmovement.client.animation.FpStanceAnim.crouchYaw = FloatArgumentType.getFloat(ctx, "yaw");
											com.mzcod.tacticalmovement.client.animation.FpStanceAnim.crouchRoll = FloatArgumentType.getFloat(ctx, "roll");
											send(ctx, "1p crouch sword arm offsets set (x is toward the centre)");
											return 1;
										}))))))))
				.then(ClientCommands.literal("stand")
					.executes(ctx -> {
						send(ctx, com.mzcod.tacticalmovement.client.debug.TacticalStandingDebug.dump());
						return 1;
					})
					.then(ClientCommands.argument("name", StringArgumentType.word())
						.then(ClientCommands.argument("value", FloatArgumentType.floatArg()).executes(ctx -> {
							String n = StringArgumentType.getString(ctx, "name");
							var p = com.mzcod.tacticalmovement.client.debug.TacticalStandingDebug.ALL.get(n);
							if (p == null) {
								send(ctx, "unknown standing value '" + n + "' (run /tacticaledbg stand to list)");
								return 0;
							}
							p.v = FloatArgumentType.getFloat(ctx, "value");
							send(ctx, "standing " + n + " = " + p.v);
							return 1;
						}))))
				.then(ClientCommands.literal("standon").then(ClientCommands.argument("on", com.mojang.brigadier.arguments.BoolArgumentType.bool()).executes(ctx -> {
					com.mzcod.tacticalmovement.client.debug.TacticalStandingDebug.enabled = com.mojang.brigadier.arguments.BoolArgumentType.getBool(ctx, "on");
					send(ctx, "custom standing animations = " + com.mzcod.tacticalmovement.client.debug.TacticalStandingDebug.enabled);
					return 1;
				})))
				.then(ClientCommands.literal("standreset").executes(ctx -> {
					com.mzcod.tacticalmovement.client.debug.TacticalStandingDebug.reset();
					send(ctx, "standing animation values reset");
					return 1;
				}))
				.then(ClientCommands.literal("cdump").executes(TacticalMovementClient::cmdCrouchDump))
				.then(ClientCommands.literal("creset").executes(TacticalMovementClient::cmdCrouchReset))
				.then(ClientCommands.literal("cspeed").then(ClientCommands.argument("rate", FloatArgumentType.floatArg(0.02F, 1.0F)).executes(TacticalMovementClient::cmdCrouchSpeed)))
				.then(ClientCommands.literal("cwalk")
					.then(ClientCommands.argument("legSwing", FloatArgumentType.floatArg())
						.then(ClientCommands.argument("armSway", FloatArgumentType.floatArg())
							.then(ClientCommands.argument("speed", FloatArgumentType.floatArg()).executes(TacticalMovementClient::cmdCrouchWalk)))))
				.then(ClientCommands.literal("cset")
					.then(ClientCommands.argument("part", StringArgumentType.word())
						.then(ClientCommands.argument("x", FloatArgumentType.floatArg())
							.then(ClientCommands.argument("y", FloatArgumentType.floatArg())
								.then(ClientCommands.argument("z", FloatArgumentType.floatArg())
									.then(ClientCommands.argument("xr", FloatArgumentType.floatArg())
										.then(ClientCommands.argument("yr", FloatArgumentType.floatArg())
											.then(ClientCommands.argument("zr", FloatArgumentType.floatArg()).executes(TacticalMovementClient::cmdCrouchSet)))))))))
				.then(ClientCommands.literal("fpwalk")
					.executes(TacticalMovementClient::cmdFpSwordDump)
					.then(ClientCommands.argument("roll", FloatArgumentType.floatArg())
						.then(ClientCommands.argument("reach", FloatArgumentType.floatArg())
							.then(ClientCommands.argument("crawl", FloatArgumentType.floatArg()).executes(TacticalMovementClient::cmdFpWalk)))))
				.then(ClientCommands.literal("custombob")
					.executes(TacticalMovementClient::cmdFpSwordDump)
					.then(ClientCommands.literal("on").executes(ctx -> cmdCustomBob(ctx, true)))
					.then(ClientCommands.literal("off").executes(ctx -> cmdCustomBob(ctx, false))))
				.then(ClientCommands.literal("fpsway")
					.executes(TacticalMovementClient::cmdFpSwordDump)
					.then(ClientCommands.argument("amp", FloatArgumentType.floatArg())
						.then(ClientCommands.argument("rate", FloatArgumentType.floatArg()).executes(TacticalMovementClient::cmdFpSway)
							.then(ClientCommands.argument("camera", FloatArgumentType.floatArg()).executes(TacticalMovementClient::cmdFpSway)))))
				.then(ClientCommands.literal("fpslash")
					.executes(TacticalMovementClient::cmdFpSwordDump)
					.then(ClientCommands.argument("x", FloatArgumentType.floatArg())
						.then(ClientCommands.argument("yaw", FloatArgumentType.floatArg())
							.then(ClientCommands.argument("roll", FloatArgumentType.floatArg())
								.then(ClientCommands.argument("forward", FloatArgumentType.floatArg()).executes(TacticalMovementClient::cmdFpSlash)
									.then(ClientCommands.argument("lift", FloatArgumentType.floatArg()).executes(TacticalMovementClient::cmdFpSlash)))))))
				.then(ClientCommands.literal("fparm")
					.executes(TacticalMovementClient::cmdFpSwordDump)
					.then(ClientCommands.argument("x", FloatArgumentType.floatArg())
						.then(ClientCommands.argument("y", FloatArgumentType.floatArg())
							.then(ClientCommands.argument("z", FloatArgumentType.floatArg())
								.then(ClientCommands.argument("xRot", FloatArgumentType.floatArg())
									.then(ClientCommands.argument("yRot", FloatArgumentType.floatArg())
										.then(ClientCommands.argument("zRot", FloatArgumentType.floatArg()).executes(TacticalMovementClient::cmdFpArm))))))))
				.then(ClientCommands.literal("fpsword")
					.executes(TacticalMovementClient::cmdFpSwordDump)
					.then(ClientCommands.argument("x", FloatArgumentType.floatArg())
						.then(ClientCommands.argument("y", FloatArgumentType.floatArg())
							.then(ClientCommands.argument("z", FloatArgumentType.floatArg())
								.then(ClientCommands.argument("yaw", FloatArgumentType.floatArg())
									.then(ClientCommands.argument("pitch", FloatArgumentType.floatArg())
										.then(ClientCommands.argument("roll", FloatArgumentType.floatArg())
											.then(ClientCommands.argument("slide", FloatArgumentType.floatArg()).executes(TacticalMovementClient::cmdFpSword)))))))))
				.then(ClientCommands.literal("swordspeed").then(ClientCommands.argument("factor", FloatArgumentType.floatArg(0.01F, 1.0F)).executes(TacticalMovementClient::cmdSwordSpeed)))
				.then(ClientCommands.literal("swordarm")
					.executes(TacticalMovementClient::cmdSwordSwingDump)
					.then(ClientCommands.argument("x", FloatArgumentType.floatArg())
						.then(ClientCommands.argument("y", FloatArgumentType.floatArg())
							.then(ClientCommands.argument("z", FloatArgumentType.floatArg()).executes(TacticalMovementClient::cmdSwordArm)))))
				.then(ClientCommands.literal("standingswordthrust").then(ClientCommands.argument("rad", FloatArgumentType.floatArg()).executes(TacticalMovementClient::cmdStandingSwordThrust)))
			.then(ClientCommands.literal("swordhold")
				.executes(TacticalMovementClient::cmdSwordHoldDump)
				.then(ClientCommands.argument("x", FloatArgumentType.floatArg())
					.then(ClientCommands.argument("y", FloatArgumentType.floatArg())
						.then(ClientCommands.argument("z", FloatArgumentType.floatArg())
							.then(ClientCommands.argument("xRot", FloatArgumentType.floatArg())
								.then(ClientCommands.argument("yRot", FloatArgumentType.floatArg())
									.then(ClientCommands.argument("zRot", FloatArgumentType.floatArg()).executes(TacticalMovementClient::cmdSwordHold))))))))
				.then(ClientCommands.literal("pronespeed").then(ClientCommands.argument("rate", FloatArgumentType.floatArg()).executes(TacticalMovementClient::cmdProneSpeed)))
			.then(ClientCommands.literal("getupspeed").then(ClientCommands.argument("rate", FloatArgumentType.floatArg()).executes(TacticalMovementClient::cmdGetUpSpeed)))
				.then(ClientCommands.literal("crouch").then(ClientCommands.argument("amount", FloatArgumentType.floatArg()).executes(TacticalMovementClient::cmdCrouch)))
			.then(ClientCommands.literal("getup").then(ClientCommands.argument("amount", FloatArgumentType.floatArg()).executes(TacticalMovementClient::cmdGetUp)))
			.then(ClientCommands.literal("getuparm").then(ClientCommands.argument("rad", FloatArgumentType.floatArg()).executes(TacticalMovementClient::cmdGetUpArm)))
			.then(ClientCommands.literal("getuparmin").then(ClientCommands.argument("rad", FloatArgumentType.floatArg()).executes(TacticalMovementClient::cmdGetUpArmIn)))
			.then(ClientCommands.literal("getupleglift").then(ClientCommands.argument("rad", FloatArgumentType.floatArg()).executes(TacticalMovementClient::cmdGetUpLeg)))
			.then(ClientCommands.literal("getupbody").then(ClientCommands.argument("units", FloatArgumentType.floatArg()).executes(TacticalMovementClient::cmdGetUpBody)))
				.then(ClientCommands.literal("set")
					.then(ClientCommands.argument("part", StringArgumentType.word())
						.then(ClientCommands.argument("x", FloatArgumentType.floatArg())
							.then(ClientCommands.argument("y", FloatArgumentType.floatArg())
								.then(ClientCommands.argument("z", FloatArgumentType.floatArg())
									.then(ClientCommands.argument("xr", FloatArgumentType.floatArg())
										.then(ClientCommands.argument("yr", FloatArgumentType.floatArg())
											.then(ClientCommands.argument("zr", FloatArgumentType.floatArg())
												.executes(TacticalMovementClient::cmdSet)))))))))
				.then(ClientCommands.literal("anim").then(ClientCommands.literal("on").executes(TacticalMovementClient::cmdAnimOn)).then(ClientCommands.literal("off").executes(TacticalMovementClient::cmdAnimOff)).then(ClientCommands.literal("idle").executes(TacticalMovementClient::cmdAnimIdle)).then(ClientCommands.literal("none").executes(TacticalMovementClient::cmdAnimNone))).then(ClientCommands.literal("animspeed").then(ClientCommands.argument("value", FloatArgumentType.floatArg()).executes(TacticalMovementClient::cmdAnimSpeed))).then(ClientCommands.literal("animdump").executes(TacticalMovementClient::cmdAnimDump)).then(ClientCommands.literal("animset").then(ClientCommands.argument("part", StringArgumentType.word()).then(ClientCommands.argument("axis", IntegerArgumentType.integer(0, 2)).then(ClientCommands.argument("amp", FloatArgumentType.floatArg()).then(ClientCommands.argument("phase", FloatArgumentType.floatArg()).executes(TacticalMovementClient::cmdAnimSet))))))
				.then(ClientCommands.literal("crawl").then(ClientCommands.literal("preset").executes(TacticalMovementClient::cmdCrawlPreset)).then(ClientCommands.literal("none").executes(TacticalMovementClient::cmdCrawlNone)))
				.then(ClientCommands.literal("crawlspeed").then(ClientCommands.argument("value", FloatArgumentType.floatArg()).executes(TacticalMovementClient::cmdCrawlSpeed)))
				.then(ClientCommands.literal("crawldump").executes(TacticalMovementClient::cmdCrawlDump))
				.then(ClientCommands.literal("pronedump").executes(TacticalMovementClient::cmdProneDump))
				.then(ClientCommands.literal("jumpdump").executes(TacticalMovementClient::cmdJumpDump))
				.then(ClientCommands.literal("crawlset").then(ClientCommands.argument("part", StringArgumentType.word()).then(ClientCommands.argument("axis", IntegerArgumentType.integer(0, 2)).then(ClientCommands.argument("amp", FloatArgumentType.floatArg()).then(ClientCommands.argument("phase", FloatArgumentType.floatArg()).executes(TacticalMovementClient::cmdCrawlSet))))))
				// ---- Custom poses (the old /tacticaldb /tdb, merged in here): the CustomPoses overlay on your own player ----
				// p [name]: hold the pose; a [name]: play its animation; stop: cancel; tune [part <x> <y> <z>]: dump or live-edit
				.then(ClientCommands.literal("p").executes(ctx -> poseCmd(ctx, "shock", false))
					.then(ClientCommands.argument("name", StringArgumentType.word())
						.executes(ctx -> poseCmd(ctx, StringArgumentType.getString(ctx, "name"), false))))
				.then(ClientCommands.literal("a").executes(ctx -> poseCmd(ctx, "shock", true))
					.then(ClientCommands.argument("name", StringArgumentType.word())
						.executes(ctx -> poseCmd(ctx, StringArgumentType.getString(ctx, "name"), true))))
				.then(ClientCommands.literal("stop").executes(ctx -> {
					boolean was = com.mzcod.tacticalmovement.client.animation.CustomPoses.stop(ctx.getSource().getPlayer().getId());
					poseMsg(ctx, was ? "Back to normal." : "No pose is on.");
					return 1;
				}))
				.then(ClientCommands.literal("tune").executes(ctx -> {
					var sb = new StringBuilder("shock pose:");
					com.mzcod.tacticalmovement.client.animation.CustomPoses.SHOCK.forEach((k, v) ->
						sb.append(' ').append(k).append('=').append(v[0]).append(',').append(v[1]).append(',').append(v[2]));
					poseMsg(ctx, sb.toString());
					return 1;
				})
					.then(ClientCommands.argument("part", StringArgumentType.word())
						.then(ClientCommands.argument("x", FloatArgumentType.floatArg())
							.then(ClientCommands.argument("y", FloatArgumentType.floatArg())
								.then(ClientCommands.argument("z", FloatArgumentType.floatArg()).executes(ctx -> {
									String part = StringArgumentType.getString(ctx, "part");
									float[] v = com.mzcod.tacticalmovement.client.animation.CustomPoses.SHOCK.get(part);
									if (v == null) {
										poseMsg(ctx, "Parts: " + String.join(", ", com.mzcod.tacticalmovement.client.animation.CustomPoses.SHOCK.keySet()));
										return 0;
									}
									v[0] = FloatArgumentType.getFloat(ctx, "x");
									v[1] = FloatArgumentType.getFloat(ctx, "y");
									v[2] = FloatArgumentType.getFloat(ctx, "z");
									poseMsg(ctx, part + " = " + v[0] + ", " + v[1] + ", " + v[2]);
									return 1;
								}))))))
				.executes(context -> {
					send(context, "subcommands: on | off | prone | copy | reset | dump | headcam on|off | headpitch <f> | headoffset <deg> | swordamp <rad> | swordlift <rad> | standingswordamp <rad> | standingswordthrust <rad> | swordhold x y z xRot yRot zRot | pronespeed <rate> | getupspeed <rate> | crouch <amount> | getup <amount> | getuparm <rad> | getuparmin <rad> | getupleglift <rad> | getupbody <units> | anim on|off|idle|none | animspeed <v> | animdump | animset <part> <axis> <amp> <phase> | crawl preset|none | crawlspeed <v> | crawldump | crawlset <part> <axis> <amp> <phase> | set <part> x y z xRot yRot zRot | p [name] | a [name] | stop | tune [part <x> <y> <z>]");
					return 1;
				})
		)
		);
	}
	private static int cmdOn(CommandContext<FabricClientCommandSource> ctx) {
		TacticalPoseDebug.enabled = true;
		TacticalPoseDebug.copyVanilla(); // start from the normal standing pose, then sculpt
		send(ctx, "POSE EDITOR ON - sculpt with: /tacticaledbg set <part> x y z xRot yRot zRot (parts: "
				+ String.join(" ", TacticalPoseDebug.PARTS) + ")");
		return 1;
	}

	private static int cmdOff(CommandContext<FabricClientCommandSource> ctx) {
		TacticalPoseDebug.enabled = false;
		TacticalAnimations.reapplyEnabled = true;
		send(ctx, "POSE EDITOR OFF - normal play (holding C still uses the tuned prone pose; standing reverts to vanilla)");
		return 1;
	}
	
	private static int cmdProne(CommandContext<FabricClientCommandSource> ctx) {
		TacticalPoseDebug.enabled = true;
		TacticalPoseDebug.prone();
		send(ctx, "applied the tuned prone baseline (head follows the camera). Fine-tune any part: /tacticaledbg set <part> x y z xRot yRot zRot");
		return 1;
	}
	
	private static int cmdHeadcamOn(CommandContext<FabricClientCommandSource> ctx) {
		TacticalPoseDebug.headFollowsCamera = true;
		send(ctx, "head rotation now FOLLOWS the camera (billboard)");
		return 1;
	}
	
	private static int cmdHeadcamOff(CommandContext<FabricClientCommandSource> ctx) {
		TacticalPoseDebug.headFollowsCamera = false;
		send(ctx, "head rotation now uses the sculpted pose");
		return 1;
	}

	private static int cmdHeadPitch(CommandContext<FabricClientCommandSource> ctx) {
		float f = FloatArgumentType.getFloat(ctx, "factor");
		TacticalPoseDebug.headPitchFactor = f;
		send(ctx, "prone head camera-PITCH factor = " + f
			+ "  (1 = full up/down tracking, 0 = off, -1 = inverted) -- enter prone and look up/down to test");
		return 1;
	}

	private static int cmdHeadOffset(CommandContext<FabricClientCommandSource> ctx) {
		float deg = FloatArgumentType.getFloat(ctx, "deg");
		TacticalPoseDebug.headPitchOffset = deg;
		send(ctx, "prone head RESTING pitch offset = " + deg + " deg (positive lowers the head, negative raises it;"
			+ " default 35) -- independent of the headpitch factor");
		return 1;
	}

	private static int cmdSwordAmp(CommandContext<FabricClientCommandSource> ctx) {
		float rad = FloatArgumentType.getFloat(ctx, "rad");
		TacticalPoseDebug.proneSwordSwingAmp = rad;
		send(ctx, "prone SWORD swing arc = " + rad + " rad (total sweep = 2x = "
			+ (2.0F * rad) + " rad; default 0.5) -- enter prone, hold a sword, and attack to test");
		return 1;
	}

	private static int cmdSwordLift(CommandContext<FabricClientCommandSource> ctx) {
		float rad = FloatArgumentType.getFloat(ctx, "rad");
		TacticalPoseDebug.proneSwordSwingLift = rad;
		send(ctx, "prone SWORD swing mid-lift = " + rad + " rad (0 = flat sweep, negative = invert; default 1.0)");
		return 1;
	}

	private static int cmdStandingSwordAmp(CommandContext<FabricClientCommandSource> ctx) {
		float rad = FloatArgumentType.getFloat(ctx, "rad");
		TacticalPoseDebug.standingSwordSwingAmp = rad;
		send(ctx, "standing SWORD swing arc = " + rad + " rad (total sweep = 2x = "
			+ (2.0F * rad) + " rad; default 0.5) -- hold a sword and attack while standing to test");
		return 1;
	}

	private static int cmdSwordTwist(CommandContext<FabricClientCommandSource> ctx) {
		TacticalPoseDebug.standingSwordTwist = FloatArgumentType.getFloat(ctx, "rad");
		return cmdSwordSwingDump(ctx);
	}

	// ---- Tactical crouch debug ----

	private static int cmdCrouchStance(CommandContext<FabricClientCommandSource> ctx) {
		var player = ctx.getSource().getPlayer();
		if (player instanceof MovementStateAccess state) {
			toggleCrouch(state);
			send(ctx, "toggled tactical crouch (was " + state.tacticalMovement$getStance() + ")");
		}
		return 1;
	}

	private static int cmdCrouchDump(CommandContext<FabricClientCommandSource> ctx) {
		for (String line : TacticalCrouchDebug.dump().split("\n")) {
			send(ctx, line);
		}
		return 1;
	}

	private static int cmdCrouchReset(CommandContext<FabricClientCommandSource> ctx) {
		TacticalCrouchDebug.reset();
		send(ctx, "crouch pose reset to the baked defaults");
		return 1;
	}

	private static int cmdCrouchSpeed(CommandContext<FabricClientCommandSource> ctx) {
		TacticalCrouchDebug.blendRate = FloatArgumentType.getFloat(ctx, "rate");
		send(ctx, "crouch blend rate = " + TacticalCrouchDebug.blendRate + " (higher = faster crouch down/up)");
		return 1;
	}

	private static int cmdCrouchWalk(CommandContext<FabricClientCommandSource> ctx) {
		TacticalCrouchDebug.legSwing = FloatArgumentType.getFloat(ctx, "legSwing");
		TacticalCrouchDebug.armSway = FloatArgumentType.getFloat(ctx, "armSway");
		TacticalCrouchDebug.walkSpeed = FloatArgumentType.getFloat(ctx, "speed");
		send(ctx, "crouch walk: legSwing=" + TacticalCrouchDebug.legSwing + " armSway=" + TacticalCrouchDebug.armSway
			+ " speed=" + TacticalCrouchDebug.walkSpeed);
		return 1;
	}

	private static int cmdCrouchSet(CommandContext<FabricClientCommandSource> ctx) {
		int i = TacticalPoseDebug.findPart(StringArgumentType.getString(ctx, "part"));
		if (i < 0) {
			ctx.getSource().sendError(Component.literal("unknown part, use: " + String.join(" ", TacticalPoseDebug.PARTS)));
			return 0;
		}
		float[] pose = TacticalCrouchDebug.pose[i];
		pose[0] = FloatArgumentType.getFloat(ctx, "x");
		pose[1] = FloatArgumentType.getFloat(ctx, "y");
		pose[2] = FloatArgumentType.getFloat(ctx, "z");
		pose[3] = FloatArgumentType.getFloat(ctx, "xr");
		pose[4] = FloatArgumentType.getFloat(ctx, "yr");
		pose[5] = FloatArgumentType.getFloat(ctx, "zr");
		send(ctx, "crouch " + TacticalPoseDebug.PARTS[i] + " -> " + TacticalPoseDebug.describe(pose));
		return 1;
	}

	private static int cmdFpWalk(CommandContext<FabricClientCommandSource> ctx) {
		TacticalPoseDebug.fpWalkRoll = FloatArgumentType.getFloat(ctx, "roll");
		TacticalPoseDebug.fpWalkReach = FloatArgumentType.getFloat(ctx, "reach");
		TacticalPoseDebug.fpCrawlMult = FloatArgumentType.getFloat(ctx, "crawl");
		return cmdFpSwordDump(ctx);
	}

	private static int cmdCustomBob(CommandContext<FabricClientCommandSource> ctx, boolean on) {
		TacticalPoseDebug.customBob = on;
		send(ctx, "custom bob = " + (on ? "ON (custom hand sway + camera bob for every item)" : "OFF (vanilla bobbing)"));
		return 1;
	}

	private static int cmdFpSway(CommandContext<FabricClientCommandSource> ctx) {
		TacticalPoseDebug.fpSwayAmp = FloatArgumentType.getFloat(ctx, "amp");
		TacticalPoseDebug.fpSwayRate = FloatArgumentType.getFloat(ctx, "rate");
		try {
			TacticalPoseDebug.fpCameraBobAmp = FloatArgumentType.getFloat(ctx, "camera");
		} catch (IllegalArgumentException ignored) {
			// camera amount is optional
		}
		return cmdFpSwordDump(ctx);
	}

	private static int cmdFpSlash(CommandContext<FabricClientCommandSource> ctx) {
		TacticalPoseDebug.fpSlashX = FloatArgumentType.getFloat(ctx, "x");
		TacticalPoseDebug.fpSlashYaw = FloatArgumentType.getFloat(ctx, "yaw");
		TacticalPoseDebug.fpSlashRoll = FloatArgumentType.getFloat(ctx, "roll");
		TacticalPoseDebug.fpSlashForward = FloatArgumentType.getFloat(ctx, "forward");
		try {
			TacticalPoseDebug.fpSlashLift = FloatArgumentType.getFloat(ctx, "lift");
		} catch (IllegalArgumentException ignored) {
			// lift is optional
		}
		return cmdFpSwordDump(ctx);
	}

	private static int cmdFpArm(CommandContext<FabricClientCommandSource> ctx) {
		TacticalPoseDebug.fpArmX = FloatArgumentType.getFloat(ctx, "x");
		TacticalPoseDebug.fpArmY = FloatArgumentType.getFloat(ctx, "y");
		TacticalPoseDebug.fpArmZ = FloatArgumentType.getFloat(ctx, "z");
		TacticalPoseDebug.fpArmXR = FloatArgumentType.getFloat(ctx, "xRot");
		TacticalPoseDebug.fpArmYR = FloatArgumentType.getFloat(ctx, "yRot");
		TacticalPoseDebug.fpArmZR = FloatArgumentType.getFloat(ctx, "zRot");
		return cmdFpSwordDump(ctx);
	}

	private static int cmdFpSword(CommandContext<FabricClientCommandSource> ctx) {
		TacticalPoseDebug.fpSwordX = FloatArgumentType.getFloat(ctx, "x");
		TacticalPoseDebug.fpSwordY = FloatArgumentType.getFloat(ctx, "y");
		TacticalPoseDebug.fpSwordZ = FloatArgumentType.getFloat(ctx, "z");
		TacticalPoseDebug.fpSwordYaw = FloatArgumentType.getFloat(ctx, "yaw");
		TacticalPoseDebug.fpSwordPitch = FloatArgumentType.getFloat(ctx, "pitch");
		TacticalPoseDebug.fpSwordRoll = FloatArgumentType.getFloat(ctx, "roll");
		TacticalPoseDebug.fpSwordSlide = FloatArgumentType.getFloat(ctx, "slide");
		return cmdFpSwordDump(ctx);
	}

	private static int cmdFpSwordDump(CommandContext<FabricClientCommandSource> ctx) {
		send(ctx, "first-person arm offset xyz=" + TacticalPoseDebug.fpArmX + ", " + TacticalPoseDebug.fpArmY + ", "
			+ TacticalPoseDebug.fpArmZ + " rot(x,y,z deg)=" + TacticalPoseDebug.fpArmXR + ", "
			+ TacticalPoseDebug.fpArmYR + ", " + TacticalPoseDebug.fpArmZR + " | slash x=" + TacticalPoseDebug.fpSlashX
			+ " yaw=" + TacticalPoseDebug.fpSlashYaw + " roll=" + TacticalPoseDebug.fpSlashRoll
			+ " forward=" + TacticalPoseDebug.fpSlashForward + " lift=" + TacticalPoseDebug.fpSlashLift + " | walk roll=" + TacticalPoseDebug.fpWalkRoll + " reach=" + TacticalPoseDebug.fpWalkReach
			+ " crawl=" + TacticalPoseDebug.fpCrawlMult + " | custombob=" + (TacticalPoseDebug.customBob ? "on" : "off") + " sway amp=" + TacticalPoseDebug.fpSwayAmp
			+ " rate=" + TacticalPoseDebug.fpSwayRate + " camera=" + TacticalPoseDebug.fpCameraBobAmp + " | sword pos(x,y,z)=" + TacticalPoseDebug.fpSwordX + ", " + TacticalPoseDebug.fpSwordY + ", " + TacticalPoseDebug.fpSwordZ
			+ " yaw=" + TacticalPoseDebug.fpSwordYaw + " pitch=" + TacticalPoseDebug.fpSwordPitch
			+ " roll=" + TacticalPoseDebug.fpSwordRoll + " slide=" + TacticalPoseDebug.fpSwordSlide);
		return 1;
	}

	private static int cmdSwordSpeed(CommandContext<FabricClientCommandSource> ctx) {
		float f = FloatArgumentType.getFloat(ctx, "factor");
		TacticalPoseDebug.swordSwingSpeed = f;
		send(ctx, "sword swing speed = " + f + " (1 = normal, 0.2 = 5x slower)");
		return 1;
	}

	private static int cmdSwordArm(CommandContext<FabricClientCommandSource> ctx) {
		TacticalPoseDebug.standingSwordArmX = FloatArgumentType.getFloat(ctx, "x");
		TacticalPoseDebug.standingSwordArmY = FloatArgumentType.getFloat(ctx, "y");
		TacticalPoseDebug.standingSwordArmZ = FloatArgumentType.getFloat(ctx, "z");
		return cmdSwordSwingDump(ctx);
	}

	private static int cmdSwordSwingDump(CommandContext<FabricClientCommandSource> ctx) {
		send(ctx, "standing sword swing: amp=" + TacticalPoseDebug.standingSwordSwingAmp
			+ " thrust=" + TacticalPoseDebug.standingSwordSwingThrust
			+ " twist=" + TacticalPoseDebug.standingSwordTwist
			+ " armExtra(x,y,z)=" + TacticalPoseDebug.standingSwordArmX + ", "
			+ TacticalPoseDebug.standingSwordArmY + ", " + TacticalPoseDebug.standingSwordArmZ);
		return 1;
	}

	private static int cmdStandingSwordThrust(CommandContext<FabricClientCommandSource> ctx) {
		float rad = FloatArgumentType.getFloat(ctx, "rad");
		TacticalPoseDebug.standingSwordSwingThrust = rad;
		send(ctx, "standing SWORD swing mid-thrust = " + rad + " rad (0 = flat sweep, negative = invert; default 0.2)");
		return 1;
	}

	private static int cmdSwordHold(CommandContext<FabricClientCommandSource> ctx) {
		float x = FloatArgumentType.getFloat(ctx, "x");
		float y = FloatArgumentType.getFloat(ctx, "y");
		float z = FloatArgumentType.getFloat(ctx, "z");
		float xr = FloatArgumentType.getFloat(ctx, "xRot");
		float yr = FloatArgumentType.getFloat(ctx, "yRot");
		float zr = FloatArgumentType.getFloat(ctx, "zRot");
		TacticalPoseDebug.swordHoldX = x;
		TacticalPoseDebug.swordHoldY = y;
		TacticalPoseDebug.swordHoldZ = z;
		TacticalPoseDebug.swordHoldXR = xr;
		TacticalPoseDebug.swordHoldYR = yr;
		TacticalPoseDebug.swordHoldZR = zr;
		send(ctx, "sword hold = x=" + x + " y=" + y + " z=" + z + " | xRot=" + xr + " yRot=" + yr + " zRot=" + zr
			+ " (deg) -- nudges the handle relative to the arm; 0 0 0 0 0 0 = vanilla. Look from the side/front.");
		return 1;
	}

	// Read back the current sword-hold offset (no args: /tacticaledbg swordhold).
	private static int cmdSwordHoldDump(CommandContext<FabricClientCommandSource> ctx) {
		send(ctx, "sword hold (current) = x=" + TacticalPoseDebug.swordHoldX
			+ " y=" + TacticalPoseDebug.swordHoldY + " z=" + TacticalPoseDebug.swordHoldZ
			+ " | xRot=" + TacticalPoseDebug.swordHoldXR + " yRot=" + TacticalPoseDebug.swordHoldYR
			+ " zRot=" + TacticalPoseDebug.swordHoldZR + " (deg) -- 0 0 0 0 0 0 = vanilla");
		return 1;
	}

	private static int cmdProneSpeed(CommandContext<FabricClientCommandSource> ctx) {
		float rate = FloatArgumentType.getFloat(ctx, "rate");
		TacticalPoseDebug.proneBlendRate = rate;
		send(ctx, "prone DROP-IN speed (ease rate) = " + rate
			+ "  (higher = faster drop-in; default 0.30 ~0.5s, 0.14 ~1.5s) -- hold C to feel it. Get-up uses getupspeed.");
		return 1;
	}

	private static int cmdGetUpSpeed(CommandContext<FabricClientCommandSource> ctx) {
		float rate = FloatArgumentType.getFloat(ctx, "rate");
		TacticalPoseDebug.proneGetUpRate = rate;
		send(ctx, "prone GET-UP speed (ease rate) = " + rate
			+ "  (higher = faster rise; default 0.24 = 0.8x the drop) -- exit prone to feel it. Drop-in uses pronespeed.");
		return 1;
	}

	private static int cmdCrouch(CommandContext<FabricClientCommandSource> ctx) {
		float amount = FloatArgumentType.getFloat(ctx, "amount");
		TacticalPoseDebug.crouchAmount = amount;
		send(ctx, "prone transition CROUCH amount = " + amount
			+ "  (0 = off / straight line, 1 = full crouch; default 0.5) -- hold/release C to feel the crouch");
		return 1;
	}

	private static int cmdGetUp(CommandContext<FabricClientCommandSource> ctx) {
		float amount = FloatArgumentType.getFloat(ctx, "amount");
		TacticalPoseDebug.getUpAmount = amount;
		send(ctx, "GET-UP (pull up with arms + stand on one leg) amount = " + amount
			+ "  (0 = off, 1 = full; default 1.0) -- exit prone to feel it. "
			+ "arm bring-in=" + TacticalPoseDebug.getUpArmIn + " rad, arm push=" + TacticalPoseDebug.getUpArmPush + " rad, standing-leg lift=" + TacticalPoseDebug.getUpLegLift + " rad, body rise=" + TacticalPoseDebug.getUpBodyRise
			+ " (tune each: getuparmin / getuparm / getupleglift / getupbody; negative flips a channel)");
		return 1;
	}

	private static int cmdGetUpArm(CommandContext<FabricClientCommandSource> ctx) {
		float rad = FloatArgumentType.getFloat(ctx, "rad");
		TacticalPoseDebug.getUpArmPush = rad;
		send(ctx, "get-up ARM push-up = " + rad + " rad (both arms raise; negative = flip) -- exit prone to feel it");
		return 1;
	}

	private static int cmdGetUpArmIn(CommandContext<FabricClientCommandSource> ctx) {
		float rad = FloatArgumentType.getFloat(ctx, "rad");
		TacticalPoseDebug.getUpArmIn = rad;
		send(ctx, "get-up ARM bring-in (fold the arms IN from the sides / away from the swim look) = " + rad
			+ " rad (0 = arms stay splayed; higher = more folded under the body; negative = flip) -- exit prone to feel it");
		return 1;
	}

	private static int cmdGetUpLeg(CommandContext<FabricClientCommandSource> ctx) {
		float rad = FloatArgumentType.getFloat(ctx, "rad");
		TacticalPoseDebug.getUpLegLift = rad;
		send(ctx, "get-up STANDING-LEG lift = " + rad + " rad (right leg bends up = stand on one leg; negative = flip) -- exit prone to feel it");
		return 1;
	}

	private static int cmdGetUpBody(CommandContext<FabricClientCommandSource> ctx) {
		float units = FloatArgumentType.getFloat(ctx, "units");
		TacticalPoseDebug.getUpBodyRise = units;
		send(ctx, "get-up BODY rise = " + units + " units (extra hip lift; negative = dip) -- exit prone to feel it");
		return 1;
	}

	private static int cmdCopy(CommandContext<FabricClientCommandSource> ctx) {
		TacticalPoseDebug.copyVanilla();
		send(ctx, "copied the current vanilla pose into the editor");
		return 1;
	}

	private static int cmdReset(CommandContext<FabricClientCommandSource> ctx) {
		TacticalPoseDebug.reset();
		send(ctx, "all parts zeroed");
		return 1;
	}

	private static int cmdDump(CommandContext<FabricClientCommandSource> ctx) {
		for (String line : TacticalPoseDebug.dump().split("\n")) {
			send(ctx, line);
		}
		return 1;
	}

	private static int cmdSet(CommandContext<FabricClientCommandSource> ctx) {
		int i = TacticalPoseDebug.findPart(StringArgumentType.getString(ctx, "part"));
		if (i < 0) {
			ctx.getSource().sendError(Component.literal("unknown part, use: " + String.join(" ", TacticalPoseDebug.PARTS)));
			return 0;
		}
		TacticalPoseDebug.pose[i][0] = FloatArgumentType.getFloat(ctx, "x");
		TacticalPoseDebug.pose[i][1] = FloatArgumentType.getFloat(ctx, "y");
		TacticalPoseDebug.pose[i][2] = FloatArgumentType.getFloat(ctx, "z");
		TacticalPoseDebug.pose[i][3] = FloatArgumentType.getFloat(ctx, "xr");
		TacticalPoseDebug.pose[i][4] = FloatArgumentType.getFloat(ctx, "yr");
		TacticalPoseDebug.pose[i][5] = FloatArgumentType.getFloat(ctx, "zr");
		send(ctx, TacticalPoseDebug.PARTS[i] + " -> " + TacticalPoseDebug.describe(TacticalPoseDebug.pose[i]));
		return 1;
	}

	private static int poseCmd(CommandContext<FabricClientCommandSource> ctx, String name, boolean anim) {
		int id = ctx.getSource().getPlayer().getId();
		boolean ok = anim ? com.mzcod.tacticalmovement.client.animation.CustomPoses.animate(id, name)
			: com.mzcod.tacticalmovement.client.animation.CustomPoses.pose(id, name);
		poseMsg(ctx, !ok ? "Unknown " + (anim ? "animation" : "pose") + " '" + name + "'. Available: shock"
			: anim ? "Playing '" + name + "'." : "Pose '" + name + "' on (F5 to see it). /tacticaledbg a to get up, /tacticaledbg stop to cancel.");
		return ok ? 1 : 0;
	}

	private static void poseMsg(CommandContext<FabricClientCommandSource> ctx, String message) {
		send(ctx, message);
	}

	/** /tacticaledbg joints|human: force joined limbs (joints) or the human profile for everyone, no one, or null = the
	 * per-player rule (figure players only). */
	private static int forceBody(CommandContext<FabricClientCommandSource> ctx, boolean joints, Boolean force, String message) {
		if (joints) {
			com.mzcod.tacticalmovement.client.cosmetics.physics.Figure.forceJoints = force;
		} else {
			com.mzcod.tacticalmovement.client.cosmetics.physics.Figure.forceHuman = force;
		}
		com.mzcod.tacticalmovement.client.cosmetics.physics.GarmentPhysics.clear();
		send(ctx, message);
		return 1;
	}

	private static void send(CommandContext<FabricClientCommandSource> ctx, String message) {
		ctx.getSource().sendFeedback(Component.literal("[tacticaledbg] " + message));
	}
				private static int cmdAnimOn(CommandContext<FabricClientCommandSource> ctx) { TacticalPoseDebug.animIdle(); send(ctx, "arm/leg idle animation ENABLED"); return 1; }
				private static int cmdAnimOff(CommandContext<FabricClientCommandSource> ctx) { TacticalPoseDebug.animNone(); send(ctx, "arm/leg idle animation DISABLED"); return 1; }
				private static int cmdAnimIdle(CommandContext<FabricClientCommandSource> ctx) { TacticalPoseDebug.animIdle(); send(ctx, "arm/leg idle animation: idle preset"); return 1; }
				private static int cmdAnimNone(CommandContext<FabricClientCommandSource> ctx) { TacticalPoseDebug.animNone(); send(ctx, "arm/leg idle animation: none (flat)"); return 1; }
				private static int cmdAnimSpeed(CommandContext<FabricClientCommandSource> ctx) { TacticalPoseDebug.animSpeed = FloatArgumentType.getFloat(ctx, "value"); send(ctx, "animSpeed = " + TacticalPoseDebug.animSpeed); return 1; }
				private static int cmdAnimDump(CommandContext<FabricClientCommandSource> ctx) { send(ctx, TacticalPoseDebug.dumpAnim()); return 1; }
				private static int cmdAnimSet(CommandContext<FabricClientCommandSource> ctx) { String part = StringArgumentType.getString(ctx, "part"); int axis = IntegerArgumentType.getInteger(ctx, "axis"); float amp = FloatArgumentType.getFloat(ctx, "amp"); float phase = FloatArgumentType.getFloat(ctx, "phase"); int i = TacticalPoseDebug.findPart(part); if (i < 0) { send(ctx, "unknown part " + part + " (parts: " + String.join("|", TacticalPoseDebug.PARTS) + ")"); return 1; } TacticalPoseDebug.animAmp[i] = amp; TacticalPoseDebug.animAxis[i] = axis; TacticalPoseDebug.animPhase[i] = phase; send(ctx, part + " axis=" + axis + " amp=" + amp + " phase=" + phase); return 1; }
				private static int cmdCrawlPreset(CommandContext<FabricClientCommandSource> ctx) { TacticalPoseDebug.movePreset(); send(ctx, "crawl animation: preset (limbs thrust-stroke fore-aft while moving)"); return 1; }
				private static int cmdCrawlNone(CommandContext<FabricClientCommandSource> ctx) { TacticalPoseDebug.moveNone(); send(ctx, "crawl animation: OFF (no extra motion while moving)"); return 1; }
				private static int cmdCrawlSpeed(CommandContext<FabricClientCommandSource> ctx) { TacticalPoseDebug.moveSpeed = FloatArgumentType.getFloat(ctx, "value"); send(ctx, "crawl speed = " + TacticalPoseDebug.moveSpeed); return 1; }
				private static int cmdCrawlDump(CommandContext<FabricClientCommandSource> ctx) { send(ctx, TacticalPoseDebug.dumpCrawl()); return 1; }

				// ---- debug dumps: the live state behind the prone pose and the jump / air animation ----
				private static String f2(float v) { return String.format(java.util.Locale.ROOT, "%.2f", v); }

				private static String partDump(net.minecraft.client.model.geom.ModelPart p, String name) {
					return "\n  " + name + " x=" + f2(p.x) + " y=" + f2(p.y) + " z=" + f2(p.z)
						+ " xRot=" + f2(p.xRot) + " yRot=" + f2(p.yRot) + " zRot=" + f2(p.zRot);
				}

				private static int cmdProneDump(CommandContext<FabricClientCommandSource> ctx) {
					var player = Minecraft.getInstance().player;
					if (player == null) {
						send(ctx, "no player");
						return 1;
					}
					StringBuilder sb = new StringBuilder("prone dump:");
					if (player instanceof com.mzcod.tacticalmovement.movement.MovementStateAccess m) {
						sb.append("\n  stance=").append(m.tacticalMovement$getStance())
							.append(" proneBlend=").append(f2(m.tacticalMovement$getProneBlend()))
							.append(" crouchBlend=").append(f2(m.tacticalMovement$getCrouchBlend()))
							.append(" horizSpeed=").append(f2((float) Math.sqrt(player.getDeltaMovement().x * player.getDeltaMovement().x
								+ player.getDeltaMovement().z * player.getDeltaMovement().z)))
							.append(" diveTicks=").append(m.tacticalMovement$getDiveTicks());
					}
					sb.append("\n  poseEditor=").append(TacticalPoseDebug.enabled)
						.append(" onGround=").append(player.onGround())
						.append(" pose=").append(player.getPose())
						.append(" isCrouching=").append(player.isCrouching());
					var md = com.mzcod.tacticalmovement.client.animation.TacticalModelCapture.localModel;
					if (md == null) {
						sb.append("\n  (no local model captured yet)");
					} else {
						sb.append(partDump(md.body, "body"))
							.append(partDump(md.head, "head"))
							.append(partDump(md.rightArm, "rArm"))
							.append(partDump(md.leftArm, "lArm"))
							.append(partDump(md.rightLeg, "rLeg"))
							.append(partDump(md.leftLeg, "lLeg"));
						if (md.rightArm.hasChild("right_forearm")) {
							sb.append(partDump(md.rightArm.getChild("right_forearm"), "rFore"));
						}
						if (md.leftArm.hasChild("left_forearm")) {
							sb.append(partDump(md.leftArm.getChild("left_forearm"), "lFore"));
						}
						if (md.rightLeg.hasChild("right_shin")) {
							sb.append(partDump(md.rightLeg.getChild("right_shin"), "rShin"));
						}
						if (md.leftLeg.hasChild("left_shin")) {
							sb.append(partDump(md.leftLeg.getChild("left_shin"), "lShin"));
						}
					}
					send(ctx, sb.toString());
					return 1;
				}

				private static int cmdJumpDump(CommandContext<FabricClientCommandSource> ctx) {
					var player = Minecraft.getInstance().player;
					if (player == null) {
						send(ctx, "no player");
						return 1;
					}
					StringBuilder sb = new StringBuilder("jump dump:");
					sb.append("\n  onGround=").append(player.onGround())
						.append(" vy=").append(f2((float) player.getDeltaMovement().y))
						.append(" walkPos=").append(f2(player.walkAnimation.position()))
						.append(" walkSpeed=").append(f2(player.walkAnimation.speed()))
						.append(" pose=").append(player.getPose())
						.append(" sprinting=").append(player.isSprinting());
					sb.append("\n").append(com.mzcod.tacticalmovement.client.animation.MaleJump.dump(player.getId()));
					sb.append("\n").append(com.mzcod.tacticalmovement.client.animation.FigureJump.dump(player.getId()));
					send(ctx, sb.toString());
					return 1;
				}
				private static int cmdCrawlSet(CommandContext<FabricClientCommandSource> ctx) { String part = StringArgumentType.getString(ctx, "part"); int axis = IntegerArgumentType.getInteger(ctx, "axis"); float amp = FloatArgumentType.getFloat(ctx, "amp"); float phase = FloatArgumentType.getFloat(ctx, "phase"); int i = TacticalPoseDebug.findPart(part); if (i < 0) { send(ctx, "unknown part " + part + " (parts: " + String.join("|", TacticalPoseDebug.PARTS) + ")"); return 1; } TacticalPoseDebug.moveAmp[i] = amp; TacticalPoseDebug.moveAxis[i] = axis; TacticalPoseDebug.movePhase[i] = phase; send(ctx, "crawl " + part + " axis=" + axis + " amp=" + amp + " phase=" + phase); return 1; }
}
