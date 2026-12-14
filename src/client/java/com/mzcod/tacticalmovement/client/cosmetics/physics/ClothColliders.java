package com.mzcod.tacticalmovement.client.cosmetics.physics;

/**
 * Everything the cloth can bump into during one frame: the wearer's body shapes and the world blocks around them.
 * The caller refills the shapes every frame from the posed player model, so all storage is fixed-capacity and
 * reused: collide() must not allocate, or the cloth would cause garbage every tick. Pure Java on purpose: the
 * solver runs per point per step and must not depend on the game being loaded.
 */
public final class ClothColliders implements ClothSim.Collider {
	/** A posed player (torso, head, two arms, two legs, plus slack) never needs more shapes than this. */
	public static final int MAX_SHAPES = 12;
	/** The widest shape is a box: centre, three axes, three half sizes = 15 floats. Slots are fixed-size. */
	private static final int STRIDE = 15;

	private static final int BOX = 0;
	private static final int CAPSULE = 1;
	private static final int SPHERE = 2;
	private static final int PLANE = 3;

	// Block push-out faces, in tie-break order: 0=-X 1=+X 2=-Y 3=+Y 4=-Z 5=+Z.
	private static final int[] FACE_DX = {-1, 1, 0, 0, 0, 0};
	private static final int[] FACE_DY = {0, 0, -1, 1, 0, 0};
	private static final int[] FACE_DZ = {0, 0, 0, 0, -1, 1};

	private final int[] kind = new int[MAX_SHAPES];
	private final float[] shape = new float[MAX_SHAPES * STRIDE];
	private int count;

	// Scratch for the block push-out, reused per point so collide() stays allocation-free.
	private final float[] faceDepth = new float[6];

	private Blocks blocks;
	private float originX, originY, originZ;

	private float margin = 0.02f;
	private float friction = 0.3f;

	/** What the world looks like to the cloth: block coordinates, not cloth coordinates. */
	public interface Blocks {
		boolean solid(int bx, int by, int bz);
	}

	/** Drops every body shape. Call once per frame, before adding the new shapes. Blocks are kept. */
	public void clear() {
		count = 0;
	}

	public void margin(float margin) {
		this.margin = margin;
	}

	public void friction(float friction) {
		this.friction = friction;
	}

	/**
	 * Points the world blocks at the cloth. The cloth's coordinates are relative to the origin the caller picks,
	 * so a point's block is floor(origin + point); pass null for no world collision (e.g. in the dressing room).
	 */
	public void setBlocks(Blocks blocks, float originX, float originY, float originZ) {
		this.blocks = blocks;
		this.originX = originX;
		this.originY = originY;
		this.originZ = originZ;
	}

	/**
	 * An oriented box: centre, three unit axes (a, b, c) and the half sizes along them. The caller pads the
	 * half sizes for clothing thickness; the collider adds {@code margin} on top of that.
	 */
	public void addBox(float cx, float cy, float cz, float ax, float ay, float az, float bx, float by, float bz,
			float cxAxis, float cyAxis, float czAxis, float hx, float hy, float hz) {
		if (count >= MAX_SHAPES) {
			return;
		}
		int o = count * STRIDE;
		kind[count] = BOX;
		shape[o] = cx;
		shape[o + 1] = cy;
		shape[o + 2] = cz;
		shape[o + 3] = ax;
		shape[o + 4] = ay;
		shape[o + 5] = az;
		shape[o + 6] = bx;
		shape[o + 7] = by;
		shape[o + 8] = bz;
		shape[o + 9] = cxAxis;
		shape[o + 10] = cyAxis;
		shape[o + 11] = czAxis;
		shape[o + 12] = hx;
		shape[o + 13] = hy;
		shape[o + 14] = hz;
		count++;
	}

	/** A rounded limb: the segment from (x0,y0,z0) to (x1,y1,z1) swept by a sphere of the given radius. */
	public void addCapsule(float x0, float y0, float z0, float x1, float y1, float z1, float radius) {
		if (count >= MAX_SHAPES) {
			return;
		}
		int o = count * STRIDE;
		kind[count] = CAPSULE;
		shape[o] = x0;
		shape[o + 1] = y0;
		shape[o + 2] = z0;
		shape[o + 3] = x1;
		shape[o + 4] = y1;
		shape[o + 5] = z1;
		shape[o + 6] = radius;
		count++;
	}

	/** A round blob (head, hip padding); cheap special case of the capsule with a zero-length segment. */
	public void addSphere(float x, float y, float z, float radius) {
		if (count >= MAX_SHAPES) {
			return;
		}
		int o = count * STRIDE;
		kind[count] = SPHERE;
		shape[o] = x;
		shape[o + 1] = y;
		shape[o + 2] = z;
		shape[o + 3] = radius;
		count++;
	}

