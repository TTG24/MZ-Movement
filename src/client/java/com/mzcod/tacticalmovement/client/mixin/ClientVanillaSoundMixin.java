package com.mzcod.tacticalmovement.client.mixin;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// The hurt grunt from everybody else, dropped on the way in.
//
// Other players' damage does travel as a packet: LivingEntity.hurt -> playHurtSound -> ClientboundSoundPacket. Fall has
// no sound of its own, so the damage type resolves to the plain entity.player.hurt, and we have our own sounds for
// damage, so the vanilla one is only noise. A player's own grunt never comes down this road - see LocalPlayerHurtSoundMixin.
@Mixin(ClientPacketListener.class)
public abstract class ClientVanillaSoundMixin {
	private static final String HURT = "minecraft:entity.player.hurt";

	@Inject(method = "handleSoundEvent", cancellable = true, at = @At("HEAD"))
	private void tacticalMovement$dropVanillaHurt(ClientboundSoundPacket packet, CallbackInfo ci) {
		if(HURT.equals(packet.getSound().value().location().toString())) {
			ci.cancel();
		}
	}
}