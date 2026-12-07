package com.mzcod.tacticalmovement.network;

import com.mzcod.tacticalmovement.TacticalMovement;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// Server -> client: a bus of the MinecraftZombies plugin (or one gone), so the mod can let its player stand and walk on it
// while it drives (BusPlatform). Wire format: kind (byte); 0, a bus: its root entity's id (int), the number of boxes
// (short), each box's flags (byte: 1 solid, 2 on the bus while in it, 4 climbable) and corners in bus space (6 floats:
// x0 y0 z0 x1 y1 z1); 1, a bus gone: its root entity's id (int). Bus space: blocks from the root entity, turned with its
// yaw, x to the bus's left, z forwards, y up from the root less z * tan(the root's upward tilt, -xRot).
public record BusPayload(byte kind, int rootId, byte[] flags, float[][] boxes) implements CustomPacketPayload {
	public static final Type<BusPayload> TYPE = new Type<>(TacticalMovement.id("bus"));
	public static final StreamCodec<RegistryFriendlyByteBuf, BusPayload> STREAM_CODEC = StreamCodec.of(
		(buf, p) -> {
			buf.writeByte(p.kind);
			buf.writeInt(p.rootId);
			if (p.kind == 0) {
				buf.writeShort(p.boxes.length);
				for (int i = 0; i < p.boxes.length; i++) {
					buf.writeByte(p.flags[i]);
					for (float f : p.boxes[i]) {
						buf.writeFloat(f);
					}
				}
			}
		},
		buf -> {
			byte kind = buf.readByte();
			int id = buf.readInt();
			if (kind != 0) {
				return new BusPayload(kind, id, new byte[0], new float[0][]);
			}
			int n = Math.max(0, Math.min(512, buf.readShort()));
			byte[] flags = new byte[n];
			float[][] boxes = new float[n][6];
			for (int i = 0; i < n; i++) {
				flags[i] = buf.readByte();
				for (int k = 0; k < 6; k++) {
					boxes[i][k] = buf.readFloat();
				}
			}
			return new BusPayload(kind, id, flags, boxes);
		}
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
