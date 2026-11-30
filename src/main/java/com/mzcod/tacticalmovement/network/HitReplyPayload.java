package com.mzcod.tacticalmovement.network;

import com.mzcod.tacticalmovement.TacticalMovement;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.List;

// Client -> server: what the rays of a HitQueryPayload met.
// Wire format: id (int), rays (byte), then for each: hits (byte), each entity id (int), distance (float), part (byte: 0
// head, 1 body, 2 arm, 3 leg); then entities (byte) the client couldn't tell about, each its id (int).
public record HitReplyPayload(int id, List<List<Hit>> rays, List<Integer> unknown) implements CustomPacketPayload {
	public record Hit(int entity, float distance, int part) {
	}

	public static final Type<HitReplyPayload> TYPE = new Type<>(TacticalMovement.id("hita"));
	public static final StreamCodec<RegistryFriendlyByteBuf, HitReplyPayload> STREAM_CODEC = StreamCodec.of(
		(buf, p) -> {
			buf.writeInt(p.id);
			buf.writeByte(p.rays.size());
			for (List<Hit> hits : p.rays) {
				buf.writeByte(hits.size());
				for (Hit h : hits) {
					buf.writeInt(h.entity);
					buf.writeFloat(h.distance);
					buf.writeByte(h.part);
				}
			}
			buf.writeByte(p.unknown.size());
			for (int id : p.unknown) {
				buf.writeInt(id);
			}
		},
		buf -> {
			int id = buf.readInt();
			int n = buf.readUnsignedByte();
			List<List<Hit>> rays = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				int m = buf.readUnsignedByte();
				List<Hit> hits = new ArrayList<>(m);
				for (int j = 0; j < m; j++) {
					hits.add(new Hit(buf.readInt(), buf.readFloat(), buf.readByte()));
				}
				rays.add(hits);
			}
			int u = buf.readUnsignedByte();
			List<Integer> unknown = new ArrayList<>(u);
			for (int i = 0; i < u; i++) {
				unknown.add(buf.readInt());
			}
			return new HitReplyPayload(id, rays, unknown);
		}
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
