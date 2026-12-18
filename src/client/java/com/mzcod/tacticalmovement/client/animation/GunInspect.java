package com.mzcod.tacticalmovement.client.animation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.util.Mth;

/**
 * The I key's inspect, each gun its own (a table by gun id): how the gun is turned and brought in to look at, and what's
 * done with it on the way: a magazine pulled a little way out and pushed home, a bolt or a thrust-stroke worked, a revolver's
 * cylinder swung out, a break-action opened, the charging handle or slide pulled, a pistol spun in the hand or flipped.
 * <p>
 * An inspect is a few key poses (eased from one to the next, from and back to the usual hold) and actions over parts of
 * it. {@link #pose} gives its channels; GunFirstPerson draws them, GunSounds plays the handling sounds at {@link #cues}.
 */
public final class GunInspect {
	// ---- the pose's channels
	/** Where the gun is moved (blocks: right, up, back towards the camera) and turned (degrees: yaw to the left, pitch muzzle up, roll top to the right). */
	public static final int RIGHT = 0, UP = 1, BACK = 2, YAW = 3, PITCH = 4, ROLL = 5;
	/** The other hand on the charging handle / slide (0..1). */
	public static final int CHARGE = 6;
	/** The other hand on the magazine (0..1), and how far the magazine is pulled out (0..1). */
	public static final int MAG_HAND = 7, MAG_PULL = 8;
	/** The working part opened (0..1: bolt drawn, thrust-stroke back, cylinder out, barrels broken), and the other hand on it. */
	public static final int WORK = 9, WORK_HAND = 10;
	/** The gun alone spun (degrees, the gun hand keeps its hold): end over end (pitch) or about its barrel (roll). */
	public static final int SPIN_PITCH = 11, SPIN_ROLL = 12;
	/** The gun tossed up out of the hand (blocks) and caught. */
	public static final int TOSS = 13;
	public static final int CHANNELS = 14;

	private enum Act { MAG, WORK, CHARGE, SPIN_PITCH, SPIN_ROLL, TOSS }

	/** A key pose at `t` (0..1 of the inspect): turned yaw / pitch / roll (degrees), moved right / up / back (blocks). */
	private record Key(float t, float yaw, float pitch, float roll, float right, float up, float back) {
	}

	/** An action from `from` to `to` (0..1 of the inspect); amount: how far (a share, degrees or blocks). */
	private record Action(Act act, float from, float to, float amount) {
	}

	private static final class Inspect {
		final float ticks;
		final List<Key> keys = new ArrayList<>();
		final List<Action> acts = new ArrayList<>();

		Inspect(float ticks) {
			this.ticks = ticks;
		}

		Inspect key(float t, float yaw, float pitch, float roll, float right, float up, float back) {
			keys.add(new Key(t, yaw, pitch, roll, right, up, back));
			return this;
		}

		/** Pull the magazine out by `amount` (0: the hand only taps it) and push it home. */
		Inspect mag(float from, float to, float amount) {
			acts.add(new Action(Act.MAG, from, to, amount));
			return this;
		}

		Inspect work(float from, float to, float amount) {
			acts.add(new Action(Act.WORK, from, to, amount));
			return this;
		}

		Inspect charge(float from, float to) {
			acts.add(new Action(Act.CHARGE, from, to, 1));
			return this;
		}

		Inspect spinPitch(float from, float to, float degrees) {
			acts.add(new Action(Act.SPIN_PITCH, from, to, degrees));
			return this;
		}

		Inspect spinRoll(float from, float to, float degrees) {
			acts.add(new Action(Act.SPIN_ROLL, from, to, degrees));
			return this;
		}

		Inspect toss(float from, float to, float height) {
			acts.add(new Action(Act.TOSS, from, to, height));
			return this;
		}
	}

	private static final Map<String, Inspect> TABLE = new HashMap<>();
	/** Any other gun: turned to show its right side, then over to its left and top (the inspect every gun had before). */
	private static final Inspect DEFAULT = new Inspect(50)
		.key(0.25F, 35, 10, -55, -0.1F, 0.05F, 0.08F).key(0.45F, 35, 10, -55, -0.1F, 0.05F, 0.08F)
		.key(0.6F, -25, 18, 45, -0.1F, 0.05F, 0.08F).key(0.8F, -25, 18, 45, -0.1F, 0.05F, 0.08F);

