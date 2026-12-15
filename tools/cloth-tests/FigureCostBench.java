import com.mzcod.tacticalmovement.client.cosmetics.physics.BodyProfile;
import com.mzcod.tacticalmovement.client.cosmetics.physics.FigureSurface;
import com.mzcod.tacticalmovement.client.cosmetics.physics.LimbBlend;
import com.mzcod.tacticalmovement.client.cosmetics.physics.MaleSurface;
import com.mzcod.tacticalmovement.client.cosmetics.physics.PartMesh;
import com.mzcod.tacticalmovement.client.cosmetics.physics.SectionMapper;

/**
 * What one figure player costs a frame on the CPU, offline: the meshes rebuilt (the bounce changes the torso's and legs'
 * heights every frame) and every layer of a dressed player mapped onto a walking pose (torso skin/jacket/pants/shirt, legs
 * skin/overlay/pants through LimbBlend, arms skin/sleeve/shirt sleeve through LimbBlend, head/hat). Prints ms per player.
 *   javac -d OUT <PartMesh, SectionMapper, LimbBlend, BodyProfile, MaleSurface, FigureSurface, this> && java -cp OUT FigureCostBench
 *   [level=0|1|2] [male | male=<muscle>]
 */
public final class FigureCostBench {
	static float sink;
	static long verts;

	public static void main(String[] args) {
		// detail level as BodyRig's: 0 high, 1 medium, 2 low (argument "level=N"); "old" = the per-corner emit at the old grid
		int level = 0;
		// "male" (or "male=<muscle>"): the male body instead (BodyProfile.Male, MaleSurface): no bounce, so its meshes are built
		// once (BodyRig rebuilds them only when the muscle changes), its wide 4 px arms carry the biceps / triceps heights
		BodyProfile.Male male = null;
		for (String a : args) {
			if (a.startsWith("level=")) {
				level = Integer.parseInt(a.substring(6));
			} else if (a.startsWith("male")) {
				male = BodyProfile.Male.of(a.startsWith("male=") ? Float.parseFloat(a.substring(5)) : 0.5F);
			}
		}
		final BodyProfile.Male mb = male;
		float[] bodyStep = {0.25F, 0.5F, 1F}, bodyRows = {0.5F, 1F, 1F}, limbStep = {0.5F, 1F, 1F};
		boolean oldGrid = args.length > 0 && args[0].equals("old");
		float bs = oldGrid ? 0.25F : bodyStep[level], br = oldGrid ? 0.25F : bodyRows[level], ls = oldGrid ? 0.5F : limbStep[level];
		PartMesh torso = new PartMesh(8, 4, 12, bs, br), legR = new PartMesh(4, 4, 12, bs, br), legL = new PartMesh(4, 4, 12, bs, br);
		float aw = male != null ? 4 : 3;
		PartMesh arm = new PartMesh(aw, 4, 12, ls), head = new PartMesh(8, 8, 8, ls);
		torso.seal(false, true);
		legR.seal(true, false);
		legL.seal(true, false);
		SectionMapper mapper = new SectionMapper();
		LimbBlend blend = new LimbBlend(), armBlend = new LimbBlend().zones(0, 4, 0, 4, 2);
		float[] torsoS = straight(0, 0.75F, 0, 3), legS = bent(0.4F, 5), armS = bent(-0.3F, 5);
		float[] body = {0.125F, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0, -1};
		float[] out = new float[6];
		PartMesh.Sink viaMapper = (x, row, z, nx, ny, nz, u, v) -> {
			mapper.map(x, row, z, nx, ny, nz, out);
			sink += out[0];
		};
		PartMesh.Sink viaBlend = (x, row, z, nx, ny, nz, u, v) -> {
			blend.map(x, row, z, nx, ny, nz, out);
			sink += out[0];
		};
		PartMesh.Sink viaArm = (x, row, z, nx, ny, nz, u, v) -> {
			armBlend.map(x, row, z, nx, ny, nz, out);
			sink += out[0];
		};
		PartMesh.Placer pMapper = mapper::map, pBlend = blend::map, pArm = armBlend::map;
		PartMesh.Sink drop = (x, y, z, nx, ny, nz, u, v) -> {
			sink += x;
			verts++;
		};
		boolean placed = args.length == 0 || !args[0].equals("old");
		int frames = Integer.getInteger("frames", 400);
		// one profile object per part, as BodyRig's slots hold them (a rebuild for the same profile reuses its cross-section)
		PartMesh.Profile torsoP = male != null ? male.torso() : BodyProfile.torso(true), legRP = male != null ? male.leg(true) : BodyProfile.leg(true, true),
			legLP = male != null ? male.leg(false) : BodyProfile.leg(true, false);
		PartMesh.Heights maleTorso = male == null ? null : new PartMesh.Heights() {
			public float front(float s, float row) {
				return MaleSurface.chest(s, row, mb.muscle);
			}

			public float back(float s, float row) {
				return MaleSurface.back(s, row, mb.muscle);
			}
		}, maleArm = male == null ? null : new PartMesh.Heights() {
			public float front(float s, float row) {
				return MaleSurface.armFront(s, row, mb.muscle);
			}

			public float back(float s, float row) {
				return MaleSurface.armBack(s, row, mb.muscle);
			}
		};
		long[] t = new long[4];
		for (int f = -100; f < frames; f++) {
			float bounce = f * 0.01F;
			long a = System.nanoTime();
			// builds (every frame: the bounce bumps the heights' version; the male body's once)
			if (male != null) {
				if (f == -100) {
					torso.build(torsoP, maleTorso);
					legR.build(legRP, maleLeg(true, male.muscle));
					legL.build(legLP, maleLeg(false, male.muscle));
				}
			} else torso.build(torsoP, new PartMesh.Heights() {
				public float front(float s, float row) {
					return FigureSurface.bust(s, row, 0.5F, 0, bounce % 0.1F, 1);
				}

				public float back(float s, float row) {
					return FigureSurface.seat(s, row, 0.5F, 0, 0, 1);
				}
			});
			if (male == null) {
				legR.build(legRP, heights(true));
				legL.build(legLP, heights(false));
			}
			if (f == -100) {
				arm.build(male != null ? male.arm(true) : BodyProfile.arm(true, true), maleArm);
				head.build(BodyProfile.head(true), null);
			}
			long b = System.nanoTime();
			// torso: skin, jacket, pants, shirt
			mapper.set(torsoS, 3);
			for (float off : new float[] {0, 0.25F, 0.5F, 0.75F}) {
				if (placed) torso.emitPlaced(off, true, off < 0.7F, 16, 16, 8, pMapper, drop); else torso.emit(off, true, off < 0.7F, 16, 16, 8, viaMapper);
			}
			mapper.set(straight(0, 1.25F, 0, 2), 2);
			if (placed) { head.emitPlaced(0, true, true, 0, 0, 8, pMapper, drop); head.emitPlaced(0.5F, true, true, 32, 0, 8, pMapper, drop); } else { head.emit(0, true, true, 0, 0, 8, viaMapper); head.emit(0.5F, true, true, 32, 0, 8, viaMapper); }
			long c = System.nanoTime();
			// legs: skin, overlay, pants (two legs)
			for (int leg = 0; leg < 2; leg++) {
				blend.set(body, legS, 5, 2);
				for (float off : new float[] {0, 0.25F, 0.5F}) {
					if (placed) (leg == 0 ? legR : legL).emitPlaced(off, false, true, 0, 16, 4, pBlend, drop); else (leg == 0 ? legR : legL).emit(off, false, true, 0, 16, 4, viaBlend);
				}
			}
			// arms: skin, sleeve overlay, shirt sleeve (two arms)
			for (int a2 = 0; a2 < 2; a2++) {
				armBlend.set(body, armS, 5, 2);
				for (float off : new float[] {0, 0.25F, 0.5F}) {
					if (placed) arm.emitPlaced(off, true, true, 40, 16, aw, pArm, drop); else arm.emit(off, true, true, 40, 16, aw, viaArm);
				}
			}
			long d = System.nanoTime();
			if (f >= 0) {
				t[0] += b - a;
				t[1] += c - b;
				t[2] += d - c;
			}
		}
		System.out.printf("%d vertices per frame; ", verts / (frames + 100));
		System.out.printf("per figure player per frame: builds %.3f ms, torso+head layers %.3f ms, limb layers %.3f ms, total %.3f ms (%s)%n",
			t[0] / 1e6 / frames, t[1] / 1e6 / frames, t[2] / 1e6 / frames, (t[0] + t[1] + t[2]) / 1e6 / frames, male != null ? "male, muscle " + male.muscle : "female figure");
	}

