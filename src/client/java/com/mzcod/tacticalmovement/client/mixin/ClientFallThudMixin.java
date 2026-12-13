package com.mzcod.tacticalmovement.client.mixin;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// The landing thud: when something lands and takes fall damage, Minecraft plays the fall damage sound (the server's pack
// turns that one into our own) and, right next to it, the fall sound of the block it landed on - block.stone.fall,
// block.grass.fall and the rest of them. That second one is vanilla and the pack cannot reach it, so it is dropped here
// before it reaches the sound engine. It only ever comes from a landing (LivingEntity.playBlockFallSound, HoneyBlock),
// so nothing else goes missing.
@Mixin(ClientPacketListener.class)
public abstract class ClientFallThudMixin {
	@Inject(method = "handleSoundEvent", cancellable = true, at = @At("HEAD"))
	private void tacticalMovement$dropBlockFallThud(ClientboundSoundPacket packet, CallbackInfo ci) {
		String id = packet.getSound().value().location().toString();
		if(id.startsWith("minecraft:block.") && id.endsWith(".fall"))
			ci.cancel();
	}
}