package com.mzcod.tacticalmovement.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

// Server -> client: the Cosmetics plugin's dressing room: what there is to wear, what the player owns, wears and can
// afford. Wire format: the whole message is gzipped UTF-8 JSON (see the plugin's Room class).
public record CosmeticRoomPayload(byte[] data) implements CustomPacketPayload {
	public static final Type<CosmeticRoomPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("mzcosmetics", "room"));
	public static final StreamCodec<RegistryFriendlyByteBuf, CosmeticRoomPayload> STREAM_CODEC = StreamCodec.of(
		(buf, p) -> buf.writeBytes(p.data),
		buf -> {
			byte[] data = new byte[buf.readableBytes()];
			buf.readBytes(data);
			return new CosmeticRoomPayload(data);
		}
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
