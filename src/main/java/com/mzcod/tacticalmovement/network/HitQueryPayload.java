package com.mzcod.tacticalmovement.network;

import com.mzcod.tacticalmovement.TacticalMovement;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.List;

// Server -> client: what do these shots (or this knife swing) meet? (MinecraftZombies' HitResolver.)
// Wire format: id (int), rays (byte), then each ray's origin (3 doubles), direction (3 floats) and reach (float).
public record HitQueryPayload(int id, List<Ray> rays) implements CustomPacketPayload {
	public record Ray(double x, double y, double z, float dx, float dy, float dz, float max) {
	}

	public static final Type<HitQueryPayload> TYPE = new Type<>(TacticalMovement.id("hitq"));
	public static final StreamCodec<RegistryFriendlyByteBuf, HitQueryPayload> STREAM_CODEC = StreamCodec.of(
		(buf, p) -> {
			buf.writeInt(p.id);
			buf.writeByte(p.rays.size());
			for (Ray r : p.rays) {
				buf.writeDouble(r.x);
				buf.writeDouble(r.y);
				buf.writeDouble(r.z);
				buf.writeFloat(r.dx);
				buf.writeFloat(r.dy);
				buf.writeFloat(r.dz);
				buf.writeFloat(r.max);
			}
		},
		buf -> {
			int id = buf.readInt();
			int n = buf.readUnsignedByte();
			List<Ray> rays = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				rays.add(new Ray(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(),
					buf.readFloat(), buf.readFloat()));
			}
			return new HitQueryPayload(id, rays);
		}
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
