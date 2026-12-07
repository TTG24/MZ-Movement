package com.mzcod.tacticalmovement.network;

import com.mzcod.tacticalmovement.TacticalMovement;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// Server -> client: a player put their gun into the Pack-a-Punch machine and cracks their knuckles while it works (the
// MinecraftZombies plugin sends it to everyone with the mod near them), in first person for them, third for the others.
// Its own channel rather than a GunAnimPayload kind: mods before 1.8.7 took an unknown kind for a reload.
// Wire format: entity id (int), how long it lasts in ticks (short).
public record PapPayload(int entityId, short ticks) implements CustomPacketPayload {
	public static final Type<PapPayload> TYPE = new Type<>(TacticalMovement.id("pap"));
	public static final StreamCodec<RegistryFriendlyByteBuf, PapPayload> STREAM_CODEC = StreamCodec.of(
		(buf, p) -> {
			buf.writeInt(p.entityId);
			buf.writeShort(p.ticks);
		},
		buf -> new PapPayload(buf.readInt(), buf.readShort())
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
