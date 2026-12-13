package com.mzcod.tacticalmovement.network;

import com.mzcod.tacticalmovement.TacticalMovement;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// Server -> client: the density of the sand area (sandstorm) the player is standing in, for the sand screen effect
// (ScreenFx). Wire format: one byte, 0 (not in one) or the density in tenths, 1 (0.1) to 100 (10.0). Its own message
// rather than a seventh byte on the areas message: the areas codec reads exactly six bytes and a payload that leaves
// bytes unread drops the connection, so sand could not join it (Ambience 1.10.1). Sent when it changes and once a
// second while in one; the client lets it lapse if nothing comes, like the areas message.
public record SandPayload(byte sand) implements CustomPacketPayload {
	public static final Type<SandPayload> TYPE = new Type<>(TacticalMovement.id("sand"));
	public static final StreamCodec<RegistryFriendlyByteBuf, SandPayload> STREAM_CODEC = StreamCodec.of(
		(buf, p) -> buf.writeByte(p.sand),
		buf -> new SandPayload(buf.readByte())
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}