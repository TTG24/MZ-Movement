import com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile;
import com.mzcod.tacticalmovement.client.cosmetics.physics.ClothSim;
import com.mzcod.tacticalmovement.client.cosmetics.physics.FigureCloth;
import com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSurface;
import com.mzcod.tacticalmovement.client.cosmetics.physics.GarmentFit;
import com.mzcod.tacticalmovement.client.cosmetics.physics.PartMesh;
import com.mzcod.tacticalmovement.client.cosmetics.physics.SectionMapper;

/**
 * Self-check for FigureCloth (the female figure's garment cloth) on the real meshes, offline: a shirt's torso layer (0.75 px),
 * a sleeve (with its cuff cap) and a pants leg are placed on sections that sprint, stop, turn and bob, with the hook called
 * exactly as BodyRig calls it (begin, then every placed point in order, caps after the grid). Checks: no drawn point ever
 * inside its rest layer (so never inside the pants' or skin's layers), nothing NaN, the cuff cap's rim on the moved ring,
 * the cloth really moves, and the cost per frame. Throws on a failure.
 *   javac -d OUT <PartMesh, SectionMapper, BodyProfile, FigureSurface, GarmentFit, SkinCloth, FigureCloth, stub ClothSim, this>
 */
public final class FigureClothCheck {
	static final ClothSim.Forces AIR = new ClothSim.Forces() {
		public float gravityScale() { return 1; }
		public float drag() { return 0.02F; }
		public float windX() { return 0; }
		public float windY() { return 0; }
		public float windZ() { return 0; }
	};
	static final float[] ID = {1, 0, 0, 0, 1, 0, 0, 0, 1};

	public static void main(String[] args) {
		for (float size : new float[] {0.05F, 0.5F, 1F}) {
			PartMesh torso = new PartMesh(8, 4, 12, 0.25F, 0.5F);
			torso.seal(false, true);
			torso.build(BodyProfile.torso(true), new PartMesh.Heights() {
				public float front(float s, float row) { return FigureSurface.bust(s, row, size, 0, 0, 1); }
				public float back(float s, float row) { return FigureSurface.seat(s, row, size, 0, 0, 1); }
			});
			PartMesh arm = new PartMesh(3, 4, 12, 0.5F);
			arm.build(BodyProfile.arm(true, true), null);
			PartMesh leg = new PartMesh(4, 4, 12, 0.25F, 0.5F);
			leg.seal(true, false);
			leg.build(BodyProfile.leg(true, true), new PartMesh.Heights() {
				public float front(float s, float row) { return 0; }
				public float back(float s, float row) { return FigureSurface.seatOnLeg(s, row, true, size, 0, 0, 1); }
			});
			for (GarmentFit.Fit fit : GarmentFit.Fit.values()) {
				run("shirt torso size " + size + " " + fit, torso, 0.75F, true, false, 8, new FigureCloth(GarmentFit.Piece.SHIRT_TORSO, fit, 0.3F, 4, 24, 12), 0);
				run("sleeve size " + size + " " + fit, arm, 0.5F, true, true, 4, new FigureCloth(GarmentFit.Piece.SLEEVE, fit, 0.5F, 0, 14, 12), 0.15F);
				run("pants leg size " + size + " " + fit, leg, 0.5F, false, true, 4, new FigureCloth(GarmentFit.Piece.PANTS_LEG, fit, 0.5F, 3, 16, 12), -0.12F);
			}
		}
		System.out.println("ALL CHECKS PASSED");
	}

