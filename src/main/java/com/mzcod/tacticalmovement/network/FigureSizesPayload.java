package com.mzcod.tacticalmovement.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.nio.charset.StandardCharsets;

// Server -> client: players' chosen figure sizes, from the Cosmetics plugin. Wire format: UTF-8 JSON, the whole message:
// {"set": {"<uuid>": [bust, hips, muscle], ...}, "clear": ["<uuid>", ...]} (either part may be missing). The third
// element, muscle (the male Muscles slider, 0..1), came with plugin 1.4.0: older clients read only the first two, and a
// missing one means 0.5. "clear" means the
// player left: back to the default size. Sent to a mod player when they join (everyone's), and to all mod players when
// someone joins, changes theirs or quits.
public record FigureSizesPayload(String json) implements CustomPacketPayload {
	public static final Type<FigureSizesPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("mzcosmetics", "figures"));
	public static final StreamCodec<RegistryFriendlyByteBuf, FigureSizesPayload> STREAM_CODEC = StreamCodec.of(
		(buf, p) -> buf.writeBytes(p.json.getBytes(StandardCharsets.UTF_8)),
		buf -> {
			byte[] data = new byte[buf.readableBytes()];
			buf.readBytes(data);
			return new FigureSizesPayload(new String(data, StandardCharsets.UTF_8));
		}
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