	private static Inspect def(String gunId, float ticks) {
		Inspect i = new Inspect(ticks);
		TABLE.put(gunId, i);
		return i;
	}

	static {
		// ---- pistols: one hand; the other comes up for the magazine or the slide
		// M1911: its right side, then tipped up to look at the magazine as it's thumbed out and slapped home
		def("m1911", 48).key(0.18F, 32, 8, -58, -0.12F, 0.05F, 0.09F).key(0.38F, 30, 10, -60, -0.12F, 0.05F, 0.09F)
			.key(0.52F, -6, 24, 30, -0.1F, 0.07F, 0.1F).key(0.84F, -8, 22, 32, -0.1F, 0.07F, 0.1F)
			.mag(0.44F, 0.86F, 1);
		// B23R: a press check (the slide eased back a touch) seen from the left, then turned to the right side
		def("b23r", 46).key(0.16F, -18, 12, 38, -0.1F, 0.06F, 0.1F).key(0.48F, -20, 14, 40, -0.1F, 0.06F, 0.1F)
			.key(0.64F, 36, 4, -50, -0.12F, 0.04F, 0.08F).key(0.84F, 34, 6, -52, -0.12F, 0.04F, 0.08F)
			.charge(0.14F, 0.46F);
		// Five-seven: turned over to its right side, a barrel roll in the hand, back to the left side
		def("five_seven", 48).key(0.16F, 28, 6, -48, -0.11F, 0.05F, 0.08F).key(0.32F, 28, 6, -48, -0.11F, 0.05F, 0.08F)
			.key(0.62F, -12, 12, 30, -0.1F, 0.06F, 0.09F).key(0.84F, -14, 14, 34, -0.1F, 0.06F, 0.09F)
			.spinRoll(0.34F, 0.58F, -360);
		// Kap-40: muzzle tipped up to look along the top, the magazine dropped a little and pushed back
		def("kap40", 46).key(0.18F, 10, 34, 12, -0.1F, 0.08F, 0.1F).key(0.36F, 12, 36, 10, -0.1F, 0.08F, 0.1F)
			.key(0.56F, 24, -6, -62, -0.12F, 0.05F, 0.09F).key(0.84F, 22, -4, -60, -0.12F, 0.05F, 0.09F)
			.mag(0.5F, 0.86F, 0.8F);
		// Ray Gun: its glowing coil looked at, tossed up end over end and caught, a last look at the other side
		def("ray_gun", 56).key(0.14F, 34, 10, -40, -0.11F, 0.05F, 0.1F).key(0.3F, 36, 12, -44, -0.11F, 0.05F, 0.1F)
			.key(0.42F, 0, 8, 0, -0.08F, 0.03F, 0.06F).key(0.72F, 0, 8, 0, -0.08F, 0.03F, 0.06F)
			.key(0.82F, -22, 14, 36, -0.1F, 0.06F, 0.09F)
			.toss(0.4F, 0.7F, 0.2F).spinPitch(0.4F, 0.7F, 360);

		// ---- revolvers
		// Executioner: the cylinder swung out and looked into, closed, then twirled round the trigger finger
		def("executioner", 58).key(0.14F, -10, 18, 62, -0.1F, 0.06F, 0.1F).key(0.52F, -12, 20, 66, -0.1F, 0.06F, 0.1F)
			.key(0.62F, 4, 6, 0, -0.1F, 0.04F, 0.07F).key(0.9F, 4, 6, 0, -0.1F, 0.04F, 0.07F)
			.work(0.14F, 0.54F, 1).spinPitch(0.64F, 0.88F, -360);
		// Python: twirled first, then the cylinder out, a look down the rib, the cylinder flicked shut
		def("python", 58).key(0.08F, 4, 4, 0, -0.1F, 0.04F, 0.07F).key(0.32F, 4, 4, 0, -0.1F, 0.04F, 0.07F)
			.key(0.44F, -14, 24, 58, -0.1F, 0.07F, 0.11F).key(0.74F, -16, 26, 60, -0.1F, 0.07F, 0.11F)
			.key(0.84F, 26, 2, -36, -0.11F, 0.05F, 0.08F)
			.spinPitch(0.08F, 0.32F, -360).work(0.42F, 0.78F, 1);

		// ---- submachine guns
		// Thompson: turned to show the drum from below, then the bolt knob on top pulled
		def("thompson", 54).key(0.2F, 28, 4, -76, -0.1F, 0.05F, 0.08F).key(0.4F, 30, 6, -78, -0.1F, 0.05F, 0.08F)
			.key(0.56F, -8, 16, 16, -0.08F, 0.06F, 0.1F).key(0.84F, -10, 18, 18, -0.08F, 0.06F, 0.1F)
			.charge(0.56F, 0.84F);
		// MP40: the magazine pulled and looked at from the left, then a look along its right side
		def("mp40", 50).key(0.18F, -16, 14, 34, -0.1F, 0.06F, 0.1F).key(0.52F, -18, 16, 36, -0.1F, 0.06F, 0.1F)
			.key(0.66F, 30, 6, -44, -0.1F, 0.05F, 0.08F).key(0.84F, 30, 8, -46, -0.1F, 0.05F, 0.08F)
			.mag(0.16F, 0.54F, 1);
		// Type 100: rolled over to the right to show the side magazine, pulled and reseated
		def("type100", 50).key(0.18F, -22, 10, 58, -0.1F, 0.06F, 0.09F).key(0.6F, -24, 12, 60, -0.1F, 0.06F, 0.09F)
			.key(0.76F, 20, 14, -20, -0.1F, 0.05F, 0.08F)
			.mag(0.2F, 0.6F, 1);
		// Chicom: tipped over to show its underside and magazine behind the grip, then the charging handle
		def("chicom", 48).key(0.18F, 22, -8, -84, -0.1F, 0.05F, 0.08F).key(0.4F, 24, -6, -86, -0.1F, 0.05F, 0.08F)
			.key(0.56F, -10, 12, 20, -0.09F, 0.06F, 0.1F).key(0.84F, -12, 14, 22, -0.09F, 0.06F, 0.1F)
			.charge(0.56F, 0.84F);
		// MP5: muzzle up to look at it, the cocking handle pulled, its left side
		def("mp5", 48).key(0.18F, 6, 32, 10, -0.08F, 0.06F, 0.08F).key(0.32F, 8, 34, 10, -0.08F, 0.06F, 0.08F)
			.key(0.5F, -20, 10, 40, -0.1F, 0.06F, 0.1F).key(0.84F, -22, 12, 42, -0.1F, 0.06F, 0.1F)
			.charge(0.5F, 0.8F);
		// PDW-57: tipped forward to look down on the magazine along its top, lifted and dropped back in
		def("pdw57", 50).key(0.2F, 10, -14, -16, -0.1F, -0.01F, 0.03F).key(0.56F, 12, -15, -18, -0.1F, -0.01F, 0.03F)
			.key(0.72F, -24, 10, 40, -0.1F, 0.05F, 0.08F).key(0.86F, -24, 10, 40, -0.1F, 0.05F, 0.08F)
			.mag(0.2F, 0.58F, 0.8F);

		// ---- rifles
		// STG-44: its right side, then the curved magazine dropped a little and checked from the left
		def("stg44", 52).key(0.18F, 30, 8, -52, -0.1F, 0.05F, 0.08F).key(0.36F, 30, 10, -54, -0.1F, 0.05F, 0.08F)
			.key(0.5F, -16, 14, 34, -0.1F, 0.06F, 0.1F).key(0.84F, -18, 16, 36, -0.1F, 0.06F, 0.1F)
			.mag(0.46F, 0.86F, 1);
		// Gewehr 43: the charging handle pulled while looking at the left, then the right side and its scope rail
		def("gewehr43", 50).key(0.18F, -20, 10, 42, -0.1F, 0.06F, 0.09F).key(0.46F, -22, 12, 44, -0.1F, 0.06F, 0.09F)
			.key(0.62F, 34, 12, -48, -0.11F, 0.05F, 0.08F).key(0.84F, 34, 14, -50, -0.11F, 0.05F, 0.08F)
			.charge(0.18F, 0.46F);
		// FG42: rolled over to the right to show the side magazine, pulled out sideways and reseated
		def("fg42", 52).key(0.18F, -26, 12, 62, -0.1F, 0.06F, 0.1F).key(0.6F, -28, 14, 64, -0.1F, 0.06F, 0.1F)
			.key(0.76F, 14, 24, -10, -0.09F, 0.06F, 0.08F)
			.mag(0.2F, 0.6F, 1);
		// AN-94: a quick look at each side, then the charging handle
		def("an94", 48).key(0.14F, 26, 6, -46, -0.1F, 0.05F, 0.08F).key(0.28F, 26, 6, -46, -0.1F, 0.05F, 0.08F)
			.key(0.42F, -24, 14, 44, -0.1F, 0.06F, 0.09F).key(0.56F, -24, 14, 44, -0.1F, 0.06F, 0.09F)
			.key(0.7F, 0, 6, 8, -0.08F, 0.05F, 0.1F).key(0.86F, 0, 6, 8, -0.08F, 0.05F, 0.1F)
			.charge(0.62F, 0.88F);
		// M16A1: a look along the carry handle and its sight, then turned to its right and the T-handle pulled
		def("m16a1", 52).key(0.16F, 10, 6, -20, -0.12F, 0.02F, 0.08F).key(0.34F, 10, 8, -20, -0.12F, 0.02F, 0.08F)
			.key(0.5F, 30, 10, -44, -0.1F, 0.05F, 0.08F).key(0.84F, 30, 12, -46, -0.1F, 0.05F, 0.08F)
			.charge(0.54F, 0.84F);
		// FAL: the magazine rocked out and looked at from below, then its left side
		def("fal", 52).key(0.18F, 20, -4, -70, -0.1F, 0.05F, 0.08F).key(0.52F, 22, -2, -72, -0.1F, 0.05F, 0.08F)
			.key(0.66F, -22, 14, 38, -0.1F, 0.06F, 0.09F).key(0.84F, -22, 16, 40, -0.1F, 0.06F, 0.09F)
			.mag(0.16F, 0.54F, 1);
		// M8A1: muzzle up to look along the top, the magazine checked from the left
		def("m8a1", 50).key(0.16F, 8, 30, 14, -0.08F, 0.07F, 0.08F).key(0.3F, 8, 32, 14, -0.08F, 0.07F, 0.08F)
			.key(0.46F, -18, 10, 40, -0.1F, 0.06F, 0.1F).key(0.84F, -20, 12, 42, -0.1F, 0.06F, 0.1F)
			.mag(0.44F, 0.84F, 0.9F);
		// M14: rolled right over to see its underside, then the op rod handle pulled
		def("m14", 52).key(0.2F, 18, 0, -96, -0.1F, 0.05F, 0.08F).key(0.42F, 20, 2, -98, -0.1F, 0.05F, 0.08F)
			.key(0.58F, 28, 10, -30, -0.1F, 0.05F, 0.08F).key(0.84F, 28, 10, -30, -0.1F, 0.05F, 0.08F)
			.charge(0.58F, 0.84F);
		// M27: charging handle, then a tap on the magazine's base (pushed home), its left side
		def("m27", 48).key(0.16F, 24, 8, -40, -0.1F, 0.05F, 0.08F).key(0.42F, 24, 8, -40, -0.1F, 0.05F, 0.08F)
			.key(0.56F, -20, 16, 36, -0.1F, 0.06F, 0.1F).key(0.84F, -20, 16, 36, -0.1F, 0.06F, 0.1F)
			.charge(0.14F, 0.42F).mag(0.56F, 0.82F, 0);
		// MTAR: the bullpup turned right over, the magazine behind the grip checked, then its right side
		def("mtar", 50).key(0.18F, -14, -4, 86, -0.1F, 0.06F, 0.09F).key(0.54F, -16, -2, 88, -0.1F, 0.06F, 0.09F)
			.key(0.7F, 26, 8, -40, -0.1F, 0.05F, 0.08F).key(0.86F, 26, 8, -40, -0.1F, 0.05F, 0.08F)
			.mag(0.18F, 0.56F, 1);
		// SMR: its scope looked over from the right, then its right side
		def("smr", 50).key(0.16F, 14, 8, -24, -0.13F, -0.02F, 0.04F).key(0.38F, 16, 8, -26, -0.13F, -0.02F, 0.04F)
			.key(0.56F, 32, 12, -52, -0.11F, 0.05F, 0.08F).key(0.84F, 32, 12, -52, -0.11F, 0.05F, 0.08F);
		// Type 25: the charging handle pulled with the gun canted right, then canted over to the left
		def("type25", 48).key(0.16F, 16, 10, -30, -0.1F, 0.05F, 0.09F).key(0.44F, 16, 10, -30, -0.1F, 0.05F, 0.09F)
			.key(0.6F, -30, 8, 56, -0.1F, 0.06F, 0.09F).key(0.84F, -30, 8, 56, -0.1F, 0.06F, 0.09F)
			.charge(0.16F, 0.44F);
		// M1 Garand: the clip pressed with the thumb (lifted a touch), then the rifle's right side admired
		def("m1_garand", 52).key(0.16F, 10, 22, -10, -0.1F, 0.06F, 0.1F).key(0.44F, 12, 24, -10, -0.1F, 0.06F, 0.1F)
			.key(0.6F, 34, 8, -56, -0.11F, 0.05F, 0.08F).key(0.84F, 34, 8, -56, -0.11F, 0.05F, 0.08F)
			.mag(0.14F, 0.46F, 0.5F);
		// M1 Carbine: its left side with the short magazine dropped and reseated, then muzzle up
		def("m1_carbine", 50).key(0.16F, -20, 12, 40, -0.1F, 0.06F, 0.1F).key(0.52F, -22, 14, 42, -0.1F, 0.06F, 0.1F)
			.key(0.66F, 10, 30, -8, -0.08F, 0.07F, 0.08F).key(0.84F, 10, 30, -8, -0.08F, 0.07F, 0.08F)
			.mag(0.16F, 0.54F, 1);
		// SVU: its scope looked over from the left, then the magazine behind the grip checked from below
		def("svu", 54).key(0.14F, -12, 10, 22, -0.13F, -0.02F, 0.04F).key(0.32F, -14, 10, 24, -0.13F, -0.02F, 0.04F)
			.key(0.46F, 20, -2, -72, -0.1F, 0.05F, 0.08F).key(0.84F, 22, 0, -74, -0.1F, 0.05F, 0.08F)
			.mag(0.46F, 0.84F, 1);
		// Barrett: heavy and slow: its right side, the big magazine checked, then its scope from the left
		def("barrett", 60).key(0.2F, 26, 6, -46, -0.1F, 0.04F, 0.07F).key(0.52F, 28, 8, -48, -0.1F, 0.04F, 0.07F)
			.key(0.66F, -10, 12, 20, -0.12F, -0.03F, 0.03F).key(0.84F, -10, 12, 20, -0.12F, -0.03F, 0.03F)
			.mag(0.18F, 0.54F, 0.8F);
		// M1216: swung round to look into its four tubes, then rolled over to the left
		def("m1216", 50).key(0.2F, 46, 6, -20, -0.1F, 0.05F, 0.08F).key(0.42F, 48, 8, -22, -0.1F, 0.05F, 0.08F)
			.key(0.6F, -18, 12, 54, -0.1F, 0.06F, 0.09F).key(0.84F, -18, 12, 54, -0.1F, 0.06F, 0.09F);
		// S12: the box magazine dropped and looked at from the left, then the gun canted to its right side
		def("s12", 52).key(0.16F, -18, 12, 36, -0.1F, 0.06F, 0.1F).key(0.52F, -20, 14, 38, -0.1F, 0.06F, 0.1F)
			.key(0.66F, 32, 6, -54, -0.1F, 0.05F, 0.08F).key(0.84F, 32, 6, -54, -0.1F, 0.05F, 0.08F)
			.mag(0.16F, 0.54F, 1);
		// PTRS-41: slowly, the long rifle's right side, its muzzle brake raised, the bolt handle pulled
		def("ptrs41", 60).key(0.2F, 24, 4, -40, -0.1F, 0.04F, 0.07F).key(0.4F, 24, 4, -40, -0.1F, 0.04F, 0.07F)
			.key(0.56F, 6, 14, 6, -0.09F, 0.03F, 0.05F).key(0.86F, 6, 14, 6, -0.09F, 0.03F, 0.05F)
			.charge(0.58F, 0.86F);
		// Wunderwaffe: rolled to show its bulbs, nudged out of their sockets and back, then the emitter raised to look at
		def("wunderwaffe", 58).key(0.18F, -24, 10, 56, -0.1F, 0.06F, 0.09F).key(0.56F, -26, 12, 58, -0.1F, 0.06F, 0.09F)
			.key(0.7F, 8, 26, -6, -0.08F, 0.06F, 0.08F).key(0.86F, 8, 26, -6, -0.08F, 0.06F, 0.08F)
			.mag(0.2F, 0.56F, 0.5F);

		// ---- bolt-actions: the bolt drawn back and looked into
		// Kar98k: turned to its right (the bolt side), the bolt opened and closed, then the left side
		def("kar98k", 54).key(0.16F, 30, 8, -48, -0.1F, 0.05F, 0.08F).key(0.52F, 30, 10, -50, -0.1F, 0.05F, 0.08F)
			.key(0.66F, -22, 12, 40, -0.1F, 0.06F, 0.09F).key(0.84F, -22, 12, 40, -0.1F, 0.06F, 0.09F)
			.work(0.2F, 0.52F, 1);
		// Springfield: its left side first, then canted right with the bolt worked
		def("springfield", 54).key(0.16F, -24, 10, 42, -0.1F, 0.06F, 0.09F).key(0.34F, -24, 10, 42, -0.1F, 0.06F, 0.09F)
			.key(0.48F, 22, 14, -30, -0.1F, 0.05F, 0.08F).key(0.84F, 22, 16, -32, -0.1F, 0.05F, 0.08F)
			.work(0.5F, 0.84F, 1);
		// Arisaka: muzzle raised to look at the monopod and sight, then the bolt opened half way and closed
		def("arisaka", 54).key(0.16F, 4, 30, 8, -0.08F, 0.06F, 0.08F).key(0.32F, 4, 32, 8, -0.08F, 0.06F, 0.08F)
			.key(0.46F, 26, 6, -40, -0.1F, 0.05F, 0.08F).key(0.84F, 26, 8, -42, -0.1F, 0.05F, 0.08F)
			.work(0.48F, 0.82F, 0.6F);
		// DSR 50: its scope looked over, then the bolt (behind the grip) drawn and closed
		def("dsr50", 58).key(0.14F, 18, 14, -18, -0.13F, -0.02F, 0.04F).key(0.34F, 18, 16, -20, -0.13F, -0.02F, 0.04F)
			.key(0.48F, 24, 8, -42, -0.1F, 0.05F, 0.08F).key(0.84F, 24, 10, -44, -0.1F, 0.05F, 0.08F)
			.work(0.5F, 0.82F, 1);

		// ---- thrust-strokes: racked part way to see the shell
		// Trench gun: the thrust-stroke drawn half back and forward again, the heat shield turned to the light
		def("trench_gun", 50).key(0.18F, 20, 10, -36, -0.1F, 0.05F, 0.08F).key(0.46F, 22, 12, -38, -0.1F, 0.05F, 0.08F)
			.key(0.62F, -26, 16, 44, -0.1F, 0.06F, 0.09F).key(0.84F, -26, 16, 44, -0.1F, 0.06F, 0.09F)
			.work(0.2F, 0.46F, 0.5F);
		// R870: rolled to show its top and right side, the thrust-stroke eased back, then its left side
		def("r870", 50).key(0.18F, 12, -4, -32, -0.1F, 0.0F, 0.04F).key(0.48F, 14, -5, -34, -0.1F, 0.0F, 0.04F)
			.key(0.64F, -22, 12, 46, -0.1F, 0.06F, 0.09F).key(0.84F, -22, 12, 46, -0.1F, 0.06F, 0.09F)
			.work(0.2F, 0.48F, 0.7F);

		// ---- break-actions: opened and looked into
		// Double-barrel: broken open, the chambers looked into close up, snapped shut
		def("double_barrel", 52).key(0.18F, 10, 24, -14, -0.1F, 0.07F, 0.12F).key(0.6F, 12, 26, -16, -0.1F, 0.07F, 0.12F)
			.key(0.74F, -20, 10, 36, -0.1F, 0.06F, 0.09F).key(0.86F, -20, 10, 36, -0.1F, 0.06F, 0.09F)
			.work(0.16F, 0.62F, 0.9F);
		// Olympia: its engraved action turned to each side, then opened a little and closed
		def("olympia", 54).key(0.14F, 30, 8, -50, -0.1F, 0.05F, 0.08F).key(0.3F, 30, 8, -50, -0.1F, 0.05F, 0.08F)
			.key(0.44F, -24, 12, 46, -0.1F, 0.06F, 0.09F).key(0.58F, -24, 12, 46, -0.1F, 0.06F, 0.09F)
			.key(0.7F, 6, 20, 0, -0.1F, 0.06F, 0.1F).key(0.86F, 6, 20, 0, -0.1F, 0.06F, 0.1F)
			.work(0.64F, 0.88F, 0.6F);
		// Sawed-off: cracked open, closed with a flick of the wrist (a quick roll), its left side
		def("sawed_off", 50).key(0.16F, 14, 18, -24, -0.1F, 0.06F, 0.1F).key(0.42F, 14, 20, -24, -0.1F, 0.06F, 0.1F)
			.key(0.52F, 0, 34, 20, -0.1F, 0.07F, 0.09F).key(0.66F, -20, 10, 40, -0.1F, 0.06F, 0.09F)
			.key(0.84F, -20, 10, 40, -0.1F, 0.06F, 0.09F)
			.work(0.14F, 0.48F, 0.8F);

		// ---- light machine guns
		// BAR: its right side, the long magazine pulled and pushed home, a look along the top
		def("bar", 56).key(0.18F, 26, 6, -44, -0.1F, 0.04F, 0.07F).key(0.56F, 28, 8, -46, -0.1F, 0.04F, 0.07F)
			.key(0.7F, 2, 20, 6, -0.09F, 0.05F, 0.08F).key(0.86F, 2, 20, 6, -0.09F, 0.05F, 0.08F)
			.mag(0.2F, 0.58F, 1);
		// HAMR: the charging handle, then rolled over to show the drum
		def("hamr", 56).key(0.16F, -16, 10, 30, -0.1F, 0.05F, 0.08F).key(0.42F, -16, 10, 30, -0.1F, 0.05F, 0.08F)
			.key(0.58F, 22, -2, -80, -0.1F, 0.04F, 0.07F).key(0.84F, 22, 0, -82, -0.1F, 0.04F, 0.07F)
			.charge(0.14F, 0.42F);
		// LSAT: tipped up to look over the feed cover, the box magazine checked from the left
		def("lsat", 56).key(0.16F, 6, 26, 10, -0.08F, 0.06F, 0.08F).key(0.32F, 6, 28, 10, -0.08F, 0.06F, 0.08F)
			.key(0.46F, -20, 8, 40, -0.1F, 0.05F, 0.08F).key(0.84F, -22, 10, 42, -0.1F, 0.05F, 0.08F)
			.mag(0.46F, 0.84F, 0.8F);
		// RPD: the drum seen from below, then the charging handle with the gun canted left
		def("rpd", 56).key(0.18F, 24, 0, -80, -0.1F, 0.04F, 0.07F).key(0.42F, 26, 2, -82, -0.1F, 0.04F, 0.07F)
			.key(0.56F, -14, 12, 34, -0.1F, 0.05F, 0.08F).key(0.84F, -14, 12, 34, -0.1F, 0.05F, 0.08F)
			.charge(0.56F, 0.84F);
	}

