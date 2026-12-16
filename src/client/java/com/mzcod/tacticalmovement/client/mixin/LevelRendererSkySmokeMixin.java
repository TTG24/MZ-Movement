package com.mzcod.tacticalmovement.client.mixin;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import com.mzcod.tacticalmovement.client.SmokeFog;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// In thick Ambience smoke the sky isn't drawn (SmokeFog.hidesSky), as when blind: the sun, moon, stars and the sunset glow
// ignore the game's fog and would show through the smoke, also through windows.
@Mixin(LevelRenderer.class)
public abstract class LevelRendererSkySmokeMixin {
	// (26.4: addSkyPass no longer takes the camera state)
	@Inject(method = "addSkyPass", at = @At("HEAD"), cancellable = true)
	private void tacticalMovement$noSkyInSmoke(FrameGraphBuilder frame, GpuBufferSlice skyFog, CallbackInfo ci) {
		if (SmokeFog.hidesSky()) {
			ci.cancel();
		}
	}
}
