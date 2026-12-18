package com.mzcod.tacticalmovement.client.cutscene.body;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/**
 * Which texels of a player's skin are painted, for the outer layer drawn in 3D (PartMesh.emitVoxelWalls): one 64-bit row
 * mask per texture row, 64 rows. Downloaded skins are captured as the game registers them (SkinAlphaCaptureMixin, the
 * processed 64 x 64 image: old 64 x 32 skins already converted); the built-in skins are read once through the resource
 * manager. Nothing readable: null, and the outer layer stays a flat shell.
 */
public final class SkinAlpha {
	private static final Map<Identifier, long[]> MASKS = new ConcurrentHashMap<>();
	private static final long[] NONE = new long[0];

	private SkinAlpha() {
	}

	/** Remembers a skin's painted texels (any thread: the download's). */
	public static void capture(Identifier id, NativeImage image) {
		if (id == null || image == null) {
			return;
		}
		long[] m = mask(image);
		MASKS.put(id, m == null ? NONE : m);
	}

	/** The painted-texel mask of a skin texture, or null when it cannot be read. */
	public static long[] of(Identifier id) {
		if (id == null) {
			return null;
		}
		long[] m = MASKS.get(id);
		if (m == null) {
			m = NONE;
			try (var in = Minecraft.getInstance().getResourceManager().getResourceOrThrow(id).open(); NativeImage image = NativeImage.read(in)) {
				long[] read = mask(image);
				if (read != null) {
					m = read;
				}
			} catch (Exception ignored) {
				// a downloaded skin not captured yet, or no such resource: flat outer layer
			}
			MASKS.put(id, m);
		}
		return m.length == 0 ? null : m;
	}

	/** Whether texel (u, v) is painted in mask m (64 x 64). */
	public static boolean opaque(long[] m, int u, int v) {
		return u >= 0 && u < 64 && v >= 0 && v < 64 && (m[v] >>> u & 1L) != 0;
	}

	private static long[] mask(NativeImage image) {
		if (image.isClosed() || image.getWidth() != 64 || image.getHeight() != 64) {
			return null;
		}
		long[] m = new long[64];
		for (int y = 0; y < 64; y++) {
			long row = 0;
			for (int x = 0; x < 64; x++) {
				// alpha is the top byte whichever channel order the image keeps
				if (image.getPixel(x, y) >>> 24 != 0) {
					row |= 1L << x;
				}
			}
			m[y] = row;
		}
		return m;
	}
}
