package com.mzcod.tacticalmovement.client.mixin;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// The hurt grunt, dropped where it is actually played.
//
// A player's own damage never arrives as a sound packet. The server sends a ClientboundDamageEventPacket to the player
// themselves (LivingEntity.hurt -> broadcastDamageEvent -> sendToTrackingPlayersAndSelf), the client turns that into
// LivingEntity.handleDamageEvent, and that calls playSound on the local player - which LocalPlayer answers with
// playLocalSound, straight into the sound engine. Player.playSound likewise hands the player to the broadcast as its
// "except" argument, so a player's own sounds are never packeted back to them either. Filtering incoming sound packets
// cannot reach this sound; this is the one place it happens.
//
// We have our own sounds for damage, so the vanilla grunt is only noise laid on top of them.
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerHurtSoundMixin {
	private static final String HURT = "minecraft:entity.player.hurt";

	@Inject(method = "playSound", cancellable = true, at = @At("HEAD"))
	private void tacticalMovement$dropHurtGrunt(SoundEvent sound, float volume, float pitch, CallbackInfo ci) {
		if(HURT.equals(sound.location().toString())) {
			ci.cancel();
		}
	}
}