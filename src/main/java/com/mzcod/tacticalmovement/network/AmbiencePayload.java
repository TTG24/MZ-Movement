package com.mzcod.tacticalmovement.network;

import com.mzcod.tacticalmovement.TacticalMovement;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// Server -> client: which ambience areas the player is standing in (the Ambience plugin), for the screen effects.
// Wire format: five bytes, each 0 (not in one) or its density 1..10: snow, fire, water, dust, mist. Sent when it changes
// and once a second while in any; the client lets it lapse if nothing comes.
public record AmbiencePayload(byte snow, byte fire, byte water, byte dust, byte mist) implements CustomPacketPayload {
	public static final Type<AmbiencePayload> TYPE = new Type<>(TacticalMovement.id("ambience"));
	public static final StreamCodec<RegistryFriendlyByteBuf, AmbiencePayload> STREAM_CODEC = StreamCodec.of(
		(buf, p) -> {
			buf.writeByte(p.snow);
			buf.writeByte(p.fire);
			buf.writeByte(p.water);
			buf.writeByte(p.dust);
			buf.writeByte(p.mist);
		},
		buf -> new AmbiencePayload(buf.readByte(), buf.readByte(), buf.readByte(), buf.readByte(), buf.readByte())
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
