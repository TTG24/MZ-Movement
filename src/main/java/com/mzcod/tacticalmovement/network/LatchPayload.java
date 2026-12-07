package com.mzcod.tacticalmovement.network;

import com.mzcod.tacticalmovement.TacticalMovement;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// Server -> client: a denizen (the MinecraftZombies plugin's Denizens) is on a player's head, or has let go (player -1).
// The mod draws it on that player's head, and the scratch screen effect for the player it is on.
// Wire format: denizen entity id (int), player entity id (int).
public record LatchPayload(int denizenId, int playerId) implements CustomPacketPayload {
	public static final Type<LatchPayload> TYPE = new Type<>(TacticalMovement.id("denizen_latch"));
	public static final StreamCodec<RegistryFriendlyByteBuf, LatchPayload> STREAM_CODEC = StreamCodec.of(
		(buf, p) -> {
			buf.writeInt(p.denizenId);
			buf.writeInt(p.playerId);
		},
		buf -> new LatchPayload(buf.readInt(), buf.readInt())
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
