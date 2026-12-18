package com.mzcod.tacticalmovement.client.mixin;

import com.mzcod.tacticalmovement.TacticalMovement;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import java.nio.charset.StandardCharsets;
import java.util.List;
import net.minecraft.network.PacketDecoder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// TEMPORARY diagnostic: logs every incoming tacticalmovement custom payload (channel + bytes) at decode head, so the
// packet that fails to decode (and kicks) is the last one logged before the disconnect.
@Mixin(PacketDecoder.class)
public abstract class PacketDecoderDiagMixin {
	@Inject(method = "decode", at = @At("HEAD"))
	private void mzDiagDecode(ChannelHandlerContext ctx, ByteBuf input, List<Object> out, CallbackInfo ci) {
		int n = input.readableBytes();
		if (n < 7 || n > 120) {
			return;
		}
		byte[] b = new byte[n];
		input.markReaderIndex();
		input.readBytes(b);
		input.resetReaderIndex();
		String s = new String(b, StandardCharsets.ISO_8859_1);
		if (s.contains("tacticalmovement")) {
			TacticalMovement.LOGGER.info("[diag] {} bytes: {}", n, s);
		}
	}
}
