package com.mzcod.tacticalmovement.network;

import com.mzcod.tacticalmovement.TacticalMovement;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// Server -> client: a bullet or the knife hit a block (MinecraftZombies' ImpactMessages): leave a mark there.
// Wire format: the point (3 doubles), the block (3 ints), the side hit (byte: down, up, north, south, west, east), the
// kind (byte: 0 bullet, 1 knife, 2 the Ray Gun's scorch, 3 the Pack-a-Punched Ray Gun's red scorch), and the direction of
// the shot or cut (3 floats).
public record ImpactPayload(double x, double y, double z, int blockX, int blockY, int blockZ, int face, int kind, float dx,
	float dy, float dz) implements CustomPacketPayload {
	public static final int BULLET = 0, KNIFE = 1, SCORCH = 2, SCORCH_RED = 3;
	public static final Type<ImpactPayload> TYPE = new Type<>(TacticalMovement.id("impact"));
	public static final StreamCodec<RegistryFriendlyByteBuf, ImpactPayload> STREAM_CODEC = StreamCodec.of(
		(buf, p) -> {
			buf.writeDouble(p.x);
			buf.writeDouble(p.y);
			buf.writeDouble(p.z);
			buf.writeInt(p.blockX);
			buf.writeInt(p.blockY);
			buf.writeInt(p.blockZ);
			buf.writeByte(p.face);
			buf.writeByte(p.kind);
			buf.writeFloat(p.dx);
			buf.writeFloat(p.dy);
			buf.writeFloat(p.dz);
		},
		buf -> new ImpactPayload(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readInt(), buf.readInt(), buf.readInt(),
			buf.readByte(), buf.readByte(), buf.readFloat(), buf.readFloat(), buf.readFloat())
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
