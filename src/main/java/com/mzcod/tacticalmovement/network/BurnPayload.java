package com.mzcod.tacticalmovement.network;

import com.mzcod.tacticalmovement.TacticalMovement;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// Server -> client: a zombie set alight by the Nuke (the MinecraftZombies plugin's ZombieBurn): it plays burn_<variant>
// (crawl_burn if it crawls) and chars for `ticks`, then dies.
// Wire format: entity id (int), variant 1-3 (byte), ticks (short).
public record BurnPayload(int entityId, byte variant, short ticks) implements CustomPacketPayload {
	public static final Type<BurnPayload> TYPE = new Type<>(TacticalMovement.id("burn"));
	public static final StreamCodec<RegistryFriendlyByteBuf, BurnPayload> STREAM_CODEC = StreamCodec.of(
		(buf, p) -> {
			buf.writeInt(p.entityId);
			buf.writeByte(p.variant);
			buf.writeShort(p.ticks);
		},
		buf -> new BurnPayload(buf.readInt(), buf.readByte(), buf.readShort())
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
