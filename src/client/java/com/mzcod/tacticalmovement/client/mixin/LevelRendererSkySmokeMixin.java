package com.mzcod.tacticalmovement.client.mixin;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import com.mzcod.tacticalmovement.client.SmokeFog;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// In thick Ambience smoke the sky isn't drawn (SmokeFog.hidesSky), as when blind: the sun, moon, stars and the sunset glow
// ignore the game's fog and would show through the smoke, also through windows.
@Mixin(LevelRenderer.class)
public abstract class LevelRendererSkySmokeMixin {
	@Inject(method = "addSkyPass", at = @At("HEAD"), cancellable = true)
	private void tacticalMovement$noSkyInSmoke(FrameGraphBuilder frame, CameraRenderState cameraState, GpuBufferSlice skyFog, CallbackInfo ci) {
		if (SmokeFog.hidesSky()) {
			ci.cancel();
		}
	}
}