	static void run(String name, PartMesh mesh, float offset, boolean capTop, boolean capBottom, float tw, FigureCloth fc, float sideX) {
		SectionMapper mapper = new SectionMapper();
		int ring = mesh.ringSize(), rows = mesh.rows(), n = ring * rows;
		float[] rest = new float[n * 6], drawn = new float[n * 3];
		float[] edge = new float[2 * ring * 3];
		int[] count = new int[1], offRim = new int[1];
		float maxMove = 0;
		long ns = 0, plainNs = 0;
		int frames = 0;
		final float dt = 1 / 60F;
		double px = 0;
		for (int f = 0; f < 900; f++) {
			float t = f * dt;
			// sprint for 5 s with a stride bob and swing, stop dead, then spin on the spot
			float speed = t < 5 ? 5.6F : 0;
			px += speed * dt;
			float yaw = t < 7 ? 0 : (t - 7) * 6;
			float swing = t < 5 ? 0.6F * (float) Math.sin(t * 9) : 0;
			float bob = t < 5 ? 0.05F * (float) Math.sin(t * 18) : 0;
			float[] s = sections((float) px + sideX, 1.4F + bob, 0, yaw, swing, 3);
			mapper.set(s, 3);
			fc.prepare(ID);
			fc.begin(ring, rows);
			count[0] = 0;
			offRim[0] = 0;
			long a = System.nanoTime();
			PartMesh.Placer placer = (x, row, z, nx, ny, nz, out) -> {
				mapper.map(x, row, z, nx, ny, nz, out);
				int i = count[0]++;
				if (i < n) {
					System.arraycopy(out, 0, rest, i * 6, 6);
				}
				fc.placed(x, row, z, nx, ny, nz, out);
				if (i < n) {
					drawn[i * 3] = out[0];
					drawn[i * 3 + 1] = out[1];
					drawn[i * 3 + 2] = out[2];
					int r = i / ring, k = i % ring;
					if (r == 0 || r == rows - 1) {
						int e = ((r == 0 ? 0 : ring) + k) * 3;
						edge[e] = out[0];
						edge[e + 1] = out[1];
						edge[e + 2] = out[2];
					}
				} else if (nx == 0 && nz == 0) {
					// a cap point: a rim point must sit exactly on the moved ring's point (or be the centre)
					boolean onRim = false;
					for (int e = 0; e < 2 * ring; e++) {
						float dx = edge[e * 3] - out[0], dy = edge[e * 3 + 1] - out[1], dz = edge[e * 3 + 2] - out[2];
						if (dx * dx + dy * dy + dz * dz < 1e-12F) {
							onRim = true;
						}
					}
					if (!onRim) {
						// the centre is the one cap point off the ring per cap; anything else is a crack
						offRim[0]++;
					}
				}
			};
			mesh.emitPlaced(offset, capTop, capBottom, 40, 16, tw, placer, (x, y, z, nx, ny, nz, u, v) -> {
			});
			long b = System.nanoTime();
			int caps = (capTop ? 1 : 0) + (capBottom ? 1 : 0);
			if (offRim[0] > caps) {
				throw new AssertionError(name + ": " + offRim[0] + " cap points off the moved ring at frame " + f);
			}
			fc.finish(ID, 0, 0, 0, ID, f == 0, dt, AIR);
			long c = System.nanoTime();
			mesh.emitPlaced(offset, capTop, capBottom, 40, 16, tw, (x, row, z, nx, ny, nz, out) -> mapper.map(x, row, z, nx, ny, nz, out),
				(x, y, z, nx, ny, nz, u, v) -> {
				});
			long d = System.nanoTime();
			if (f >= 300) {
				ns += c - a;
				plainNs += d - c;
				frames++;
			}
			for (int i = 0; i < n; i++) {
				float dx = drawn[i * 3] - rest[i * 6], dy = drawn[i * 3 + 1] - rest[i * 6 + 1], dz = drawn[i * 3 + 2] - rest[i * 6 + 2];
				if (!Float.isFinite(dx) || !Float.isFinite(dy) || !Float.isFinite(dz)) {
					throw new AssertionError(name + ": NaN at frame " + f);
				}
				float mx = rest[i * 6 + 3], my = rest[i * 6 + 4], mz = rest[i * 6 + 5];
				float l = (float) Math.sqrt(mx * mx + my * my + mz * mz);
				float along = (dx * mx + dy * my + dz * mz) / l;
				if (along < -1e-6F) {
					throw new AssertionError(name + ": point " + i + " " + (-along * 16) + " px inside its rest layer at frame " + f);
				}
				float move = (float) Math.sqrt(dx * dx + dy * dy + dz * dz) * 16;
				if (move > 6) {
					throw new AssertionError(name + ": point " + i + " moved " + move + " px");
				}
				maxMove = Math.max(maxMove, move);
			}
		}
		if (maxMove < 0.1F) {
			throw new AssertionError(name + ": the cloth never moved (" + maxMove + " px)");
		}
		System.out.printf("OK %s: moved up to %.2f px, never inside; cloth %.1f us/frame vs rigid placement %.1f us (%d nodes)%n", name,
			maxMove, ns / 1e3 / frames, plainNs / 1e3 / frames, fc.nodes());
	}

	/** n sections down a part at (x, y, z) blocks, turned yaw about y and swung `swing` about x (a stride), rows 0..12. */
	static float[] sections(float x, float y, float z, float yaw, float swing, int n) {
		float[] s = new float[n * 13];
		float cy = (float) Math.cos(yaw), sy = (float) Math.sin(yaw), cs = (float) Math.cos(swing), ss = (float) Math.sin(swing);
		for (int i = 0; i < n; i++) {
			int k = i * 13;
			float row = 12F * i / (n - 1);
			// the part's down direction swung forward, then everything turned by yaw
			float dX = 0, dY = -cs, dZ = -ss;
			float len = row / 16F;
			float lx = dX * len, ly = dY * len, lz = dZ * len;
			s[k] = x + lx * cy + lz * sy;
			s[k + 1] = y + ly;
			s[k + 2] = z - lx * sy + lz * cy;
			s[k + 3] = cy;
			s[k + 4] = 0;
			s[k + 5] = -sy;
			// up = -down; front = (0, sin, -cos) rotated
			float ux = 0, uy = cs, uz = ss;
			s[k + 6] = ux * cy + uz * sy;
			s[k + 7] = uy;
			s[k + 8] = -ux * sy + uz * cy;
			float fx = 0, fy = -ss, fz = cs;
			s[k + 9] = -(fx * cy + fz * sy);
			s[k + 10] = -fy;
			s[k + 11] = -(-fx * sy + fz * cy);
			s[k + 12] = row;
		}
		return s;
	}
}
