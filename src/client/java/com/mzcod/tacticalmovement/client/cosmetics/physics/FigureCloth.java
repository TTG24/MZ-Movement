package com.mzcod.tacticalmovement.client.cosmetics.physics;

/**
 * Cloth for one garment part (a shirt's torso or sleeve, a pants leg) on a female figure player, close up. The rest surface
 * is the figure's own mesh layer exactly as it is drawn rigid (the same PartMesh, heights, bounce, detail and Section /
 * LimbBlend placement and offset): BodyRig hands every placed grid point to {@link #placed} while it draws the layer. A
 * coarse SkinCloth grid (about one node per 1.5 px, its rest points some of those placed grid points) is simulated in the
 * world, and each drawn point is moved by the cloth's displacement from its rest point, interpolated from the nodes round it.
 *
 * <p>No clipping, by construction: a drawn point never ends up inside its own rest layer (the displacement's part along the
 * rest normal is never negative), so the shirt (0.75 px out) stays outside the pants' layer (0.5) and both stay outside the
 * skin's layers (0 and 0.25), whatever the cloth does. The cloth may not widen the part sideways either (the arms hang
 * against the torso's sides and the thighs against each other), nor slide far along the part (a hem dropping below the torso
 * would meet a striding thigh, a cuff bouncing up would bare the skin).
 *
 * <p>The displacement drawn is the one the cloth had after the previous frame's step (applied to this frame's rest points):
 * the rest points are only known while the layer is drawn. One frame of lag in the cloth's own sway does not show; the
 * clamps above hold against this frame's surface. Pure Java (no Minecraft types), so tools/cloth-tests can run it.
 *
 * <p>Order of use each frame: {@link #prepare} (world to pose matrix), the layer's draw (BodyRig calls {@link #begin} and
 * {@link #placed}), then {@link #finish} (pose to world, the step or snap). Render thread only; no allocation per frame
 * except when the mesh's grid size changes.
 */
public final class FigureCloth {
	/** About one cloth node per this many pixels round and down the part. */
	private static final float NODE_PX = 1.5F;
	/** How far (pixels) the cloth may push a part out sideways, and slide along it. */
	private static final float SIDE_PX = 0.15F, SLIDE_PX = 0.35F;
	/** A shirt's torso is tight over the bust: its looseness eases in between these rows (pixels down). The bust's real
	 * span (FigureSurface): rows ~1.4 to ~8.6, its apex (the sagging lobes' fullest point) at ~4.55 -- tight from the
	 * shoulders through the apex (the shirt rests on the bust at its fullest), easing loose across the bust's underside
	 * and hanging free below it. */
	private static final float SHIRT_LOOSE_FROM = 4.55F, SHIRT_LOOSE_TO = 8.6F;
	/** A pants leg is glued at its top (the seam onto the pants' torso layer, the seat) and eases loose over these rows. */
	private static final float LEG_GLUED_TO = 1F, LEG_LOOSE_TO = 4F;
	/** Pant legs: sway relative to the leg dies three times as fast as other cloth's, and they hang closer (as the box path's). */
	private static final float LEG_RELATIVE_DAMPING = 30F, LEG_FIT = 0.7F;
	private static final float PX = 1 / 16F;

	private final GarmentFit.Piece piece;
	private final GarmentFit.Fit fit;
	private final float stiffness, perimeterPx, lengthPx;
	private final int hem;

	/** The fine grid (the mesh's ring and rows) this was set up for, and the coarse one. */
	private int ring = -1, rows = -1, cols, crows;
	private int[] colFine, rowFine, kc0, rj0, fineColNode, fineRowNode;
	private float[] kt, ru;
	public SkinCloth sim;
	/** Per node, pose space: rest point and normal (this frame's), the part-local x (which side it is on); the displacement to
	 * draw (pose) and the one left by the last step (world). */
	private float[] restP, restN, localX, dPose, dWorld, rowPx;
	/** The edge rows' part-local points and drawn displacements, for the caps (which BodyRig places after the grid). */
	private float[] edgeLocal, edgeD;
	private final float[] edgeMean = new float[6];
	private int count, capCursor;
	private boolean fresh = true;
	/** Whether the last draw placed the whole grid (else the step is skipped and the cloth snaps next time). */
	private boolean complete;
	/** The cloth's origin block in the world (see GarmentPhysics.Tube) and its last step (ns). */
	public double ox, oy, oz;
	public boolean placed;
	public long lastStep;
	private final float[] w2p = new float[9];

	public FigureCloth(GarmentFit.Piece piece, GarmentFit.Fit fit, float stiffness, int hemPixels, float perimeterPx, float lengthPx) {
		this.piece = piece;
		this.fit = fit;
		this.stiffness = stiffness;
		this.hem = hemPixels;
		this.perimeterPx = perimeterPx;
		this.lengthPx = lengthPx;
	}

