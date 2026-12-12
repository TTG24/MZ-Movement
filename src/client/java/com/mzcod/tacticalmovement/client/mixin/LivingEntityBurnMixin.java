package com.mzcod.tacticalmovement.client.mixin;

import com.mzcod.tacticalmovement.client.PlayerHud;
import net.minecraft.client.Minecraft;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// The server tells the client of every hit an entity takes, with its damage type (ClientboundDamageEventPacket ->
// handleDamageEvent): when the local player is burnt (in fire, on fire, lava, a magma block), PlayerHud shows flames
// creeping in from the screen's edges.
@Mixin(LivingEntity.class)
public abstract class LivingEntityBurnMixin {
	@Inject(method = "handleDamageEvent", at = @At("TAIL"))
	private void tacticalMovement$burned(DamageSource source, CallbackInfo ci) {
		if ((Object) this != Minecraft.getInstance().player) {
			return;
		}
		boolean lava = source.is(DamageTypes.LAVA);
		if (lava || source.is(DamageTypeTags.IS_FIRE) || source.is(DamageTypes.IN_FIRE) || source.is(DamageTypes.ON_FIRE)
			|| source.is(DamageTypes.HOT_FLOOR) || source.is(DamageTypes.CAMPFIRE)) {
			PlayerHud.burned(lava);
		}
	}
}
