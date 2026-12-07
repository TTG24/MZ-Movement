package com.mzcod.tacticalmovement.client.mixin;

import com.mzcod.tacticalmovement.client.BusPlatform;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// The MinecraftZombies bus is solid for the player (BusPlatform): after the blocks have had their say on a move, the bus's
// floor, walls and seats take theirs. move() sees what's left, so standing on its floor is standing on the ground.
@Mixin(Entity.class)
public abstract class EntityBusCollideMixin {
	@Inject(method = "collide", at = @At("RETURN"), cancellable = true)
	private void tacticalMovement$bus(Vec3 movement, CallbackInfoReturnable<Vec3> cir) {
		if ((Object) this instanceof LocalPlayer player) {
			cir.setReturnValue(BusPlatform.collide(player, cir.getReturnValue()));
		}
	}
}
