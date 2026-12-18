package com.mzcod.tacticalmovement.client;

import com.mzcod.tacticalmovement.network.BusPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// The MinecraftZombies bus (BusPayload): the player stands and walks on it while it drives. The plugin moves the bus (item
// displays bouncing an invisible root entity, moved every tick); this side, knowing the bus's floor, walls, seats, roof and
// ladder as boxes in the bus's own space:
//  - its solid boxes block the player like blocks do (Entity.collide, EntityBusCollideMixin), stepping up its steps,
//    tilted with the bus on a slope;
//  - the player on it (inside, on its roof, on a step or its ladder) is carried with it each tick, turned as it turns
//    (their view too, each frame: GameRendererBusViewMixin), and keeps its speed when they jump or step off;
//  - its ladder is climbable (LivingEntityBusClimbMixin);
//  - when it drives into the player, they are pushed out of it (BusPush: never sideways out from under its roof, never
//    through its walls);
//  - standing up under its roof (on a seat, from a crouch or prone) isn't allowed (PlayerBusPoseMixin, fits), and
//    sneaking on it doesn't stop them dead at an "edge" (Minecraft sees no blocks under its floor: standingOnBus).
// The player moves (in their tick) against the bus where it was at the end of the last tick, the frame they are carried
// in at the end of this one: whichever of the two ticks first, they stay in step.
public final class BusPlatform {
	private static final int SOLID = 1, BOUNCE = 2, CLIMB = 4;
	private static final double EPS = 1e-7;

	/** Where a bus is: x, y, z of its root, its yaw (degrees, Minecraft's), its upward tilt (radians). */
	private record Pose(double x, double y, double z, float yaw, double tilt) {
		double sin() {
			return Math.sin(Math.toRadians(yaw));
		}

		double cos() {
			return Math.cos(Math.toRadians(yaw));
		}

		/** A world point in bus space: x (left), y (up, the floor's slope taken off), z (forwards). */
		double[] local(double wx, double wy, double wz) {
			double dx = wx - x, dz = wz - z, s = sin(), c = cos();
			double lx = dx * c + dz * s;
			double lz = -dx * s + dz * c;
			return new double[]{lx, wy - y - lz * Math.tan(tilt), lz};
		}

		double[] world(double[] l) {
			double s = sin(), c = cos();
			return new double[]{x + l[0] * c - l[2] * s, y + l[1] + l[2] * Math.tan(tilt), z + l[0] * s + l[2] * c};
		}
	}

	private static final class Bus {
		final int id;
		final List<float[]> solid = new ArrayList<>(), bounce = new ArrayList<>(), climb = new ArrayList<>();
		/** As at the end of the last tick, and the tick before. */
		Pose pose, prev;

		Bus(int id) {
			this.id = id;
		}
	}

	private static final Map<Integer, Bus> BUSES = new HashMap<>();
	private static Bus bouncing;
	private static float viewYaw = Float.NaN;
	private static int viewBus = -1;

