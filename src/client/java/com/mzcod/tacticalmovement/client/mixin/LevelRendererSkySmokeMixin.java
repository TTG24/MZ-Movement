package com.mzcod.tacticalmovement.client.mixin;

import com.mzcod.tacticalmovement.client.SmokeFog;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// In thick Ambience smoke the sky isn't drawn (SmokeFog.hidesSky), as when blind: the sun, moon, stars and the sunset
// glow ignore the game's fog and would show through the smoke, also through windows.
//
// The sky pass itself is left running: in 26.4's frame graph it is what clears the sky target to the fog colour (the
// smoke) when the sky isn't rendered, and cancelling the whole pass left the last drawn sky in the target, which then
// showed through glass - there the screen effect (fogv_ files) cannot reach the sky behind it, because the depth at
// those pixels is the glass, not the far sky. With the sky told not to render, the target is cleared to the smoke and
// the main pass leaves it there, so the smoke shows through windows as everywhere else.
@Mixin(LevelRenderer.class)
public abstract class LevelRendererSkySmokeMixin {
	// (26.4: shouldRenderSky is private and takes no arguments)
	@Inject(method = "shouldRenderSky", at = @At("HEAD"), cancellable = true)
	private void tacticalMovement$noSkyInSmoke(CallbackInfoReturnable<Boolean> cir) {
		if (SmokeFog.hidesSky()) {
			cir.setReturnValue(false);
		}
	}
}