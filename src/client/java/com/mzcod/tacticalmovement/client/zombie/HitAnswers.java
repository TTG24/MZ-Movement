package com.mzcod.tacticalmovement.client.zombie;

import com.mzcod.tacticalmovement.network.HitQueryPayload;
import com.mzcod.tacticalmovement.network.HitReplyPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Answers MinecraftZombies when it asks what a shot or a knife swing of yours met: each ray is tested against the
 * zombies as they were drawn when you fired (as long ago as the question took to come: your ping), arms, legs and head
 * as you saw them. The server checks the answer and applies the damage.
 */
public final class HitAnswers {
	/** Zombies further than this (blocks) from a ray can't be on it. */
	private static final double REACH = 3.5;
	private static final int MAX_HITS = 24, MAX_UNKNOWN = 64;

	private HitAnswers() {
	}

	public static void register() {
		DrawnZombies.register();
		ClientPlayNetworking.registerGlobalReceiver(HitQueryPayload.TYPE, (query, context) -> {
			HitReplyPayload reply = answer(context.client(), query);
			if (reply != null) {
				ClientPlayNetworking.send(reply);
			}
		});
	}

	static HitReplyPayload answer(Minecraft mc, HitQueryPayload query) {
		if (mc.level == null || mc.player == null) {
			return null;
		}
		PlayerInfo info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
		long ago = (Math.max(0, Math.min(500, info == null ? 0 : info.getLatency())) + 25) * 1_000_000L;
		long then = System.nanoTime() - ago;
		List<List<HitReplyPayload.Hit>> all = new ArrayList<>();
		Set<Integer> unknown = new LinkedHashSet<>();
		for (HitQueryPayload.Ray ray : query.rays()) {
			Vec3 from = new Vec3(ray.x(), ray.y(), ray.z());
			Vec3 dir = new Vec3(ray.dx(), ray.dy(), ray.dz()).normalize();
			List<HitReplyPayload.Hit> hits = new ArrayList<>();
			for (Entity e : mc.level.entitiesForRendering()) {
				if (!(e instanceof Zombie zombie) || zombie.isBaby() || !zombie.isAlive()) {
					continue;
				}
				Vec3 to = zombie.position().add(0, 1, 0).subtract(from);
				double along = Math.max(0, Math.min(ray.max(), to.dot(dir)));
				if (to.subtract(dir.scale(along)).lengthSqr() > REACH * REACH) {
					continue;
				}
				DrawnZombies.Frame frame = DrawnZombies.at(zombie.getId(), then);
				if (frame == null) {
					unknown.add(zombie.getId()); // not on screen around then (or not drawn from the model): the server's call
					continue;
				}
				DrawnZombies.Meet meet = DrawnZombies.ray(frame, from, dir, ray.max());
				if (meet != null) {
					hits.add(new HitReplyPayload.Hit(zombie.getId(), (float) meet.distance(), meet.part()));
				}
			}
			hits.sort(Comparator.comparingDouble(HitReplyPayload.Hit::distance));
			all.add(hits.size() > MAX_HITS ? new ArrayList<>(hits.subList(0, MAX_HITS)) : hits);
		}
		List<Integer> left = new ArrayList<>(unknown);
		return new HitReplyPayload(query.id(), all, left.size() > MAX_UNKNOWN ? left.subList(0, MAX_UNKNOWN) : left);
	}
}
