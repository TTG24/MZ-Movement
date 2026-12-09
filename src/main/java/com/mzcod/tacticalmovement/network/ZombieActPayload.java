package com.mzcod.tacticalmovement.network;

import com.mzcod.tacticalmovement.TacticalMovement;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// Server -> client: a special zombie does something with its own animation (the MinecraftZombies plugin's SpecialZombies):
// action 1 = the screamer screams, 2 = the screamer spits, 3 = a denizen leaps onto a player (latch_leap), 4 = it is a
// denizen; MinecraftZombies' bus: 5 = hanging on at a window (bus_hang), 6 = no longer at the bus, 7..11 = tearing plank
// 1..5 off (bus_tear_N), 12 = climbing in (bus_climb), 13 / 14 = walking / standing inside it (or on its roof), 15 = leaping up onto its
// roof (bus_leap); an arena barrier: 16 / 18 / 19 = climbing in over its fence one of three ways (barrier_climb_1..3),
// 17 = a sprinter diving over it (barrier_vault). The mod plays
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
