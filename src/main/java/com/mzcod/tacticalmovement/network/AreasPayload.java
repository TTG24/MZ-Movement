package com.mzcod.tacticalmovement.network;

import com.mzcod.tacticalmovement.TacticalMovement;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// Server -> client: which of the Ambience plugin's areas the player is standing in, for the screen effects (ScreenFx) and
// the smoke (SmokeFog). Wire format: six bytes, snow, fire, water, dust, mist, fog, each 0 (not in one) or its density in
// tenths, 10 (1.0) to 100 (10.0). Sent when it changes and once a second while in any; the client lets it lapse if
// nothing comes. Mods before 1.7.0 had two messages in whole densities (ambience and fog); the plugin still sends those
// to players on them.
public record AreasPayload(byte snow, byte fire, byte water, byte dust, byte mist, byte fog) implements CustomPacketPayload {
	public static final Type<AreasPayload> TYPE = new Type<>(TacticalMovement.id("areas"));
	public static final StreamCodec<RegistryFriendlyByteBuf, AreasPayload> STREAM_CODEC = StreamCodec.of(
		(buf, p) -> {
			buf.writeByte(p.snow);
			buf.writeByte(p.fire);
			buf.writeByte(p.water);
			buf.writeByte(p.dust);
			buf.writeByte(p.mist);
			buf.writeByte(p.fog);
		},
		buf -> new AreasPayload(buf.readByte(), buf.readByte(), buf.readByte(), buf.readByte(), buf.readByte(), buf.readByte())
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