	private GunInspect() {
	}

	private static Inspect of(String gunId) {
		Inspect i = gunId == null ? null : TABLE.get(gunId);
		return i != null ? i : DEFAULT;
	}

	/** How long this gun's inspect takes (ticks). */
	public static float ticks(String gunId) {
		return of(gunId).ticks;
	}

	/** Whether the gun has an inspect of its own (not the shared one). */
	public static boolean has(String gunId) {
		return gunId != null && TABLE.containsKey(gunId);
	}

	private static float smooth(float x) {
		return GunAnim.smooth(x);
	}

	/** In over `in` from `from`, out over `out` up to `to` (0..1..0). */
	private static float window(float p, float from, float to, float in, float out) {
		return smooth((p - from) / in) * (1 - smooth((p - (to - out)) / out));
	}

	/** The pose `p` (0..1) into this gun's inspect, into `out` (CHANNELS long). */
	public static void pose(String gunId, float p, float[] out) {
		java.util.Arrays.fill(out, 0);
		if (p < 0 || p >= 1) {
			return;
		}
		Inspect in = of(gunId);
		// the key poses, eased from one to the next (from and back to the usual hold at 0 and 1)
		Key prev = new Key(0, 0, 0, 0, 0, 0, 0);
		Key next = null;
		for (Key k : in.keys) {
			if (k.t > p) {
				next = k;
				break;
			}
			prev = k;
		}
		if (next == null) {
			next = new Key(1, 0, 0, 0, 0, 0, 0);
		}
		float s = smooth((p - prev.t) / Math.max(1.0E-4F, next.t - prev.t));
		out[YAW] = Mth.lerp(s, prev.yaw, next.yaw);
		out[PITCH] = Mth.lerp(s, prev.pitch, next.pitch);
		out[ROLL] = Mth.lerp(s, prev.roll, next.roll);
		out[RIGHT] = Mth.lerp(s, prev.right, next.right);
		out[UP] = Mth.lerp(s, prev.up, next.up);
		out[BACK] = Mth.lerp(s, prev.back, next.back);
		for (Action a : in.acts) {
			if (p < a.from - 0.1F || p > a.to + 0.1F) {
				continue;
			}
			float len = a.to - a.from;
			switch (a.act) {
				case MAG -> {
					// the hand to the magazine (a tenth), pulled out, held, pushed home, the hand back
					out[MAG_HAND] = Math.max(out[MAG_HAND], window(p, a.from, a.to, 0.1F, 0.1F));
					out[MAG_PULL] = Math.max(out[MAG_PULL], a.amount * window(p, a.from + 0.1F, a.to - 0.1F, 0.08F, 0.07F));
				}
				case WORK -> {
					// the hand gets there first and leaves last
					out[WORK_HAND] = Math.max(out[WORK_HAND], window(p, a.from - 0.07F, a.to + 0.07F, 0.07F, 0.07F));
					out[WORK] = Math.max(out[WORK], a.amount * window(p, a.from, a.to, Math.min(0.1F, len / 3), Math.min(0.08F, len / 3)));
				}
				case CHARGE -> {
					float w = window(p, a.from, a.to, 0.1F, 0.1F);
					out[CHARGE] = Math.max(out[CHARGE], w);
					// the pull: a short jerk back in the middle
					float mid = a.from + len * 0.5F, d = (p - (mid - 0.05F)) / 0.1F;
					if (d > 0 && d < 1) {
						out[BACK] += 0.02F * Mth.sin(d * Mth.PI);
					}
				}
				case SPIN_PITCH -> out[SPIN_PITCH] += p <= a.from || p >= a.to ? 0 : a.amount * smooth((p - a.from) / len);
				case SPIN_ROLL -> out[SPIN_ROLL] += p <= a.from || p >= a.to ? 0 : a.amount * smooth((p - a.from) / len);
				case TOSS -> out[TOSS] += p <= a.from || p >= a.to ? 0 : a.amount * Mth.sin((p - a.from) / len * Mth.PI);
			}
		}
	}

