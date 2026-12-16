package com.mzcod.tacticalmovement.client.debug;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;

/**
 * Debug (dev client, "#set debug.IdleTrace on true"): one CSV row per frame per player into run/idle-trace.csv with the
 * idle layer's state (kind, progress, envelope, stance weight) and the final angles / pivots of every joint after all
 * animation layers, so a pop (a joint jumping within a frame) can be found by script instead of by eye.
 */
public final class IdleTrace {
	public static boolean on;
	/** The idle layer's state for the player being posed (set by FigureIdleStance / MaleIdleStance). */
	public static int kind;
	public static float prog, env, weight, fade;

	private static BufferedWriter out;
	private static final Map<Integer, Long> LAST = new HashMap<>();

	private IdleTrace() {
	}

	public static void note(int k, float p, float e, float w, float f) {
		kind = k;
		prog = p;
		env = e;
		weight = w;
		fade = f;
	}

	/** Called after every layer has posed the model (PlayerModelMixin, end of setupAnim). */
	public static void record(AvatarRenderState state, PlayerModel m) {
		if (!on) {
			if (out != null) {
				try {
					out.close();
				} catch (IOException ignored) {
				}
				out = null;
			}
			return;
		}
		long now = System.nanoTime();
		Long last = LAST.get(state.id);
		if (last != null && now - last < 2_000_000L) {
			return; // another draw of the same player this frame
		}
		LAST.put(state.id, now);
		try {
			if (out == null) {
				Path p = FabricLoader.getInstance().getGameDir().resolve("idle-trace.csv");
				out = Files.newBufferedWriter(p);
				StringBuilder h = new StringBuilder("t,clock,id,age,kind,prog,env,w,fade");
				for (String n : new String[] { "head", "body", "rarm", "larm", "rleg", "lleg", "rfore", "lfore", "rshin", "lshin" }) {
					h.append(',').append(n).append("_xr,").append(n).append("_yr,").append(n).append("_zr,")
						.append(n).append("_x,").append(n).append("_y,").append(n).append("_z");
				}
				out.write(h.toString());
				out.newLine();
			}
			StringBuilder b = new StringBuilder();
			b.append(now / 1.0E9).append(',').append(com.mzcod.tacticalmovement.client.animation.WorldClock.seconds()).append(',').append(state.id).append(',').append(state.ageInTicks).append(',').append(kind)
				.append(',').append(prog).append(',').append(env).append(',').append(weight).append(',').append(fade);
			part(b, m.head);
			part(b, m.body);
			part(b, m.rightArm);
			part(b, m.leftArm);
			part(b, m.rightLeg);
			part(b, m.leftLeg);
			part(b, m.rightArm.hasChild("right_forearm") ? m.rightArm.getChild("right_forearm") : null);
			part(b, m.leftArm.hasChild("left_forearm") ? m.leftArm.getChild("left_forearm") : null);
			part(b, m.rightLeg.hasChild("right_shin") ? m.rightLeg.getChild("right_shin") : null);
			part(b, m.leftLeg.hasChild("left_shin") ? m.leftLeg.getChild("left_shin") : null);
			out.write(b.toString());
			out.newLine();
			out.flush();
		} catch (IOException ignored) {
		}
		kind = 0;
		prog = env = weight = fade = 0.0F;
	}

	private static void part(StringBuilder b, ModelPart p) {
		if (p == null) {
			b.append(",0,0,0,0,0,0");
			return;
		}
		b.append(',').append(p.xRot).append(',').append(p.yRot).append(',').append(p.zRot).append(',').append(p.x).append(',')
			.append(p.y).append(',').append(p.z);
	}
}