	private BusPlatform() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(BusPayload.TYPE, (payload, context) -> receive(payload));
		ClientTickEvents.END_CLIENT_TICK.register(BusPlatform::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			BUSES.clear();
			bouncing = null;
		});
	}

	private static void receive(BusPayload p) {
		if (p.kind() != 0) {
			Bus gone = BUSES.remove(p.rootId());
			if (gone == bouncing) {
				bouncing = null;
			}
			return;
		}
		Bus bus = BUSES.get(p.rootId());
		if (bus == null) {
			bus = new Bus(p.rootId());
			BUSES.put(p.rootId(), bus);
		}
		bus.solid.clear();
		bus.bounce.clear();
		bus.climb.clear();
		for (int i = 0; i < p.boxes().length; i++) {
			int f = p.flags()[i];
			if ((f & SOLID) != 0) bus.solid.add(p.boxes()[i]);
			if ((f & BOUNCE) != 0) bus.bounce.add(p.boxes()[i]);
			if ((f & CLIMB) != 0) bus.climb.add(p.boxes()[i]);
		}
	}

	private static Pose poseOf(Entity root) {
		return new Pose(root.getX(), root.getY(), root.getZ(), root.getYRot(), -Math.toRadians(root.getXRot()));
	}

	private static boolean free(LocalPlayer p) {
		return !p.isPassenger() && !p.isSpectator() && !p.noPhysics && !p.getAbilities().flying;
	}

	// ------------------------------------------------------------------------------------------------------- tick

	private static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null || BUSES.isEmpty()) {
			bouncing = null;
			return;
		}
		for (Bus bus : BUSES.values()) {
			Entity root = mc.level.getEntity(bus.id);
			Pose now = root == null || root.isRemoved() ? null : poseOf(root);
			if (bus == bouncing && bus.pose != null && now != null && free(p)) {
				carry(p, bus.pose, now);
			}
			bus.prev = bus.pose;
			bus.pose = now;
		}
		Bus was = bouncing;
		bouncing = null;
		if (free(p)) {
			for (Bus bus : BUSES.values()) {
				if (bus.pose != null && inAny(bus.bounce, bus.pose.local(p.getX(), p.getY(), p.getZ()), 0)) {
					bouncing = bus;
					break;
				}
			}
		}
		// jumped or stepped off a moving bus: going its way, as fast
		if (was != null && bouncing != was && was.pose != null && was.prev != null) {
			Vec3 v = new Vec3(was.pose.x() - was.prev.x(), was.pose.y() - was.prev.y(), was.pose.z() - was.prev.z());
			if (v.lengthSqr() < 4) {
				p.setDeltaMovement(p.getDeltaMovement().add(v.x, Math.max(0, v.y), v.z));
			}
		}
		if (free(p)) {
			pushOut(p);
		}
	}

	/** Moves the player as the bus moved from `from` to `to` (against blocks: a low bridge sweeps them off the roof). */
	private static void carry(LocalPlayer p, Pose from, Pose to) {
		Vec3 pos = p.position();
		double[] w = to.world(from.local(pos.x, pos.y, pos.z));
		Vec3 delta = new Vec3(w[0] - pos.x, w[1] - pos.y, w[2] - pos.z);
		if (delta.lengthSqr() > 64) {
			return; // the bus jumped (put back on its route): don't drag them across the map
		}
		Vec3 ok = Entity.collideBoundingBox(p, delta, p.getBoundingBox(), p.level(), List.of());
		p.setPos(pos.add(ok));
	}

	/** The bus drove into the player (or tilted under them): out of its walls, or up onto it if it's a step's height. */
	private static void pushOut(LocalPlayer p) {
		for (Bus bus : BUSES.values()) {
			if (bus.pose == null || Math.abs(p.getX() - bus.pose.x()) > 16 || Math.abs(p.getZ() - bus.pose.z()) > 16) {
				continue;
			}
			double[] l = bus.pose.local(p.getX(), p.getY(), p.getZ());
			double hw = p.getBbWidth() / 2, h = p.getBbHeight();
			double[] box = {l[0] - hw, l[1], l[2] - hw, l[0] + hw, l[1] + h, l[2] + hw};
			// (BusPush: never out from under its roof sideways, never through one of its walls)
			double[] move = BusPush.resolve(bus.solid, box, p.maxUpStep());
			if (move == null) {
				continue;
			}
			double s2 = bus.pose.sin(), c = bus.pose.cos();
			Vec3 delta = new Vec3(move[0] * c - move[2] * s2, move[1], move[0] * s2 + move[2] * c);
			Vec3 ok = Entity.collideBoundingBox(p, delta, p.getBoundingBox(), p.level(), List.of());
			p.setPos(p.position().add(ok));
			return;
		}
	}

	/**
	 * Whether a body `width` by `height` fits where the player stands, as far as the buses go (Minecraft only asks the
	 * blocks): standing up under the bus's roof (on a seat, from a crouch or prone) it doesn't, so they stay down.
	 */
	public static boolean fits(LocalPlayer p, double width, double height) {
		if (BUSES.isEmpty() || !free(p)) {
			return true;
		}
		for (Bus bus : BUSES.values()) {
			if (bus.pose == null || Math.abs(p.getX() - bus.pose.x()) > 16 || Math.abs(p.getZ() - bus.pose.z()) > 16) {
				continue;
			}
			double[] l = bus.pose.local(p.getX(), p.getY(), p.getZ());
			double hw = width / 2;
			if (BusPush.overlapsAny(bus.solid, new double[]{l[0] - hw, l[1], l[2] - hw, l[0] + hw, l[1] + height, l[2] + hw})) {
				return false;
			}
		}
		return true;
	}

	/** Whether the player stands on one of a bus's boxes (its floor, a step, a seat, its roof). */
	public static boolean standingOnBus(LocalPlayer p) {
		if (BUSES.isEmpty() || !free(p) || !p.onGround()) {
			return false;
		}
		for (Bus bus : BUSES.values()) {
			if (bus.pose == null || Math.abs(p.getX() - bus.pose.x()) > 16 || Math.abs(p.getZ() - bus.pose.z()) > 16) {
				continue;
			}
			double[] l = bus.pose.local(p.getX(), p.getY(), p.getZ());
			double hw = p.getBbWidth() / 2;
			if (BusPush.standingOn(bus.solid, new double[]{l[0] - hw, l[1], l[2] - hw, l[0] + hw, l[1] + p.getBbHeight(), l[2] + hw})) {
				return true;
			}
		}
		return false;
	}

	private static boolean inAny(List<float[]> boxes, double[] l, double grow) {
		for (float[] b : boxes) {
			if (l[0] >= b[0] - grow && l[0] <= b[3] + grow && l[1] >= b[1] - grow && l[1] <= b[4] + grow
					&& l[2] >= b[2] - grow && l[2] <= b[5] + grow) {
				return true;
			}
		}
		return false;
	}

	// ------------------------------------------------------------------------------------------------------- view

	/** Each frame: the player on a bus that's turning turns with it (their view; their position turns each tick). */
	public static void frame(float partialTick) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		Entity root = bouncing == null || mc.level == null ? null : mc.level.getEntity(bouncing.id);
		if (p == null || root == null || !free(p)) {
			viewYaw = Float.NaN;
			return;
		}
		float yaw = root.getYRot(partialTick);
		if (!Float.isNaN(viewYaw) && viewBus == bouncing.id) {
			float d = Mth.wrapDegrees(yaw - viewYaw);
			if (Math.abs(d) < 20) {
				p.setYRot(p.getYRot() + d);
				p.yRotO += d;
				p.setYHeadRot(p.getYHeadRot() + d);
				p.yBodyRot += d;
				p.yBodyRotO += d;
			}
		}
		viewYaw = yaw;
		viewBus = bouncing.id;
	}

	// -------------------------------------------------------------------------------------------------- collisions

	/** Whether the player is on a bus's ladder. */
	public static boolean onLadder(LocalPlayer p) {
		if (BUSES.isEmpty() || !free(p)) {
			return false;
		}
		for (Bus bus : BUSES.values()) {
			if (bus.pose == null || bus.climb.isEmpty()) {
				continue;
			}
			double[] l = bus.pose.local(p.getX(), p.getY(), p.getZ());
			double hw = p.getBbWidth() / 2 + 0.05;
			for (float[] b : bus.climb) {
				if (l[0] + hw > b[0] && l[0] - hw < b[3] && l[1] + p.getBbHeight() > b[1] && l[1] < b[4] && l[2] + hw > b[2] && l[2] - hw < b[5]) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * The player's movement this tick (`allowed`: what the blocks let through of what they wanted) against the buses near
	 * them, as boxes in each bus's space: what's left, stepping up a bus's steps as onto blocks.
	 */
	public static Vec3 collide(LocalPlayer p, Vec3 allowed) {
		if (BUSES.isEmpty() || !free(p)) {
			return allowed;
		}
		Vec3 out = allowed;
		for (Bus bus : BUSES.values()) {
			if (bus.pose == null || bus.solid.isEmpty() || Math.abs(p.getX() - bus.pose.x()) > 16 || Math.abs(p.getZ() - bus.pose.z()) > 16
					|| Math.abs(p.getY() - bus.pose.y()) > 12) {
				continue;
			}
			out = clip(p, bus, out);
		}
		return out;
	}

	private static Vec3 clip(LocalPlayer p, Bus bus, Vec3 allowed) {
		Pose q = bus.pose;
		double s = q.sin(), c = q.cos(), tan = Math.tan(q.tilt());
		double[] l = q.local(p.getX(), p.getY(), p.getZ());
		double hw = p.getBbWidth() / 2, h = p.getBbHeight();
		double mx = allowed.x * c + allowed.z * s;
		double mz = -allowed.x * s + allowed.z * c;
		double my = allowed.y - mz * tan;
		double[] box = {l[0] - hw, l[1], l[2] - hw, l[0] + hw, l[1] + h, l[2] + hw};
		double[] r = sweep(bus.solid, box, mx, my, mz);
		if (r[0] == mx && r[1] == my && r[2] == mz) {
			return allowed;
		}
		boolean sideways = Math.abs(r[0] - mx) > EPS || Math.abs(r[2] - mz) > EPS;
		boolean grounded = p.onGround() || (my < 0 && r[1] != my);
		double step = p.maxUpStep();
		if (sideways && grounded && step > 0) {
			// a step: up, across, back down onto it
			double[] up = sweep(bus.solid, box, 0, step, 0);
			double[] b2 = shift(box, 0, up[1], 0);
			double[] across = sweep(bus.solid, b2, mx, 0, mz);
			double[] b3 = shift(b2, across[0], 0, across[2]);
			// back down to where the move would have left them (my): clamping it to 0 threw away the lift the blocks gave
			// (a jump, or stepping up a slab or kerb beside the bus), so a player rubbing along its side was moved across at
			// their old height, into the block they were stepping onto
			double[] down = sweep(bus.solid, b3, 0, -up[1] + my, 0);
			double[] stepped = {across[0], up[1] + down[1], across[2]};
			if (stepped[0] * stepped[0] + stepped[2] * stepped[2] > r[0] * r[0] + r[2] * r[2] + EPS) {
				r = stepped;
			}
		}
		// The bus only ever stops a move or lifts the player onto it: never lower than the blocks let them go (this comes
		// after the blocks have had their say, so anything lower would put them into the ground)
		double y = Math.max(r[1] + r[2] * tan, Math.min(allowed.y, 0));
		return new Vec3(r[0] * c - r[2] * s, y, r[0] * s + r[2] * c);
	}

	private static double[] shift(double[] b, double x, double y, double z) {
		return new double[]{b[0] + x, b[1] + y, b[2] + z, b[3] + x, b[4] + y, b[5] + z};
	}

	/** A box (x0 y0 z0 x1 y1 z1) moved by (mx, my, mz) among solid boxes: how far it gets on each axis (y first). */
	private static double[] sweep(List<float[]> solid, double[] box, double mx, double my, double mz) {
		double[] b = box.clone();
		double y = axis(solid, b, 1, my);
		b = shift(b, 0, y, 0);
		double x, z;
		if (Math.abs(mx) >= Math.abs(mz)) {
			x = axis(solid, b, 0, mx);
			b = shift(b, x, 0, 0);
			z = axis(solid, b, 2, mz);
		} else {
			z = axis(solid, b, 2, mz);
			b = shift(b, 0, 0, z);
			x = axis(solid, b, 0, mx);
		}
		return new double[]{x, y, z};
	}

	private static double axis(List<float[]> solid, double[] b, int a, double d) {
		if (d == 0) {
			return 0;
		}
		int o1 = (a + 1) % 3, o2 = (a + 2) % 3;
		for (float[] s : solid) {
			if (b[o1] >= s[o1 + 3] - EPS || b[o1 + 3] <= s[o1] + EPS || b[o2] >= s[o2 + 3] - EPS || b[o2 + 3] <= s[o2] + EPS) {
				continue;
			}
			if (d > 0 && b[a + 3] <= s[a] + EPS) {
				d = Math.min(d, s[a] - b[a + 3]);
			} else if (d < 0 && b[a] >= s[a + 3] - EPS) {
				d = Math.max(d, s[a + 3] - b[a]);
			}
		}
		return d;
	}
}
