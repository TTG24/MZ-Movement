package com.mzcod.tacticalmovement.client.cosmetics.physics;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mzcod.tacticalmovement.client.cutscene.body.BodyRig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Draws the debug figure (Figure) on the body: the torso's front, back and sides as a fine grid in the player's own skin
 * (and its outer jacket layer), every point moved where the figure puts it (Figure.body: the bust and the seat, round and
 * wrapping onto the sides), standing just proud of the torso box so its flat faces never show through. Each frame every
 * grid point is worked out once and the lighting comes from its neighbours, so the grid can be fine (a quarter pixel)
 * and still cheap; cells the figure leaves flat are not drawn (the body's own box is there).
 */
public final class FigureLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	/** Grid step (pixels) over the faces when the skin shows: an eighth of a pixel, so the curves are smooth (about 19,000
	 * points, some 0.35 ms a frame; only the local player has the figure). Under clothes it cannot be seen, so a coarse
	 * half-pixel grid does there. */
	private static final float FINE = 0.125F, COARSE = 0.5F;
	/** Drawn this far off the flat face (pixels), so the bumps' flat edges never fight with it. */
	private static final float PROUD = 0.02F;
	/** How much smaller (pixels) the figure is drawn under a cloth shirt or pants (as PlayerRig draws the body). */
	private static final float UNDER_CLOTH_INSET = 0.25F;
	private static final Vector3f V = new Vector3f();
	private static final Vector3f P = new Vector3f();
	private static final Vector3f N = new Vector3f();

	public FigureLayer(RenderLayerParent<AvatarRenderState, PlayerModel> renderer) {
		super(renderer);
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
		if (!Figure.active(state.id) || state.isInvisible) {
			return;
		}
		PlayerModel body = getParentModel();
		poseStack.pushPose();
		body.root().translateAndRotate(poseStack);
		body.body.translateAndRotate(poseStack);
		// The soft parts follow the chest, in the world, and bounce with each step
		Matrix4f m = poseStack.last().pose();
		Vec3 cam = Minecraft.getInstance().gameRenderer.mainCamera().position();
		m.transformPosition(0, 6.0F / 16, 0, V);
		float px = (float) (V.x + cam.x), py = (float) (V.y + cam.y), pz = (float) (V.z + cam.z);
		Vector3f r = m.transformDirection(-1, 0, 0, new Vector3f()).normalize();
		Vector3f u = m.transformDirection(0, -1, 0, new Vector3f()).normalize();
		Vector3f f = m.transformDirection(0, 0, -1, new Vector3f()).normalize();
		Figure.update(System.nanoTime(), px, py, pz, r.x, r.y, r.z, u.x, u.y, u.z, f.x, f.y, f.z, state.walkAnimationPos,
			state.walkAnimationSpeed);

		Identifier skin = state.skin.body().texturePath();
		// Under a cloth shirt or pants the figure is drawn a little smaller and without the outer layer, as the body is
		// (PlayerRig), so a fitted garment never shows the skin through it
		boolean covered = GarmentPhysics.wearsCloth(state, true) || GarmentPhysics.wearsCloth(state, false);
		boolean jacket = state.showJacket && !covered;
		float base = covered ? -UNDER_CLOTH_INSET : 0;
		if (!Figure.hasFigure()) {
			poseStack.popPose();
			return;
		}
		Grid skinGrid = (covered ? SKIN_COVERED : SKIN).build(base);
		Grid jacketGrid = jacket ? JACKET.build(0.25F) : null;
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(skin), (pose, vc) -> {
			skinGrid.draw(pose, vc, light, 20);
			if (jacketGrid != null) {
				jacketGrid.draw(pose, vc, light, 36);
			}
		});
		poseStack.popPose();
	}

	/** The torso's four faces in the figure's convention: x toward the wearer's right, z toward the back. */
	private static final int FRONT = 0, BACK = 1, RIGHT = 2, LEFT = 3;
	private static final Grid SKIN = new Grid(FINE), JACKET = new Grid(FINE), SKIN_COVERED = new Grid(COARSE);

	/** One layer's grid over the four faces: positions (the part's frame, pixels), normals and whether the figure moved each
	 * point, worked out once a frame. */
	private static final class Grid {
		private final float[][] px = new float[4][], py = new float[4][], pz = new float[4][];
		private final float[][] nx = new float[4][], ny = new float[4][], nz = new float[4][];
		private final boolean[][] moved = new boolean[4][];
		private final float[] out = new float[3];
		private final float step;
		private final int rows;

		Grid(float step) {
			this.step = step;
			this.rows = Math.round(12 / step) + 1;
			for (int f = 0; f < 4; f++) {
				int n = cols(f) * rows;
				px[f] = new float[n];
				py[f] = new float[n];
				pz[f] = new float[n];
				nx[f] = new float[n];
				ny[f] = new float[n];
				nz[f] = new float[n];
				moved[f] = new boolean[n];
			}
		}

		/** Columns of face f: across the front and back x -4..4, across a side z -2..2. */
		int cols(int f) {
			return Math.round((f <= BACK ? 8 : 4) / step) + 1;
		}

		/** Across-face coordinate of column c: the front runs from the wearer's right (x 4) to left, the back from left to
		 * right, the right side from the back (z 2) to the front, the left side from the front to the back; so each face's
		 * texture u grows with c. */
		float across(int f, int c) {
			float a = c * step;
			return switch (f) {
				case FRONT -> 4 - a;
				case BACK -> -4 + a;
				case RIGHT -> 2 - a;
				default -> -2 + a;
			};
		}

		/** Works the grid out for a layer inflate pixels off the torso box (negative: smaller, under cloth). */
		Grid build(float inflate) {
			float grow = inflate + PROUD;
			for (int f = 0; f < 4; f++) {
				int cols = cols(f);
				for (int r = 0; r < rows; r++) {
					float row = r * step;
					for (int c = 0; c < cols; c++) {
						float a = across(f, c);
						float x = f == FRONT || f == BACK ? a : f == RIGHT ? 4 : -4;
						float z = f == FRONT ? -2 : f == BACK ? 2 : a;
						Figure.body(x, row, z, out);
						int i = r * cols + c;
						moved[f][i] = out[0] != x || out[1] != row || out[2] != z;
						// grown the way the box's outer layer grows, so the faces still meet at the corners
						float gx = f <= BACK ? x / 4 * grow : Math.signum(x) * grow;
						float gz = f <= BACK ? Math.signum(z) * grow : z / 2 * grow;
						px[f][i] = -(out[0] + gx); // the part's frame has the wearer's right at -x
						py[f][i] = out[1];
						pz[f][i] = out[2] + gz;
					}
				}
				// normals from the neighbours, pointing out of the body
				float ox = f == RIGHT ? -1 : f == LEFT ? 1 : 0, oz = f == FRONT ? -1 : f == BACK ? 1 : 0;
				for (int r = 0; r < rows; r++) {
					int r0 = Math.max(0, r - 1), r1 = Math.min(rows - 1, r + 1);
					for (int c = 0; c < cols; c++) {
						int c0 = Math.max(0, c - 1), c1 = Math.min(cols - 1, c + 1);
						int a0 = r * cols + c0, a1 = r * cols + c1, b0 = r0 * cols + c, b1 = r1 * cols + c;
						float ux = px[f][a1] - px[f][a0], uy = py[f][a1] - py[f][a0], uz = pz[f][a1] - pz[f][a0];
						float wx = px[f][b1] - px[f][b0], wy = py[f][b1] - py[f][b0], wz = pz[f][b1] - pz[f][b0];
						float qx = uy * wz - uz * wy, qy = uz * wx - ux * wz, qz = ux * wy - uy * wx;
						if (qx * ox + qz * oz < 0) {
							qx = -qx;
							qy = -qy;
							qz = -qz;
						}
						float len = (float) Math.sqrt(qx * qx + qy * qy + qz * qz);
						int i = r * cols + c;
						if (len > 1e-6F) {
							nx[f][i] = qx / len;
							ny[f][i] = qy / len;
							nz[f][i] = qz / len;
						} else {
							nx[f][i] = ox;
							ny[f][i] = 0;
							nz[f][i] = oz;
						}
					}
				}
			}
			return this;
		}

		/** Draws the cells the figure moved, skinned like the torso box (front u 20..28, back u 32..40, right side u 16..20,
		 * left side u 28..32; v = v0 + row). */
		void draw(PoseStack.Pose pose, VertexConsumer vc, int light, float v0) {
			for (int f = 0; f < 4; f++) {
				int cols = cols(f);
				float u0 = f == FRONT ? 20 : f == BACK ? 32 : f == RIGHT ? 16 : 28;
				for (int r = 0; r + 1 < rows; r++) {
					for (int c = 0; c + 1 < cols; c++) {
						int i00 = r * cols + c, i01 = i00 + 1, i10 = i00 + cols, i11 = i10 + 1;
						if (!moved[f][i00] && !moved[f][i01] && !moved[f][i10] && !moved[f][i11]) {
							continue;
						}
						vertex(pose, vc, light, f, i00, u0 + c * step, v0 + r * step);
						vertex(pose, vc, light, f, i01, u0 + (c + 1) * step, v0 + r * step);
						vertex(pose, vc, light, f, i11, u0 + (c + 1) * step, v0 + (r + 1) * step);
						vertex(pose, vc, light, f, i10, u0 + c * step, v0 + (r + 1) * step);
					}
				}
			}
		}

		private void vertex(PoseStack.Pose pose, VertexConsumer vc, int light, int f, int i, float u, float v) {
			FigureLayer.vertex(pose, vc, light, px[f][i], py[f][i], pz[f][i], nx[f][i], ny[f][i], nz[f][i], u, v);
		}
	}

	private static void vertex(PoseStack.Pose pose, VertexConsumer vc, int light, float lx, float ly, float lz, float nx, float ny, float nz,
		float u, float v) {
		N.set(nx, ny, nz).normalize();
		// the torso narrows at the waist in human mode: the figure on it narrows the same way
		lx *= BodyRig.waistWidth(ly);
		lz *= BodyRig.waistDepth(ly);
		pose.pose().transformPosition(lx / 16, ly / 16, lz / 16, P);
		pose.transformNormal(N.x, N.y, N.z, N);
		vc.addVertex(P.x, P.y, P.z, 0xFFFFFFFF, u / 64.0F, v / 64.0F, OverlayTexture.NO_OVERLAY, light, N.x, N.y, N.z);
	}
}
