package com.mzcod.tacticalmovement.client.mixin;

import com.mzcod.tacticalmovement.TacticalMovement;
import com.mzcod.tacticalmovement.client.animation.TacticalRenderStateAccess;
import com.mzcod.tacticalmovement.movement.MovementStance;
import com.mzcod.tacticalmovement.movement.MovementStateAccess;
import net.minecraft.client.entity.ClientAvatarEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import net.minecraft.tags.ItemTags;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AvatarRenderer.class)
public abstract class AvatarRenderStateMixin {
	private static final java.util.Map<Integer, double[]> TACTICAL_SMOOTH = new java.util.HashMap<>();

	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private <T extends Avatar & ClientAvatarEntity> void tacticalMovement$captureState(T entity, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
		TacticalRenderStateAccess access = (TacticalRenderStateAccess) state;
		// A server plugin's NPC (FancyNpcs, Citizens): drawn the plain Minecraft way, every layer asks FakePlayers.is(state)
		boolean npc = com.mzcod.tacticalmovement.client.npc.FakePlayers.isNpc(entity);
		state.setData(com.mzcod.tacticalmovement.client.npc.FakePlayers.NPC, npc);
		// The sword stance and slash only need the held item, so they apply to every avatar, players and
		// non-player avatars alike (e.g. vanilla Mannequins, which mirror plugins use for reflections).
		access.tacticalMovement$setHoldingSword(!npc && entity.getMainHandItem().is(com.mzcod.tacticalmovement.TacticalItems.MELEE));

		// Tag this render state as the LOCAL player's model so the model mixin can gate
		// local-camera effects (the prone head pitch tracking) to the local player only --
		// we must not drive another player's head with our own camera pitch.
		Minecraft mc = Minecraft.getInstance();
		access.tacticalMovement$setLocalPlayer(mc.player != null && entity == mc.player);
		// Dev skin override (#skin in devcmds.txt): the nude test skins etc. on the local player only
		if (entity == mc.player && com.mzcod.tacticalmovement.client.debug.DevSkins.override != null) {
			state.skin = com.mzcod.tacticalmovement.client.debug.DevSkins.override;
		}

		double dx = entity.getDeltaMovement().x;
		double dz = entity.getDeltaMovement().z;
		float horizontal = (float) Math.sqrt(dx * dx + dz * dz);
		if (npc) {
			access.tacticalMovement$setStance(MovementStance.STANDING);
			access.tacticalMovement$setProneBlend(0.0F);
			access.tacticalMovement$setProneMove(0.0F);
			access.tacticalMovement$setCrouchBlend(0.0F);
			access.tacticalMovement$setCrouchMove(0.0F);
		} else if (entity instanceof MovementStateAccess movement) {
			access.tacticalMovement$setStance(movement.tacticalMovement$getStance());
			access.tacticalMovement$setProneBlend(movement.tacticalMovement$getProneBlend());
			// Prone crawl is slow; map a small horizontal speed to the 0..1 stroke weight.
			access.tacticalMovement$setProneMove(Math.min(1.0F, horizontal / 0.045F));
			// Crouch-walk is faster than the prone crawl (server caps it at ~0.12 b/t).
			access.tacticalMovement$setCrouchBlend(movement.tacticalMovement$getCrouchBlend());
			access.tacticalMovement$setCrouchMove(Math.min(1.0F, horizontal / 0.1F));
		} else {
			// Non-player avatars (a mirror's reflection of a player) get the stance the server sent for their id, if any
			com.mzcod.tacticalmovement.client.animation.AvatarStances.Entry avatar =
				com.mzcod.tacticalmovement.client.animation.AvatarStances.get(entity.getId());
			if (avatar != null) {
				access.tacticalMovement$setStance(avatar.stance);
				access.tacticalMovement$setProneBlend(avatar.proneBlend);
				access.tacticalMovement$setProneMove(Math.min(1.0F, horizontal / 0.045F));
				access.tacticalMovement$setCrouchBlend(avatar.crouchBlend);
				access.tacticalMovement$setCrouchMove(Math.min(1.0F, horizontal / 0.1F));
			} else {
				access.tacticalMovement$setStance(MovementStance.STANDING);
				access.tacticalMovement$setProneBlend(0.0F);
				access.tacticalMovement$setProneMove(0.0F);
				access.tacticalMovement$setCrouchBlend(0.0F);
				access.tacticalMovement$setCrouchMove(0.0F);
			}
		}
		// Smoothed sprint / sneak weights (eased per entity by wall-clock time, so they are frame-rate independent).
		long now = System.nanoTime();
		if (TACTICAL_SMOOTH.size() > 64) {
			// Drop entries for entities that haven't been rendered for a few seconds (left the world / unloaded).
			TACTICAL_SMOOTH.values().removeIf(v -> (now - v[2]) > 5.0E9);
		}
		double[] sm = TACTICAL_SMOOTH.computeIfAbsent(entity.getId(), k -> new double[] { 0.0, 0.0, 0.0 });
		float dt = sm[2] == 0.0 ? 0.0F : (float) Math.min(0.1, Math.max(0.0, (now - sm[2]) / 1.0E9));
		sm[2] = now;
		float ease = Math.min(1.0F, dt * 9.0F);
		sm[0] += ((entity.isSprinting() ? 1.0 : 0.0) - sm[0]) * ease;
		sm[1] += ((state.isCrouching ? 1.0 : 0.0) - sm[1]) * ease;
		access.tacticalMovement$setSprintBlend((float) sm[0]);
		access.tacticalMovement$setSneakBlend((float) sm[1]);
		// Posed in first person, the own body is drawn in the world with the camera in its head: no head, nothing on it
		// (only the world's draw: the inventory's picture of the player keeps its head)
		boolean hideHead = com.mzcod.tacticalmovement.client.animation.FigurePoses.extractingWorld && entity == mc.player
			&& com.mzcod.tacticalmovement.client.animation.FigurePoses.showsOwnBody();
		state.setData(com.mzcod.tacticalmovement.client.animation.FigurePoses.HIDE_HEAD, hideHead);
		if (hideHead) {
			state.headEquipment = net.minecraft.world.item.ItemStack.EMPTY;
			state.headItem.clear();
			state.wornHeadType = null;
			state.shadowPieces.clear(); // no shadow of your own in first person (as always): nothing to pop as the pose ends
		}
	}

