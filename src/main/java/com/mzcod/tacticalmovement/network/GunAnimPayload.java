package com.mzcod.tacticalmovement.network;

import com.mzcod.tacticalmovement.TacticalMovement;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// Server -> client: a player fired their gun, or started reloading it (the MinecraftZombies plugin sends it to everyone with
// the mod who can see them), so the gun and both arms animate in first and third person.
// Wire format: entity id (int), kind (byte: 0 shot, 1 reload), ticks (short: the fire delay, or the reload's length),
// and the gun it belongs to (UTF; empty when the plugin did not say). The gun is what lets the animation end when the
// player switches to another weapon instead of keeping playing on whatever is held now.
public record GunAnimPayload(int entityId, byte kind, short ticks, String gun) implements CustomPacketPayload {
	public static final byte SHOT = 0, RELOAD = 1, DRINK = 2, PICKUP = 3;
	public static final Type<GunAnimPayload> TYPE = new Type<>(TacticalMovement.id("gun"));
	public static final StreamCodec<RegistryFriendlyByteBuf, GunAnimPayload> STREAM_CODEC = StreamCodec.of(
		(buf, p) -> {
			buf.writeInt(p.entityId);
			buf.writeByte(p.kind);
			buf.writeShort(p.ticks);
			byte[] g = p.gun() == null ? new byte[0] : p.gun().getBytes(java.nio.charset.StandardCharsets.UTF_8);
			buf.writeShort(g.length);
			buf.writeBytes(g);
		},
		buf -> {
			int entityId = buf.readInt();
			byte kind = buf.readByte();
			short ticks = buf.readShort();
			// the gun is the plugin's own framing: a short length then that many UTF-8 bytes (NOT a VarInt-prefixed
			// string, which is what readUtf expects). Servers before the gun field sent nothing more, and the gun is
			// then worked out from what the entity holds.
			String gun = null;
			if (buf.readableBytes() >= 2) {
				int len = buf.readShort() & 0xFFFF;
				if (len > 0 && buf.readableBytes() >= len) {
					byte[] g = new byte[len];
					buf.readBytes(g);
					gun = new String(g, java.nio.charset.StandardCharsets.UTF_8);
					if (gun.isEmpty()) {
						gun = null;
					}
				}
			}
			return new GunAnimPayload(entityId, kind, ticks, gun);
		}
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
