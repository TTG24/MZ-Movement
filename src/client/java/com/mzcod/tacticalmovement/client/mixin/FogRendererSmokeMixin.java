package com.mzcod.tacticalmovement.client.mixin;

import com.mzcod.tacticalmovement.client.SmokeFog;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// In an Ambience fog area, the game's own fog is set to the smoke too (SmokeFog.intoGameFog), so blocks are fogged as
// they are drawn: what is behind glass, panes, stained glass... is fogged by its own distance. The smoke's screen effect
// only reads the depth of the nearest thing at each pixel, which is the glass.
// Priority 950: after Voxy changes the fog here (900), before Sodium copies it for its terrain (default 1000); at the same
// point, the mixin applied first runs first.
@Mixin(value = FogRenderer.class, priority = 950)
public abstract class FogRendererSmokeMixin {
	// (26.4: setupFog gained a shouldCreateBossFog flag)
	@Inject(method = "setupFog", at = @At("RETURN"))
	private void tacticalMovement$smokeFog(Camera camera, int renderDistanceInChunks, DeltaTracker deltaTracker,
		float darkenWorldAmount, ClientLevel level, boolean shouldCreateBossFog, CallbackInfoReturnable<FogData> cir) {
		SmokeFog.intoGameFog(cir.getReturnValue(), camera, level);
	}
}