	/** Drops the cloth's displacement: the next draw is the rigid layer, and the next finish snaps (a gap, a teleport). */
	public void forget() {
		fresh = true;
	}

	/** Before the draw: the displacement to draw this frame, the last step's turned into pose space (worldToPose: a 3x3
	 * matrix, row major). */
	public void prepare(float[] worldToPose) {
		System.arraycopy(worldToPose, 0, w2p, 0, 9);
		count = 0;
		capCursor = 0;
		complete = false;
		if (sim == null) {
			return;
		}
		for (int i = 0, n = cols * crows; i < n; i++) {
			int k = i * 3;
			float x = dWorld[k], y = dWorld[k + 1], z = dWorld[k + 2];
			dPose[k] = w2p[0] * x + w2p[1] * y + w2p[2] * z;
			dPose[k + 1] = w2p[3] * x + w2p[4] * y + w2p[5] * z;
			dPose[k + 2] = w2p[6] * x + w2p[7] * y + w2p[8] * z;
		}
	}

	/** BodyRig, before it places a layer's grid: the mesh's ring size and row count. A new size sets the cloth up afresh. */
	public void begin(int meshRing, int meshRows) {
		count = 0;
		capCursor = 0;
		if (meshRing != ring || meshRows != rows) {
			setUp(meshRing, meshRows);
		}
	}

	private void setUp(int meshRing, int meshRows) {
		ring = Math.max(3, meshRing);
		rows = Math.max(2, meshRows);
		cols = Math.max(6, Math.min(ring, Math.round(perimeterPx / NODE_PX)));
		crows = Math.max(2, Math.min(rows, Math.round(lengthPx / NODE_PX) + 1));
		colFine = new int[cols];
		for (int c = 0; c < cols; c++) {
			colFine[c] = Math.round((float) c * ring / cols);
		}
		rowFine = new int[crows];
		for (int j = 0; j < crows; j++) {
			rowFine[j] = Math.round((float) j * (rows - 1) / (crows - 1));
		}
		kc0 = new int[ring];
		kt = new float[ring];
		fineColNode = new int[ring];
		java.util.Arrays.fill(fineColNode, -1);
		for (int c = 0; c < cols; c++) {
			int a = colFine[c], b = c + 1 < cols ? colFine[c + 1] : ring;
			fineColNode[a] = c;
			for (int k = a; k < b; k++) {
				kc0[k] = c;
				kt[k] = (float) (k - a) / (b - a);
			}
		}
		rj0 = new int[rows];
		ru = new float[rows];
		fineRowNode = new int[rows];
		java.util.Arrays.fill(fineRowNode, -1);
		for (int j = 0; j < crows; j++) {
			fineRowNode[rowFine[j]] = j;
		}
		for (int j = 0; j + 1 < crows; j++) {
			int a = rowFine[j], b = rowFine[j + 1];
			for (int r = a; r <= b; r++) {
				rj0[r] = j;
				ru[r] = b > a ? (float) (r - a) / (b - a) : 0;
			}
		}
		int n = cols * crows;
		sim = new SkinCloth(cols, crows, true);
		restP = new float[n * 3];
		restN = new float[n * 3];
		localX = new float[n];
		dPose = new float[n * 3];
		dWorld = new float[n * 3];
		rowPx = new float[crows];
		edgeLocal = new float[2 * ring * 3];
		edgeD = new float[2 * ring * 3];
		for (int j = 0; j < crows; j++) {
			rowPx[j] = lengthPx * rowFine[j] / (rows - 1);
		}
		profile();
		fresh = true;
	}

	/** How loose each node is: the garment's fit, hem or cuffs and stiffness (GarmentFit, as the box path's cloth), held tight
	 * where the figure needs it (over the bust; a leg's top, where it meets the pants' torso layer over the seat). */
	private void profile() {
		GarmentFit.profile(piece, fit, stiffness, hem, lengthPx, cols, crows, rowPx, sim.maxDist, sim.spring);
		for (int j = 0; j < crows; j++) {
			float f = 1;
			if (piece == GarmentFit.Piece.SHIRT_TORSO) {
				f = smooth((rowPx[j] - SHIRT_LOOSE_FROM) / (SHIRT_LOOSE_TO - SHIRT_LOOSE_FROM));
			} else if (piece == GarmentFit.Piece.PANTS_LEG) {
				f = LEG_FIT * smooth((rowPx[j] - LEG_GLUED_TO) / (LEG_LOOSE_TO - LEG_GLUED_TO));
			}
			for (int c = 0; c < cols; c++) {
				sim.maxDist[j * cols + c] *= f;
			}
		}
		if (piece == GarmentFit.Piece.PANTS_LEG) {
			sim.relativeDamping = LEG_RELATIVE_DAMPING;
		}
	}

