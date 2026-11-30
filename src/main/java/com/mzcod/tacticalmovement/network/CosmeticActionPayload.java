package com.mzcod.tacticalmovement.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.nio.charset.StandardCharsets;

// Client -> server: something done in the dressing room (buy, wear, take off). Wire format: UTF-8 JSON, the whole
// message (see the Cosmetics plugin's Room class). The server checks everything again.
public record CosmeticActionPayload(String json) implements CustomPacketPayload {
	public static final Type<CosmeticActionPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("mzcosmetics", "action"));
	public static final StreamCodec<RegistryFriendlyByteBuf, CosmeticActionPayload> STREAM_CODEC = StreamCodec.of(
		(buf, p) -> buf.writeBytes(p.json.getBytes(StandardCharsets.UTF_8)),
		buf -> {
			byte[] data = new byte[buf.readableBytes()];
			buf.readBytes(data);
			return new CosmeticActionPayload(new String(data, StandardCharsets.UTF_8));
		}
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