	static PartMesh.Heights maleLeg(boolean right, float m) {
		return new PartMesh.Heights() {
			public float front(float s, float row) {
				return MaleSurface.legFront(s, row, m);
			}

			public float back(float s, float row) {
				return MaleSurface.legBack(s, row, right, m);
			}
		};
	}

	static PartMesh.Heights heights(boolean right) {
		return new PartMesh.Heights() {
			public float front(float s, float row) {
				return 0;
			}

			public float back(float s, float row) {
				return FigureSurface.seatOnLeg(s, row, right, 0.5F, 0, 0, 1);
			}
		};
	}

	/** n sections straight down from (x, y, z) blocks, rows 0..12. */
	static float[] straight(float x, float y, float z, int n) {
		float[] s = new float[n * 13];
		for (int i = 0; i < n; i++) {
			int k = i * 13;
			float row = 12F * i / (n - 1);
			s[k] = x; s[k + 1] = y - row / 16F; s[k + 2] = z;
			s[k + 3] = 1; s[k + 7] = 1; s[k + 11] = -1;
			s[k + 12] = row;
		}
		return s;
	}

	/** A limb swung by `swing` radians about x, sections at rows 0, 3, 6, 9, 12. */
	static float[] bent(float swing, int n) {
		float[] s = new float[n * 13];
		float c = (float) Math.cos(swing), sn = (float) Math.sin(swing);
		for (int i = 0; i < n; i++) {
			int k = i * 13;
			float row = 12F * i / (n - 1);
			// up = (0, c, sn), front = (0, -sn, c) * -1 ... a rotation of up (0,1,0) and front (0,0,-1) about x
			float ux = 0, uy = c, uz = -sn, fx = 0, fy = -sn, fz = -c;
			s[k] = 0.125F; s[k + 1] = -uy * row / 16F; s[k + 2] = -uz * row / 16F;
			s[k + 3] = 1; s[k + 6] = ux; s[k + 7] = uy; s[k + 8] = uz; s[k + 9] = fx; s[k + 10] = fy; s[k + 11] = fz;
			s[k + 12] = row;
		}
		return s;
	}
}
