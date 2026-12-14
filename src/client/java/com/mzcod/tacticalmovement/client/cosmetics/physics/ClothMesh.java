package com.mzcod.tacticalmovement.client.cosmetics.physics;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import org.joml.Vector3f;

/**
 * Draws a {@link ClothSim} sheet with the elytra-layout cloak texture.
 *
 * <p>Each grid cell is emitted as two quads (outer face + inner face with
 * opposite winding and flipped normal) so the cloth reads correctly from both
 * sides even though the render type does not cull. Positions are the
 * solver's interpolated points plus a caller-provided offset (cloth origin
 * minus camera); the pose stack must NOT already be translated to the entity.
 */
public final class ClothMesh {
	private ClothMesh() {
	}

	// --- elytra texture geometry (64x32 sheet, both wings sample the 10x20x2 box at texOffs(22, 0)) ---
	// Derived from the decompiled ElytraModel + ModelPart.Cube unwrap:
	// SOUTH face (outer, +z, seen from behind) = u[36,46] v[2,22]; NORTH face (inner, toward body) = u[24,34] v[2,22].
	// Grow deformation (1.0) pads the 3D box only, never the UV rectangles, in this version.
	// Adjust these pixel rectangles after a visual test if the wings look off.
	private static final int TEX_W = 64;
	private static final int TEX_H = 32;
	private static final float OUTER_U0 = 36.0F;
	private static final float OUTER_U1 = 46.0F;
	private static final float INNER_U0 = 24.0F;
	private static final float INNER_U1 = 34.0F;
	private static final float FACE_V0 = 2.0F;
	private static final float FACE_V1 = 22.0F;

	// Vanilla right_wing is built with .mirror(), so its face texture is u-flipped;
	// mirror the right half of the sheet the same way. Set false if the right wing reads backwards.
	private static final boolean MIRROR_RIGHT_UV = true;
	// cloth.normal() convention is owned by the solver author; if the lit side is wrong
	// (inside looks like the outside under the sun), flip this.
	private static final boolean FLIP_NORMALS = false;

	private static final int COLOR = 0xFFFFFFFF;

	// Reused every frame so rendering allocates nothing beyond the submit itself.
	private static final Vector3f SCRATCH_POS = new Vector3f();
	private static final Vector3f SCRATCH_NOR = new Vector3f();
	private static final float[] SCRATCH_NORMAL = new float[3];