	/** A handling sound at `at` (0..1 of the inspect). */
	public record Cue(float at, String sound) {
	}

	/** This gun's inspect sounds: a rattle as it's first turned, and each action's own (GunSounds' names). */
	public static List<Cue> cues(String gunId, GunAnim.Style style) {
		Inspect in = of(gunId);
		List<Cue> out = new ArrayList<>();
		float first = in.keys.isEmpty() ? 0.12F : in.keys.get(0).t * 0.6F;
		out.add(new Cue(first, "inspect"));
		boolean actionAtMiddle = false;
		for (Action a : in.acts) {
			switch (a.act) {
				case MAG -> {
					if (a.amount > 0) {
						out.add(new Cue(a.from + 0.1F, "mag_out"));
						out.add(new Cue(a.to - 0.12F, "mag_in"));
					} else {
						out.add(new Cue(a.from + 0.12F, "mag_in")); // (a tap home)
					}
				}
				case WORK -> {
					switch (style) {
						case BOLT -> {
							out.add(new Cue(a.from + 0.02F, "bolt_open"));
							out.add(new Cue(a.to - 0.06F, "bolt_close"));
						}
						case THRUST -> out.add(new Cue(a.to - 0.06F, "pump"));
						case REVOLVER -> {
							out.add(new Cue(a.from + 0.03F, "cyl_open"));
							out.add(new Cue(a.to - 0.05F, "cyl_close"));
						}
						case DOUBLE -> {
							out.add(new Cue(a.from + 0.03F, "break_open"));
							out.add(new Cue(a.to - 0.05F, "break_close"));
						}
						default -> {
						}
					}
				}
				case CHARGE -> out.add(new Cue(a.from + (a.to - a.from) * 0.5F, "charge"));
				case SPIN_PITCH, SPIN_ROLL -> out.add(new Cue(a.from, "inspect"));
				case TOSS -> out.add(new Cue(a.to - 0.02F, "inspect"));
			}
			actionAtMiddle |= Math.abs((a.from + a.to) / 2 - 0.5F) < 0.2F;
		}
		if (!actionAtMiddle) {
			// turned over to the other side: another rattle
			for (Key k : in.keys) {
				if (k.t > 0.4F) {
					out.add(new Cue(k.t - 0.08F, "inspect"));
					break;
				}
			}
		}
		return out;
	}
}
