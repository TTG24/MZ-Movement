package com.mzcod.tacticalmovement.client.mixin;

import com.mzcod.tacticalmovement.movement.MovementStateAccess;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Vanilla stretches slowed-down input towards the corners of a square (modifyInputSpeedForSquareMovement), so at crawl
// speed a diagonal moves about 1.41x faster than straight. While prone (or downed) undo that stretch: the input keeps its
// direction but gets the same length as a straight move.
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerCrawlInputMixin {
	@Inject(method = "modifyInput", at = @At("RETURN"), cancellable = true)
	private void tacticalMovement$roundCrawlInput(Vec2 input, CallbackInfoReturnable<Vec2> cir) {
		if (!((MovementStateAccess) this).tacticalMovement$getStance().isLowProfile()) {
			return;
		}
		Vec2 out = cir.getReturnValue();
		float length = out.length();
		if (length <= 1.0E-6F) {
			return;
		}
		// The stretch multiplied the length by 1 / max(|x|, |y|) of the unit direction; take it back out.
		float most = Math.max(Math.abs(out.x), Math.abs(out.y)) / length;
		cir.setReturnValue(out.scale(most));
	}
}