	/**
	 * Submits the cloth for this frame.
	 *
	 * @param cloth     simulated sheet; index i = row * cols + col, row 0 = pinned top, col 0 = wearer's left seen from behind
	 * @param prevX/Y/Z previous-step positions in blocks, for lerping with {@code partial}
	 * @param partial   render tick delta in [0, 1]
	 * @param offsetX/Y/Z cloth origin minus camera, in blocks; the pose stack is NOT entity-translated
	 * @param texture   cloak wing texture (64x32 elytra layout)
	 */
	public static void submit(ClothSim cloth, float[] prevX, float[] prevY, float[] prevZ, float partial,
			float offsetX, float offsetY, float offsetZ, PoseStack poseStack, SubmitNodeCollector collector,
			Identifier texture, int light, int overlay) {
		// Culled: each side is its own quad (outer and inner face), drawn in the same place, so only the one facing the
		// camera may show (unculled, the two fought and the inner face won everywhere)
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutoutCull(texture),
				(pose, vc) -> draw(cloth, prevX, prevY, prevZ, partial, offsetX, offsetY, offsetZ, pose, vc, light, overlay));
	}

	private static void draw(ClothSim cloth, float[] prevX, float[] prevY, float[] prevZ, float partial,
			float offsetX, float offsetY, float offsetZ, PoseStack.Pose pose, VertexConsumer vc, int light, int overlay) {
		int cols = cloth.cols;
		int rows = cloth.rows;
		float invCols = cols > 1 ? 1.0F / (cols - 1) : 0.0F;
		float invRows = rows > 1 ? 1.0F / (rows - 1) : 0.0F;
		Ctx k = CTX;
		k.cloth = cloth;
		k.prevX = prevX;
		k.prevY = prevY;
		k.prevZ = prevZ;
		k.partial = partial;
		k.ox = offsetX;
		k.oy = offsetY;
		k.oz = offsetZ;
		k.pose = pose;
		k.vc = vc;
		k.light = light;
		k.overlay = overlay;

		for (int r = 0; r + 1 < rows; r++) {
			float v0 = (FACE_V0 + (FACE_V1 - FACE_V0) * (r * invRows)) / TEX_H;
			float v1 = (FACE_V0 + (FACE_V1 - FACE_V0) * ((r + 1) * invRows)) / TEX_H;
			for (int c = 0; c + 1 < cols; c++) {
				int i00 = r * cols + c;
				int i01 = i00 + 1;
				int i10 = i00 + cols;
				int i11 = i10 + 1;

				// The left half of the sheet shows the left wing, the right half the right one; a cell on the seam takes the
				// wing its middle is on, so its corners there use that wing's edge (each corner has its own u).
				boolean right = (c + 0.5F) * invCols > 0.5F;
				float t0 = wingT(c * invCols, right), t1 = wingT((c + 1) * invCols, right);
				float uo0 = (OUTER_U0 + t0 * (OUTER_U1 - OUTER_U0)) / TEX_W, uo1 = (OUTER_U0 + t1 * (OUTER_U1 - OUTER_U0)) / TEX_W;
				float ui0 = (INNER_U0 + t0 * (INNER_U1 - INNER_U0)) / TEX_W, ui1 = (INNER_U0 + t1 * (INNER_U1 - INNER_U0)) / TEX_W;

				// The side toward the body (the cloth normal points at it): half the thickness that way, inner face
				face(k, i00, ui0, v0, HALF, 1.0F);
				face(k, i01, ui1, v0, HALF, 1.0F);
				face(k, i11, ui1, v1, HALF, 1.0F);
				face(k, i10, ui0, v1, HALF, 1.0F);
				// The outside, seen from behind: half the thickness the other way, opposite winding, outer face
				face(k, i00, uo0, v0, -HALF, -1.0F);
				face(k, i10, uo0, v1, -HALF, -1.0F);
				face(k, i11, uo1, v1, -HALF, -1.0F);
				face(k, i01, uo1, v0, -HALF, -1.0F);

				// The cut edges (sides and hem) close the gap between the two faces, in the colour of the outer face's
				// border texels. (The top edge is against the shoulders.)
				if (c == 0) {
					edge(k, i00, i10, i01, uo0, v0, uo0 + (t0 < 0.5F ? TEXEL_U : -TEXEL_U), v1);
				}
				if (c + 2 == cols) {
					edge(k, i01, i11, i00, uo1, v0, uo1 + (t1 < 0.5F ? TEXEL_U : -TEXEL_U), v1);
				}
				if (r + 2 == rows) {
					edge(k, i10, i11, i00, uo0, (FACE_V1 - 1.0F) / TEX_H, uo1, FACE_V1 / TEX_H);
				}
			}
		}
	}

	/** Where across its wing's face (0..1) a point at s (0 = sheet's left edge, 1 = right edge) is, in that wing. */
	private static float wingT(float s, boolean right) {
		float t = right ? (s - 0.5F) * 2.0F : s * 2.0F;
		t = Math.max(0.0F, Math.min(1.0F, t));
		return right && MIRROR_RIGHT_UV ? 1.0F - t : t;
	}

	/** The cloth is drawn this thick (blocks): one pixel, like the rigid cloak's wings. */
	private static final float HALF = 0.5F / 16.0F;
	private static final float TEXEL_U = 1.0F / TEX_W;

	/** What one draw call works with, so the helpers need not pass a dozen arguments (one draw at a time). */
	private static final class Ctx {
		ClothSim cloth;
		float[] prevX, prevY, prevZ;
		float partial, ox, oy, oz;
		PoseStack.Pose pose;
		VertexConsumer vc;
		int light, overlay;
	}

	private static final Ctx CTX = new Ctx();
	private static final float[] EDGE_DIR = new float[3];

	/** A vertex of one face: point i moved along its normal by shift, lit with the normal times normalSide. */
	private static void face(Ctx k, int i, float u, float v, float shift, float normalSide) {
		k.cloth.normal(i, SCRATCH_NORMAL);
		float flip = FLIP_NORMALS ? -1.0F : 1.0F;
		float nx = SCRATCH_NORMAL[0] * flip, ny = SCRATCH_NORMAL[1] * flip, nz = SCRATCH_NORMAL[2] * flip;
		emit(k, i, nx * shift, ny * shift, nz * shift, u, v, nx * normalSide, ny * normalSide, nz * normalSide);
	}

	/**
	 * The strip along the edge from point a to point b, one thickness wide, facing away from the sheet (away from point
	 * inward, a neighbour on the sheet's side). Drawn both ways round: which way is "out" depends on how the cloth folds.
	 */
	private static void edge(Ctx k, int a, int b, int inward, float uA, float vA, float uB, float vB) {
		ClothSim c = k.cloth;
		float dx = c.x[a] - c.x[inward], dy = c.y[a] - c.y[inward], dz = c.z[a] - c.z[inward];
		float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (len < 1e-6F) {
			return;
		}
		EDGE_DIR[0] = dx / len;
		EDGE_DIR[1] = dy / len;
		EDGE_DIR[2] = dz / len;
		float ex = EDGE_DIR[0], ey = EDGE_DIR[1], ez = EDGE_DIR[2];
		// corners: a outer, b outer, b inner, a inner
		edgeCorner(k, a, -HALF, uA, vA, ex, ey, ez);
		edgeCorner(k, b, -HALF, uB, vB, ex, ey, ez);
		edgeCorner(k, b, HALF, uB, vB, ex, ey, ez);
		edgeCorner(k, a, HALF, uA, vA, ex, ey, ez);
		edgeCorner(k, a, HALF, uA, vA, ex, ey, ez);
		edgeCorner(k, b, HALF, uB, vB, ex, ey, ez);
		edgeCorner(k, b, -HALF, uB, vB, ex, ey, ez);
		edgeCorner(k, a, -HALF, uA, vA, ex, ey, ez);
	}

	private static void edgeCorner(Ctx k, int i, float shift, float u, float v, float nx, float ny, float nz) {
		k.cloth.normal(i, SCRATCH_NORMAL);
		float flip = FLIP_NORMALS ? -1.0F : 1.0F;
		emit(k, i, SCRATCH_NORMAL[0] * flip * shift, SCRATCH_NORMAL[1] * flip * shift, SCRATCH_NORMAL[2] * flip * shift, u, v, nx, ny, nz);
	}

	private static void emit(Ctx k, int i, float sx, float sy, float sz, float u, float v, float nx, float ny, float nz) {
		ClothSim cloth = k.cloth;
		float x = k.prevX[i] + (cloth.x[i] - k.prevX[i]) * k.partial + k.ox + sx;
		float y = k.prevY[i] + (cloth.y[i] - k.prevY[i]) * k.partial + k.oy + sy;
		float z = k.prevZ[i] + (cloth.z[i] - k.prevZ[i]) * k.partial + k.oz + sz;
		Vector3f pos = k.pose.pose().transformPosition(x, y, z, SCRATCH_POS);
		Vector3f nor = k.pose.transformNormal(nx, ny, nz, SCRATCH_NOR);
		// same full-arg addVertex order as GoreChunks/BodyRig: pos -> color -> uv -> overlay -> light -> normal
		k.vc.addVertex(pos.x, pos.y, pos.z, COLOR, u, v, k.overlay, k.light, nor.x, nor.y, nor.z);
	}
}