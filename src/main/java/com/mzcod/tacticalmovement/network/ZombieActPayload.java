package com.mzcod.tacticalmovement.network;

import com.mzcod.tacticalmovement.TacticalMovement;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// Server -> client: a special zombie does something with its own animation (the MinecraftZombies plugin's SpecialZombies):
// action 1 = the screamer screams, 2 = the screamer spits, 3 = a denizen leaps onto a player (latch_leap). The mod plays
// that animation of the zombie's model.
// Wire format: entity id (int), action (byte).
public record ZombieActPayload(int entityId, byte action) implements CustomPacketPayload {
	public static final Type<ZombieActPayload> TYPE = new Type<>(TacticalMovement.id("zombie_act"));
	public static final StreamCodec<RegistryFriendlyByteBuf, ZombieActPayload> STREAM_CODEC = StreamCodec.of(
		(buf, p) -> {
			buf.writeInt(p.entityId);
			buf.writeByte(p.action);
		},
		buf -> new ZombieActPayload(buf.readInt(), buf.readByte())
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