	private static float smooth(float t) {
		t = t < 0 ? 0 : (t > 1 ? 1 : t);
		return t * t * (3 - 2 * t);
	}

	/**
	 * BodyRig, for every point it places of the layer (the grid row by row, then any caps): x, row, z and the normal are the
	 * part-local point it placed, out its placed point and normal (pose space), which this moves by the cloth.
	 */
	public void placed(float x, float row, float z, float nx, float ny, float nz, float[] out) {
		if (sim == null) {
			return;
		}
		int i = count++;
		if (i < ring * rows) {
			int r = i / ring, k = i - r * ring;
			int jn = fineRowNode[r], cn = fineColNode[k];
			if (jn >= 0 && cn >= 0) {
				int node = jn * cols + cn, q = node * 3;
				restP[q] = out[0];
				restP[q + 1] = out[1];
				restP[q + 2] = out[2];
				restN[q] = out[3];
				restN[q + 1] = out[4];
				restN[q + 2] = out[5];
				localX[node] = x;
			}
			float dx = 0, dy = 0, dz = 0;
			if (!fresh) {
				int c0 = kc0[k], c1 = c0 + 1 == cols ? 0 : c0 + 1, j0 = rj0[r], j1 = Math.min(crows - 1, j0 + 1);
				float t = kt[k], u = ru[r];
				float w00 = (1 - t) * (1 - u), w01 = t * (1 - u), w10 = (1 - t) * u, w11 = t * u;
				int a = (j0 * cols + c0) * 3, b = (j0 * cols + c1) * 3, c = (j1 * cols + c0) * 3, d = (j1 * cols + c1) * 3;
				dx = dPose[a] * w00 + dPose[b] * w01 + dPose[c] * w10 + dPose[d] * w11;
				dy = dPose[a + 1] * w00 + dPose[b + 1] * w01 + dPose[c + 1] * w10 + dPose[d + 1] * w11;
				dz = dPose[a + 2] * w00 + dPose[b + 2] * w01 + dPose[c + 2] * w10 + dPose[d + 2] * w11;
				// never inside the rest layer: no part of the displacement may point into the body
				float mx = out[3], my = out[4], mz = out[5];
				float l2 = mx * mx + my * my + mz * mz;
				if (l2 > 1e-12F) {
					float dot = (dx * mx + dy * my + dz * mz) / l2;
					if (dot < 0) {
						dx -= mx * dot;
						dy -= my * dot;
						dz -= mz * dot;
					}
				}
				if (!Float.isFinite(dx) || !Float.isFinite(dy) || !Float.isFinite(dz)) {
					dx = dy = dz = 0;
				}
				out[0] += dx;
				out[1] += dy;
				out[2] += dz;
			}
			if (r == 0 || r == rows - 1) {
				int e = ((r == 0 ? 0 : ring) + k) * 3;
				edgeLocal[e] = x;
				edgeLocal[e + 1] = row;
				edgeLocal[e + 2] = z;
				edgeD[e] = dx;
				edgeD[e + 1] = dy;
				edgeD[e + 2] = dz;
			}
			if (i == ring * rows - 1) {
				complete = true;
				meanEdges();
			}
			return;
		}
		// a cap: its rim points are the edge rows' own points again (moved the same), its centre moves as the ring's mean
		if (fresh) {
			return;
		}
		int hit = -1;
		for (int tries = 0; tries < 2 * ring; tries++) {
			int e = (capCursor + tries) % (2 * ring);
			int q = e * 3;
			if (edgeLocal[q] == x && edgeLocal[q + 1] == row && edgeLocal[q + 2] == z) {
				hit = e;
				capCursor = (e + 1) % (2 * ring);
				break;
			}
		}
		if (hit >= 0) {
			out[0] += edgeD[hit * 3];
			out[1] += edgeD[hit * 3 + 1];
			out[2] += edgeD[hit * 3 + 2];
			return;
		}
		// the centre: nearer the top row's or the bottom row's ring
		boolean top = Math.abs(row - edgeLocal[1]) <= Math.abs(row - edgeLocal[ring * 3 + 1]);
		int m = top ? 0 : 3;
		out[0] += edgeMean[m];
		out[1] += edgeMean[m + 1];
		out[2] += edgeMean[m + 2];
	}

	private void meanEdges() {
		java.util.Arrays.fill(edgeMean, 0);
		for (int e = 0; e < 2 * ring; e++) {
			int m = e < ring ? 0 : 3;
			edgeMean[m] += edgeD[e * 3] / ring;
			edgeMean[m + 1] += edgeD[e * 3 + 1] / ring;
			edgeMean[m + 2] += edgeD[e * 3 + 2] / ring;
		}
	}

