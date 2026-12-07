package com.mzcod.tacticalmovement.client.mixin;

import com.mzcod.tacticalmovement.client.BusPlatform;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// The local player on the MinecraftZombies bus, whose boxes Minecraft doesn't know (BusPlatform):
//  - standing up (or getting taller any way) checks the bus's boxes for room as well as the blocks, so under its roof
//    (crouched on a seat after a crouch jump) they stay crouched, as under a slab. Standing up into the roof used to have
//    BusPlatform shove them sideways out of it, through the bus's wall and off it.
//  - sneaking on it, Minecraft found no blocks under its floor and took every step for one off an edge: they couldn't
//    move. On a bus the edge check is left out.
@Mixin(Player.class)
public abstract class PlayerBusPoseMixin {
	@Inject(method = "canPlayerFitWithinBlocksAndEntitiesWhen", at = @At("RETURN"), cancellable = true)
	private void tacticalMovement$busRoom(Pose pose, CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValueZ() && (Object) this instanceof LocalPlayer player) {
			EntityDimensions d = player.getDimensions(pose);
			if (!BusPlatform.fits(player, d.width(), d.height())) {
				cir.setReturnValue(false);
			}
		}
	}

	@Inject(method = "maybeBackOffFromEdge", at = @At("HEAD"), cancellable = true)
	private void tacticalMovement$busEdge(Vec3 movement, MoverType type, CallbackInfoReturnable<Vec3> cir) {
		if ((Object) this instanceof LocalPlayer player && BusPlatform.standingOnBus(player)) {
			cir.setReturnValue(movement);
		}
	}
}
