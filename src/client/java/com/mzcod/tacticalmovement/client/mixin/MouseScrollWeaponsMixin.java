package com.mzcod.tacticalmovement.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mzcod.tacticalmovement.client.GameHud;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.ScrollWheelHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// In a zombies game the mouse wheel steps only through what the player carries (guns, knife, grenades), skipping empty
// slots and perks, round and round (GameHud.nextWeaponSlot). Outside a game it is vanilla.
@Mixin(MouseHandler.class)
public abstract class MouseScrollWeaponsMixin {
	@WrapOperation(method = "onScroll", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/ScrollWheelHandler;getNextScrollWheelSelection(DII)I"))
	private int tacticalMovement$weaponsOnly(double wheel, int current, int limit, Operation<Integer> original) {
		int next = GameHud.nextWeaponSlot(wheel, current);
		return next >= 0 ? next : original.call(wheel, current, limit);
	}

	@org.spongepowered.asm.mixin.injection.Inject(method = "onScroll", at = @org.spongepowered.asm.mixin.injection.At("HEAD"))
	private void tacticalMovement$knifeScale(long handle, double xoffset, double yoffset, org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
		if (com.mzcod.tacticalmovement.client.KnifeEditor.active) {
			com.mzcod.tacticalmovement.client.KnifeEditor.addScale((float) yoffset * 0.05f);
		}
	}
}