	/**
	 * After the draw: the nodes' rest points into the world (poseToWorld: 3x3 row major and its translation into the cloth's
	 * space, normalMatrix: 3x3 row major), then the cloth snapped (snap) or stepped dt seconds, and the displacement to draw
	 * next frame worked out, clamped.
	 */
	public void finish(float[] poseToWorld, float tx, float ty, float tz, float[] normalMatrix, boolean snap, float dt, ClothSim.Forces forces) {
		if (sim == null || !complete) {
			fresh = true;
			return;
		}
		float[] m = poseToWorld, nm = normalMatrix;
		for (int i = 0, n = cols * crows; i < n; i++) {
			int q = i * 3;
			float x = restP[q], y = restP[q + 1], z = restP[q + 2];
			sim.tx[i] = m[0] * x + m[1] * y + m[2] * z + tx;
			sim.ty[i] = m[3] * x + m[4] * y + m[5] * z + ty;
			sim.tz[i] = m[6] * x + m[7] * y + m[8] * z + tz;
			float a = restN[q], b = restN[q + 1], c = restN[q + 2];
			float wx = nm[0] * a + nm[1] * b + nm[2] * c, wy = nm[3] * a + nm[4] * b + nm[5] * c, wz = nm[6] * a + nm[7] * b + nm[8] * c;
			float l = (float) Math.sqrt(wx * wx + wy * wy + wz * wz);
			if (l > 1e-6F) {
				sim.nx[i] = wx / l;
				sim.ny[i] = wy / l;
				sim.nz[i] = wz / l;
			} else {
				sim.nx[i] = sim.ny[i] = sim.nz[i] = 0;
			}
		}
		if (snap || fresh) {
			sim.snap();
		} else {
			sim.step(dt, forces);
		}
		fresh = false;
		clampDisplacement();
	}

	/** dWorld = the drawn cloth's offset from its rest point, kept from widening the part sideways or sliding far along it. */
	private void clampDisplacement() {
		float side = SIDE_PX * PX, slide = SLIDE_PX * PX;
		for (int j = 0; j < crows; j++) {
			// the part's sideways axis at this row: from its leftmost node to its rightmost (part-local x)
			int cl = 0, cr = 0;
			for (int c = 1; c < cols; c++) {
				int i = j * cols + c;
				if (localX[i] < localX[j * cols + cl]) {
					cl = c;
				}
				if (localX[i] > localX[j * cols + cr]) {
					cr = c;
				}
			}
			int il = j * cols + cl, ir = j * cols + cr;
			float ax = sim.tx[ir] - sim.tx[il], ay = sim.ty[ir] - sim.ty[il], az = sim.tz[ir] - sim.tz[il];
			float al = (float) Math.sqrt(ax * ax + ay * ay + az * az);
			if (al > 1e-6F) {
				ax /= al;
				ay /= al;
				az /= al;
			} else {
				ax = ay = az = 0;
			}
			float halfW = Math.max(1e-3F, 0.5F * (localX[ir] - localX[il]));
			for (int c = 0; c < cols; c++) {
				int i = j * cols + c, q = i * 3;
				float dx = sim.drawX[i] - sim.tx[i], dy = sim.drawY[i] - sim.ty[i], dz = sim.drawZ[i] - sim.tz[i];
				// along the part (down its rows): from the rows above and below
				int up = (j > 0 ? j - 1 : j) * cols + c, dn = (j + 1 < crows ? j + 1 : j) * cols + c;
				float vx = sim.tx[dn] - sim.tx[up], vy = sim.ty[dn] - sim.ty[up], vz = sim.tz[dn] - sim.tz[up];
				float vl = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
				if (vl > 1e-6F) {
					vx /= vl;
					vy /= vl;
					vz /= vl;
					float along = dx * vx + dy * vy + dz * vz;
					float lim = Math.max(-slide, Math.min(slide, along));
					dx -= vx * (along - lim);
					dy -= vy * (along - lim);
					dz -= vz * (along - lim);
				}
				// sideways, out from the part's middle: at most `side` (the outer sides, weighted by how far out the node is)
				float s = localX[i] / halfW;
				if (s > 0.2F || s < -0.2F) {
					float sign = s > 0 ? 1 : -1;
					float out = (dx * ax + dy * ay + dz * az) * sign;
					if (out > side) {
						dx -= ax * sign * (out - side);
						dy -= ay * sign * (out - side);
						dz -= az * sign * (out - side);
					}
				}
				if (!Float.isFinite(dx) || !Float.isFinite(dy) || !Float.isFinite(dz)) {
					dx = dy = dz = 0;
				}
				dWorld[q] = dx;
				dWorld[q + 1] = dy;
				dWorld[q + 2] = dz;
			}
		}
	}

	/** Nodes in the coarse grid (for the cost check). */
	public int nodes() {
		return cols * crows;
	}
}
