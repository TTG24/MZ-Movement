package com.mzcod.tacticalmovement.client.cosmetics.physics;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import org.joml.Vector3f;

/**
 * Draws a {@link ClothSim} sheet as a loose garment part — a shirt hem or a pants cuff: a flat panel textured
 * with a rectangle of the garment texture, thick enough to read as cloth from both sides.
 *
 * <p>Same technique as {@link ClothMesh} (two faces half a thickness apart with opposite winding so the culled
 * render type shows one from each side, edges closed with strips in the colour of the border texels), with three
 * differences that suit a panel: both faces show the same texture rectangle (a hem is the same cloth inside and
 * out), the rectangle and the thickness come in per call instead of being baked in, and positions are taken
 * straight from the solver with no interpolation, because the caller steps the cloth once per frame and draws
 * right after.
 */
public final class ClothPanelMesh {
	private ClothPanelMesh() {
	}

	private static final int COLOR = 0xFFFFFFFF;

	// Reused every frame so rendering allocates nothing beyond the submit itself.
	private static final Vector3f SCRATCH_POS = new Vector3f();
	private static final Vector3f SCRATCH_NOR = new Vector3f();
	private static final float[] SCRATCH_NORMAL = new float[3];
	private static final float[] EDGE_DIR = new float[3];

