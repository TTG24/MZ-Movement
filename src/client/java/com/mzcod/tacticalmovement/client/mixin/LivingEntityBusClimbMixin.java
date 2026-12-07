package com.mzcod.tacticalmovement.client.mixin;

import com.mzcod.tacticalmovement.client.BusPlatform;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// The ladder up the back of the MinecraftZombies bus climbs like a ladder (BusPlatform).
@Mixin(LivingEntity.class)
public abstract class LivingEntityBusClimbMixin {
	@Inject(method = "onClimbable", at = @At("RETURN"), cancellable = true)
	private void tacticalMovement$busLadder(CallbackInfoReturnable<Boolean> cir) {
		if (!cir.getReturnValueZ() && (Object) this instanceof LocalPlayer player && BusPlatform.onLadder(player)) {
			cir.setReturnValue(true);
		}
	}
}
