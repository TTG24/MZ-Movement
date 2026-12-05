package com.mzcod.tacticalmovement.network;

import com.mzcod.tacticalmovement.TacticalMovement;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// Server -> client: the player is in one of the Ambience plugin's fog areas (thick smoke), for the world fog and the
// screen effect (SmokeFog). Wire format: one byte, 0 (not in one) or its density 1..10. Sent when it changes and once a
// second while in one; the client lets it lapse if nothing comes. Its own channel, so mods older than 1.6.0 (which don't
// listen on it) are never sent it.
public record FogPayload(byte density) implements CustomPacketPayload {
	public static final Type<FogPayload> TYPE = new Type<>(TacticalMovement.id("fog"));
	public static final StreamCodec<RegistryFriendlyByteBuf, FogPayload> STREAM_CODEC = StreamCodec.of(
		(buf, p) -> buf.writeByte(p.density),
		buf -> new FogPayload(buf.readByte())
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