	/**
	 * Submits the panel for this frame.
	 *
	 * @param cloth         simulated sheet; index i = row * cols + col, row 0 = pinned at the garment, col 0 = the
	 *                      panel's left as seen from outside the garment
	 * @param offsetX/Y/Z   panel origin minus camera, in blocks; the pose stack is NOT entity-translated
	 * @param texture       the garment's texture
	 * @param u0/v0 .. u1/v1 the rectangle of the texture to show, in 0..1 (already divided by the texture size)
	 * @param mirrorU       swap the rectangle's left and right ends (for a panel whose col 0 is the wearer's right)
	 * @param thicknessPixels how thick the cloth is, in pixels (16 pixels = one block)
	 */
	public static void submit(ClothSim cloth, float offsetX, float offsetY, float offsetZ, PoseStack poseStack,
			SubmitNodeCollector collector, Identifier texture, int light, int overlay,
			float u0, float v0, float u1, float v1, boolean mirrorU, float thicknessPixels) {
		// Culled: each side is its own quad (both faces), drawn in the same place, so only the one facing the camera
		// shows — exactly as in ClothMesh
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutoutCull(texture),
				(pose, vc) -> draw(cloth, offsetX, offsetY, offsetZ, pose, vc, light, overlay,
						u0, v0, u1, v1, mirrorU, thicknessPixels));
	}

	private static void draw(ClothSim cloth, float offsetX, float offsetY, float offsetZ, PoseStack.Pose pose,
			VertexConsumer vc, int light, int overlay, float u0, float v0, float u1, float v1, boolean mirrorU,
			float thicknessPixels) {
		int cols = cloth.cols;
		int rows = cloth.rows;
		float invCols = cols > 1 ? 1.0F / (cols - 1) : 0.0F;
		float invRows = rows > 1 ? 1.0F / (rows - 1) : 0.0F;
		// mirrorU swaps which end of the rectangle col 0 lands on
		float uA = mirrorU ? u1 : u0;
		float uB = mirrorU ? u0 : u1;
		// The edge strips sample just inside the rectangle's border (1% of it), so they take the border texels' colour
		float du = (uB - uA) * 0.01F;
		float dv = (v1 - v0) * 0.01F;

		Ctx k = CTX;
		k.cloth = cloth;
		k.ox = offsetX;
		k.oy = offsetY;
		k.oz = offsetZ;
		k.pose = pose;
		k.vc = vc;
		k.light = light;
		k.overlay = overlay;
		// pixels -> blocks is /16, and the faces sit half the thickness on each side of the sheet
		k.half = thicknessPixels / 32.0F;

		for (int r = 0; r + 1 < rows; r++) {
			float vr0 = v0 + (v1 - v0) * (r * invRows);
			float vr1 = v0 + (v1 - v0) * ((r + 1) * invRows);
			for (int c = 0; c + 1 < cols; c++) {
				int i00 = r * cols + c;
				int i01 = i00 + 1;
				int i10 = i00 + cols;
				int i11 = i10 + 1;
				float uc0 = uA + (uB - uA) * (c * invCols);
				float uc1 = uA + (uB - uA) * ((c + 1) * invCols);

				// Both faces show the same rectangle. The face toward the cloth normal and the one away from it wind
				// opposite ways, so the culled render type shows one of them from each side.
				face(k, i00, uc0, vr0, k.half, 1.0F);
				face(k, i01, uc1, vr0, k.half, 1.0F);
				face(k, i11, uc1, vr1, k.half, 1.0F);
				face(k, i10, uc0, vr1, k.half, 1.0F);
				face(k, i00, uc0, vr0, -k.half, -1.0F);
				face(k, i10, uc0, vr1, -k.half, -1.0F);
				face(k, i11, uc1, vr1, -k.half, -1.0F);
				face(k, i01, uc1, vr0, -k.half, -1.0F);

				// The cut edges (sides and hem) close the gap between the two faces, in the colour of the rectangle's
				// border texels. (The top edge is against the garment.)
				if (c == 0) {
					edge(k, i00, i10, i01, uc0 + du, vr0, uc0 + du, vr1);
				}
				if (c + 2 == cols) {
					edge(k, i01, i11, i00, uc1 - du, vr0, uc1 - du, vr1);
				}
				if (r + 2 == rows) {
					edge(k, i10, i11, i00, uc0, vr1 - dv, uc1, vr1 - dv);
				}
			}
		}
	}

	/** What one draw call works with, so the helpers need not pass a dozen arguments (one draw at a time). */
	private static final class Ctx {
		ClothSim cloth;
		float ox, oy, oz;
		float half;
		PoseStack.Pose pose;
		VertexConsumer vc;
		int light, overlay;
	}

	private static final Ctx CTX = new Ctx();

	/** A vertex of one face: point i moved along its normal by shift, lit with the normal times normalSide. */
	private static void face(Ctx k, int i, float u, float v, float shift, float normalSide) {
		k.cloth.normal(i, SCRATCH_NORMAL);
		float nx = SCRATCH_NORMAL[0], ny = SCRATCH_NORMAL[1], nz = SCRATCH_NORMAL[2];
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
		edgeCorner(k, a, -k.half, uA, vA, ex, ey, ez);
		edgeCorner(k, b, -k.half, uB, vB, ex, ey, ez);
		edgeCorner(k, b, k.half, uB, vB, ex, ey, ez);
		edgeCorner(k, a, k.half, uA, vA, ex, ey, ez);
		edgeCorner(k, a, k.half, uA, vA, ex, ey, ez);
		edgeCorner(k, b, k.half, uB, vB, ex, ey, ez);
		edgeCorner(k, b, -k.half, uB, vB, ex, ey, ez);
		edgeCorner(k, a, -k.half, uA, vA, ex, ey, ez);
	}

	private static void edgeCorner(Ctx k, int i, float shift, float u, float v, float nx, float ny, float nz) {
		k.cloth.normal(i, SCRATCH_NORMAL);
		emit(k, i, SCRATCH_NORMAL[0] * shift, SCRATCH_NORMAL[1] * shift, SCRATCH_NORMAL[2] * shift, u, v, nx, ny, nz);
	}

	private static void emit(Ctx k, int i, float sx, float sy, float sz, float u, float v, float nx, float ny, float nz) {
		ClothSim cloth = k.cloth;
		// No interpolation: the caller steps the cloth once per frame and draws right after, so the solver's current
		// positions are this frame's
		float x = cloth.x[i] + k.ox + sx;
		float y = cloth.y[i] + k.oy + sy;
		float z = cloth.z[i] + k.oz + sz;
		Vector3f pos = k.pose.pose().transformPosition(x, y, z, SCRATCH_POS);
		Vector3f nor = k.pose.transformNormal(nx, ny, nz, SCRATCH_NOR);
		// same full-arg addVertex order as ClothMesh: pos -> color -> uv -> overlay -> light -> normal
		k.vc.addVertex(pos.x, pos.y, pos.z, COLOR, u, v, k.overlay, k.light, nor.x, nor.y, nor.z);
	}
}