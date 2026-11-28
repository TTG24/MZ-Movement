package com.mzcod.tacticalmovement.network;

import com.mzcod.tacticalmovement.TacticalMovement;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

// Server -> client: the power-ups running in the player's zombies game, three numbers each: id (1 Insta-kill, 2 Double
// points, 3 Fire sale), ticks left, full length in ticks. An empty list: none. Sent by the MinecraftZombies plugin when the
// list changes and once a second; the mod draws their icons in the bottom-right corner (players without it get boss bars).
public record PowerUpsPayload(List<Integer> values) implements CustomPacketPayload {
	public static final Type<PowerUpsPayload> TYPE = new Type<>(TacticalMovement.id("powerups"));
	public static final StreamCodec<RegistryFriendlyByteBuf, PowerUpsPayload> STREAM_CODEC = StreamCodec.composite(
		ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(64)), PowerUpsPayload::values,
		PowerUpsPayload::new
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
