package com.mzcod.tacticalmovement.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.nio.charset.StandardCharsets;

// Client -> server: the body this player picked in the dressing room (Body: Male / Female, and for Female the Bust and
// Hips sliders, for Male the Muscles slider). Wire format: UTF-8 JSON, the whole message: {"bust": 0..1, "hips": 0..1,
// "muscle": 0..1}: Female sends the slider sizes (each at least 0.05), Male 0 / 0 (the male body); "muscle" (since mod
// 1.9.x / plugin 1.4.0) is the male Muscles slider, sent with either pick; an older plugin ignores it and a missing one is
// kept as it was (0.5 at first). Sent on a pick, on letting go of a slider and on leaving the screen,
// never per slider tick. The Cosmetics plugin (Figures class) checks it, stores it and tells everyone.
public record FigureSizePayload(String json) implements CustomPacketPayload {
	public static final Type<FigureSizePayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("mzcosmetics", "figure"));
	public static final StreamCodec<RegistryFriendlyByteBuf, FigureSizePayload> STREAM_CODEC = StreamCodec.of(
		(buf, p) -> buf.writeBytes(p.json.getBytes(StandardCharsets.UTF_8)),
		buf -> {
			byte[] data = new byte[buf.readableBytes()];
			buf.readBytes(data);
			return new FigureSizePayload(new String(data, StandardCharsets.UTF_8));
		}
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
