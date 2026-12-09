package com.mzcod.tacticalmovement.network;

import com.mzcod.tacticalmovement.TacticalMovement;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// Server -> client: the player's zombies HUD (bottom-right): their own points and their teammates'. Sent by the
// MinecraftZombies plugin (HudMessages) when anything in it changes and once a second; active = false (not in a game)
// hides the panel. Wire format: active byte (0/1), points VarInt, teammate count VarInt, then per teammate: uuid (two
// longs), name (VarInt length + UTF-8), points VarInt, state byte (0 playing, 1 downed, 2 dead).
public record HudPayload(boolean active, int points, List<Mate> mates) implements CustomPacketPayload {
	public static final Type<HudPayload> TYPE = new Type<>(TacticalMovement.id("hud"));
	/** At most this many teammates are read (the rest of a longer list is ignored). */
	public static final int MAX_MATES = 16;
	public static final StreamCodec<RegistryFriendlyByteBuf, HudPayload> STREAM_CODEC = StreamCodec.of(
		(buf, p) -> {
			buf.writeBoolean(p.active);
			buf.writeVarInt(p.points);
			buf.writeVarInt(p.mates.size());
			for (Mate m : p.mates) {
				buf.writeUUID(m.id());
				buf.writeUtf(m.name(), 64);
				buf.writeVarInt(m.points());
				buf.writeByte(m.state());
			}
		},
		buf -> {
			boolean active = buf.readBoolean();
			int points = buf.readVarInt();
			int count = buf.readVarInt();
			List<Mate> mates = new ArrayList<>();
			for (int i = 0; i < count; i++) {
				Mate m = new Mate(buf.readUUID(), buf.readUtf(64), buf.readVarInt(), buf.readByte());
				if (i < MAX_MATES) {
					mates.add(m);
				}
			}
			return new HudPayload(active, points, mates);
		}
	);

	public record Mate(UUID id, String name, int points, int state) {
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
