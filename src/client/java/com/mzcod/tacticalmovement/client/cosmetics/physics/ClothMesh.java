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

				// The side toward the body: winding a->b->c->d faces the body (seen in game), cloth normal as-is, inner face
				vertex(cloth, prevX, prevY, prevZ, partial, i00, offsetX, offsetY, offsetZ, pose, vc, ui0, v0, light, overlay, 1.0F);
				vertex(cloth, prevX, prevY, prevZ, partial, i01, offsetX, offsetY, offsetZ, pose, vc, ui1, v0, light, overlay, 1.0F);
				vertex(cloth, prevX, prevY, prevZ, partial, i11, offsetX, offsetY, offsetZ, pose, vc, ui1, v1, light, overlay, 1.0F);
				vertex(cloth, prevX, prevY, prevZ, partial, i10, offsetX, offsetY, offsetZ, pose, vc, ui0, v1, light, overlay, 1.0F);
				// The outside, seen from behind: same corners reversed (opposite winding), flipped normal, outer face
				vertex(cloth, prevX, prevY, prevZ, partial, i00, offsetX, offsetY, offsetZ, pose, vc, uo0, v0, light, overlay, -1.0F);
				vertex(cloth, prevX, prevY, prevZ, partial, i10, offsetX, offsetY, offsetZ, pose, vc, uo0, v1, light, overlay, -1.0F);
				vertex(cloth, prevX, prevY, prevZ, partial, i11, offsetX, offsetY, offsetZ, pose, vc, uo1, v1, light, overlay, -1.0F);
				vertex(cloth, prevX, prevY, prevZ, partial, i01, offsetX, offsetY, offsetZ, pose, vc, uo1, v0, light, overlay, -1.0F);
			}
		}
	}

	/** Where across its wing's face (0..1) a point at s (0 = sheet's left edge, 1 = right edge) is, in that wing. */
	private static float wingT(float s, boolean right) {
		float t = right ? (s - 0.5F) * 2.0F : s * 2.0F;
		t = Math.max(0.0F, Math.min(1.0F, t));
		return right && MIRROR_RIGHT_UV ? 1.0F - t : t;
	}

	private static void vertex(ClothSim cloth, float[] prevX, float[] prevY, float[] prevZ, float partial, int i,
			float offsetX, float offsetY, float offsetZ, PoseStack.Pose pose, VertexConsumer vc,
			float u, float v, int light, int overlay, float normalSide) {
		float x = prevX[i] + (cloth.x[i] - prevX[i]) * partial + offsetX;
		float y = prevY[i] + (cloth.y[i] - prevY[i]) * partial + offsetY;
		float z = prevZ[i] + (cloth.z[i] - prevZ[i]) * partial + offsetZ;

		cloth.normal(i, SCRATCH_NORMAL);
		float nx = SCRATCH_NORMAL[0] * normalSide * (FLIP_NORMALS ? -1.0F : 1.0F);
		float ny = SCRATCH_NORMAL[1] * normalSide * (FLIP_NORMALS ? -1.0F : 1.0F);
		float nz = SCRATCH_NORMAL[2] * normalSide * (FLIP_NORMALS ? -1.0F : 1.0F);

		Vector3f pos = pose.pose().transformPosition(x, y, z, SCRATCH_POS);
		Vector3f nor = pose.transformNormal(nx, ny, nz, SCRATCH_NOR);
		// same full-arg addVertex order as GoreChunks/BodyRig: pos -> color -> uv -> overlay -> light -> normal
		vc.addVertex(pos.x, pos.y, pos.z, COLOR, u, v, overlay, light, nor.x, nor.y, nor.z);
	}
}