	/**
	 * A half-space: the plane through (px,py,pz) with normal (nx,ny,nz). Points on the negative side (including
	 * ones that crossed to the other side) are pushed back along n to `margin` clear of the plane. The normal is
	 * normalised here; a zero-length normal is ignored (no shape added). Used for the chest wall a cloak must not
	 * flip over the shoulders.
	 */
	public void addPlane(float px, float py, float pz, float nx, float ny, float nz) {
		float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
		if (len < 1e-6f || count >= MAX_SHAPES) {
			return;
		}
		int o = count * STRIDE;
		kind[count] = PLANE;
		shape[o] = px;
		shape[o + 1] = py;
		shape[o + 2] = pz;
		shape[o + 3] = nx / len;
		shape[o + 4] = ny / len;
		shape[o + 5] = nz / len;
		count++;
	}

	/**
	 * Pushes every non-pinned point out of the body shapes and the solid blocks, then bleeds off tangential
	 * motion at the contact (friction), so the cloth drags along a wall instead of sliding forever. Row 0 (the
	 * pinned shoulders) is never touched.
	 */
	@Override
	public void collide(ClothSim cloth) {
		final float[] x = cloth.x, y = cloth.y, z = cloth.z;
		final float[] px = cloth.px, py = cloth.py, pz = cloth.pz;
		final int end = cloth.cols * cloth.rows;
		for (int i = cloth.cols; i < end; i++) {
			float nx = x[i], ny = y[i], nz = z[i];
			boolean hit = false;
			float hnX = 0, hnY = 0, hnZ = 0;

			for (int s = 0; s < count; s++) {
				final int o = s * STRIDE;
				switch (kind[s]) {
					case BOX -> {
						float dx = nx - shape[o], dy = ny - shape[o + 1], dz = nz - shape[o + 2];
						float la = dx * shape[o + 3] + dy * shape[o + 4] + dz * shape[o + 5];
						float lb = dx * shape[o + 6] + dy * shape[o + 7] + dz * shape[o + 8];
						float lc = dx * shape[o + 9] + dy * shape[o + 10] + dz * shape[o + 11];
						float pa = shape[o + 12] + margin - Math.abs(la);
						float pb = shape[o + 13] + margin - Math.abs(lb);
						float pc = shape[o + 14] + margin - Math.abs(lc);
						if (pa > 0 && pb > 0 && pc > 0) {
							// Out along the axis of least penetration: the shortest way to the outside.
							if (pa <= pb && pa <= pc) {
								float target = (la < 0 ? -1 : 1) * (shape[o + 12] + margin);
								float d = target - la;
								nx += shape[o + 3] * d;
								ny += shape[o + 4] * d;
								nz += shape[o + 5] * d;
								hnX = shape[o + 3];
								hnY = shape[o + 4];
								hnZ = shape[o + 5];
							} else if (pb <= pc) {
								float target = (lb < 0 ? -1 : 1) * (shape[o + 13] + margin);
								float d = target - lb;
								nx += shape[o + 6] * d;
								ny += shape[o + 7] * d;
								nz += shape[o + 8] * d;
								hnX = shape[o + 6];
								hnY = shape[o + 7];
								hnZ = shape[o + 8];
							} else {
								float target = (lc < 0 ? -1 : 1) * (shape[o + 14] + margin);
								float d = target - lc;
								nx += shape[o + 9] * d;
								ny += shape[o + 10] * d;
								nz += shape[o + 11] * d;
								hnX = shape[o + 9];
								hnY = shape[o + 10];
								hnZ = shape[o + 11];
							}
							hit = true;
						}
					}
					case CAPSULE -> {
						float ax = shape[o + 3] - shape[o], ay = shape[o + 4] - shape[o + 1], az = shape[o + 5] - shape[o + 2];
						float t = 0;
						float len2 = ax * ax + ay * ay + az * az;
						if (len2 > 0) {
							t = ((nx - shape[o]) * ax + (ny - shape[o + 1]) * ay + (nz - shape[o + 2]) * az) / len2;
							if (t < 0) t = 0;
							else if (t > 1) t = 1;
						}
						float dx = nx - (shape[o] + ax * t), dy = ny - (shape[o + 1] + ay * t), dz = nz - (shape[o + 2] + az * t);
						float reach = shape[o + 6] + margin;
						float dist2 = dx * dx + dy * dy + dz * dz;
						if (dist2 < reach * reach) {
							float dist = (float) Math.sqrt(dist2);
							float ux, uy, uz;
							if (dist > 1e-6f) {
								ux = dx / dist;
								uy = dy / dist;
								uz = dz / dist;
							} else {
								// Point exactly on the axis: cross the segment with the axis it aligns with least,
								// which is always a valid sideways direction.
								float absx = Math.abs(ax), absy = Math.abs(ay), absz = Math.abs(az);
								float sx, sy, sz;
								if (absx <= absy && absx <= absz) {
									sx = 1; sy = 0; sz = 0;
								} else if (absy <= absz) {
									sx = 0; sy = 1; sz = 0;
								} else {
									sx = 0; sy = 0; sz = 1;
								}
								ux = ay * sz - az * sy;
								uy = az * sx - ax * sz;
								uz = ax * sy - ay * sx;
								float n = (float) Math.sqrt(ux * ux + uy * uy + uz * uz);
								if (n < 1e-9f) {
									ux = 1; uy = 0; uz = 0;
								} else {
									ux /= n; uy /= n; uz /= n;
								}
							}
							nx = shape[o] + ax * t + ux * reach;
							ny = shape[o + 1] + ay * t + uy * reach;
							nz = shape[o + 2] + az * t + uz * reach;
							hnX = ux;
							hnY = uy;
							hnZ = uz;
							hit = true;
						}
					}
					case PLANE -> {
						// Normal is already unit length: the signed distance from the plane is the dot product.
						float d = (nx - shape[o]) * shape[o + 3] + (ny - shape[o + 1]) * shape[o + 4] + (nz - shape[o + 2]) * shape[o + 5];
						if (d < margin) {
							float push = margin - d;
							nx += shape[o + 3] * push;
							ny += shape[o + 4] * push;
							nz += shape[o + 5] * push;
							hnX = shape[o + 3];
							hnY = shape[o + 4];
							hnZ = shape[o + 5];
							hit = true;
						}
					}
					default -> {
						float dx = nx - shape[o], dy = ny - shape[o + 1], dz = nz - shape[o + 2];
						float reach = shape[o + 3] + margin;
						float dist2 = dx * dx + dy * dy + dz * dz;
						if (dist2 < reach * reach) {
							float dist = (float) Math.sqrt(dist2);
							float ux, uy, uz;
							if (dist > 1e-6f) {
								ux = dx / dist;
								uy = dy / dist;
								uz = dz / dist;
							} else {
								ux = 1; uy = 0; uz = 0;
							}
							nx = shape[o] + ux * reach;
							ny = shape[o + 1] + uy * reach;
							nz = shape[o + 2] + uz * reach;
							hnX = ux;
							hnY = uy;
							hnZ = uz;
							hit = true;
						}
					}
				}
			}

			if (blocks != null) {
				int bx = (int) Math.floor(originX + nx);
				int by = (int) Math.floor(originY + ny);
				int bz = (int) Math.floor(originZ + nz);
				if (blocks.solid(bx, by, bz)) {
					float fx = originX + nx - bx, fy = originY + ny - by, fz = originZ + nz - bz;
					faceDepth[0] = fx;
					faceDepth[1] = 1 - fx;
					faceDepth[2] = fy;
					faceDepth[3] = 1 - fy;
					faceDepth[4] = fz;
					faceDepth[5] = 1 - fz;
					int tried = 0;
					for (int attempt = 0; attempt < 6; attempt++) {
						int best = -1;
						float bestD = Float.MAX_VALUE;
						for (int f = 0; f < 6; f++) {
							if ((tried & (1 << f)) == 0 && faceDepth[f] < bestD) {
								bestD = faceDepth[f];
								best = f;
							}
						}
						tried |= 1 << best;
						int nbx = bx + FACE_DX[best], nby = by + FACE_DY[best], nbz = bz + FACE_DZ[best];
						if (!blocks.solid(nbx, nby, nbz)) {
							// Out through the nearest free face into the open neighbour block, `margin` clear of it.
							if (best == 0) nx = nbx + 1 - margin - originX;
							else if (best == 1) nx = nbx + margin - originX;
							else if (best == 2) ny = nby + 1 - margin - originY;
							else if (best == 3) ny = nby + margin - originY;
							else if (best == 4) nz = nbz + 1 - margin - originZ;
							else nz = nbz + margin - originZ;
							hnX = FACE_DX[best];
							hnY = FACE_DY[best];
							hnZ = FACE_DZ[best];
							hit = true;
							break;
						}
					}
				}
			}

			if (hit) {
				// Friction: move the previous position toward the new one by `friction` of the sliding-along-the-surface
				// part of the velocity, so the next Verlet step keeps (1 - friction) of the tangential speed and all of
				// the normal speed - the cloth drags on the surface instead of bouncing or sliding forever.
				float vx = nx - px[i], vy = ny - py[i], vz = nz - pz[i];
				float dot = vx * hnX + vy * hnY + vz * hnZ;
				px[i] += friction * (vx - dot * hnX);
				py[i] += friction * (vy - dot * hnY);
				pz[i] += friction * (vz - dot * hnZ);
				x[i] = nx;
				y[i] = ny;
				z[i] = nz;
			}
		}
	}
}