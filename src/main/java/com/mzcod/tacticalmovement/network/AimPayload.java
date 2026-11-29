package com.mzcod.tacticalmovement.network;

import com.mzcod.tacticalmovement.TacticalMovement;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// Client -> server: the player started or stopped aiming down the sights (GunFirstPerson), so the MinecraftZombies plugin
// can send their shots where they look instead of in the hip-fire cone.
// Wire format: one byte, 1 aiming, 0 not.
public record AimPayload(boolean aiming) implements CustomPacketPayload {
	public static final Type<AimPayload> TYPE = new Type<>(TacticalMovement.id("aim"));
	public static final StreamCodec<RegistryFriendlyByteBuf, AimPayload> STREAM_CODEC = StreamCodec.of(
		(buf, p) -> buf.writeByte(p.aiming ? 1 : 0),
		buf -> new AimPayload(buf.readByte() != 0)
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
