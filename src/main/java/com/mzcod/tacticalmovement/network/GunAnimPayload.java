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
			buf.writeUtf(p.gun() == null ? "" : p.gun());
		},
		buf -> {
			int entityId = buf.readInt();
			byte kind = buf.readByte();
			short ticks = buf.readShort();
			// servers before the gun field sent no more: the gun is then worked out from what the entity holds
			String gun = buf.readableBytes() >= 2 ? buf.readUtf() : null;
			return new GunAnimPayload(entityId, kind, ticks, gun != null && !gun.isEmpty() ? gun : null);
		}
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