	@Mixin(AvatarRenderState.class)
	public static class State implements TacticalRenderStateAccess {
		@Unique private MovementStance tacticalMovement$stance = MovementStance.STANDING;
		@Unique private boolean tacticalMovement$holdingSword;
		@Unique private float tacticalMovement$proneBlend;
		@Unique private float tacticalMovement$proneMove;
		@Unique private boolean tacticalMovement$localPlayer;
		@Unique private float tacticalMovement$crouchBlend;
		@Unique private float tacticalMovement$crouchMove;
		@Unique private float tacticalMovement$sprintBlend;
		@Unique private float tacticalMovement$sneakBlend;

		@Override public MovementStance tacticalMovement$getStance() { return tacticalMovement$stance; }
		@Override public void tacticalMovement$setStance(MovementStance stance) { tacticalMovement$stance = stance; }
		@Override public boolean tacticalMovement$isHoldingSword() { return tacticalMovement$holdingSword; }
		@Override public void tacticalMovement$setHoldingSword(boolean holdingSword) { tacticalMovement$holdingSword = holdingSword; }
		@Override public float tacticalMovement$getProneBlend() { return tacticalMovement$proneBlend; }
		@Override public void tacticalMovement$setProneBlend(float blend) { tacticalMovement$proneBlend = blend; }
		@Override public float tacticalMovement$getProneMove() { return tacticalMovement$proneMove; }
		@Override public void tacticalMovement$setProneMove(float move) { tacticalMovement$proneMove = move; }
		@Override public float tacticalMovement$getCrouchBlend() { return tacticalMovement$crouchBlend; }
		@Override public void tacticalMovement$setCrouchBlend(float blend) { tacticalMovement$crouchBlend = blend; }
		@Override public float tacticalMovement$getCrouchMove() { return tacticalMovement$crouchMove; }
		@Override public void tacticalMovement$setCrouchMove(float move) { tacticalMovement$crouchMove = move; }
		@Override public float tacticalMovement$getSprintBlend() { return tacticalMovement$sprintBlend; }
		@Override public void tacticalMovement$setSprintBlend(float blend) { tacticalMovement$sprintBlend = blend; }
		@Override public float tacticalMovement$getSneakBlend() { return tacticalMovement$sneakBlend; }
		@Override public void tacticalMovement$setSneakBlend(float blend) { tacticalMovement$sneakBlend = blend; }
		@Override public boolean tacticalMovement$isLocalPlayer() { return tacticalMovement$localPlayer; }
		@Override public void tacticalMovement$setLocalPlayer(boolean isLocalPlayer) { tacticalMovement$localPlayer = isLocalPlayer; }
	}
}