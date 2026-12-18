package com.mzcod.tacticalmovement.client.mixin;

import com.mzcod.tacticalmovement.client.KnifeEditor;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// "/knife" is handled entirely client-side (it toggles the in-game item editor); it isn't a server command.
@Mixin(ClientPacketListener.class)
public abstract class KnifeEditChatMixin {
	@Inject(method = "sendCommand", at = @At("HEAD"))
	private void tacticalMovement$knifeCommand(String command, CallbackInfo ci) {
		if (KnifeEditor.command(command)) ci.cancel();
	}
}