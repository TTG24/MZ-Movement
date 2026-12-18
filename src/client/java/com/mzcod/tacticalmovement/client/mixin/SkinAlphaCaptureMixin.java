package com.mzcod.tacticalmovement.client.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import com.mzcod.tacticalmovement.client.cutscene.body.SkinAlpha;
import net.minecraft.client.renderer.texture.SkinTextureDownloader;
import net.minecraft.core.ClientAsset;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// A downloaded skin's painted texels, kept for the outer layer drawn in 3D (SkinAlpha): the GPU texture can't be read back.
@Mixin(SkinTextureDownloader.class)
public abstract class SkinAlphaCaptureMixin {
	@Inject(method = "registerTextureInManager", at = @At("HEAD"))
	private void tacticalMovement$captureAlpha(ClientAsset.Texture texture, NativeImage image,
		CallbackInfoReturnable<java.util.concurrent.CompletableFuture<ClientAsset.Texture>> cir) {
		SkinAlpha.capture(texture.texturePath(), image);
	}
}
