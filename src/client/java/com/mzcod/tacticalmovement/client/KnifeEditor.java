package com.mzcod.tacticalmovement.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

// In-game first-person item editor: type /knife (or press K) to grab the held item with the mouse and dial its
// display transform live. Mouse look is suppressed while editing so the mouse drives the knife instead of the camera.
//   mouse drag    = rotate (yaw/pitch)      shift+drag = move X/Y   ctrl+drag = move Z (depth)
//   W A S D       = move X/Z                space = Y
//   Q / E         = roll                    F = flip yaw
//   mouse wheel   = scale                   C = copy display JSON to clipboard + chat   K or /knife = toggle
public final class KnifeEditor {
	public static boolean active = false;
	public static float yaw = 0, pitch = 0, roll = 0;
	public static float tx = 0, ty = 0, tz = 0;
	public static float scale = 1;
	private static boolean kDown = false, cDown = false, fDown = false;

	private KnifeEditor() {}

	public static void toggle() {
		active = !active;
		if (active) { yaw = pitch = roll = tx = ty = tz = 0; scale = 1; }
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) mc.player.sendSystemMessage(net.minecraft.network.chat.Component.literal(
			active ? "Knife editor ON - mouse rotate, shift/ctrl drag move, WASD move, space up / V down, Q/E roll, F flip, wheel scale, C copy, K off"
				: "Knife editor OFF"));
	}

	public static boolean command(String msg) {
		String m = msg.trim();
		if (!m.startsWith("/knife") && !m.startsWith("/mzknife")) return false;
		String arg = m.length() > 6 ? m.substring(6).trim() : "";
		if (arg.equals("off")) { active = false; return true; }
		toggle();
		return true;
	}

	// Same operation order as vanilla ItemTransform.apply (26.4): translate, rotate(rotationXYZ), scale, with the
	// identical degrees->radians conversion (d * (float)(Math.PI/180)) and x=pitch, y=yaw, z=roll rotation order,
	// so the editor pose and a JSON display transform compose to the same matrix.
	public static void applyPose(PoseStack.Pose pose) {
		if (!active) return;
		pose.translate(tx, ty, tz);
		Quaternionf q = new Quaternionf().rotationXYZ(pitch * (float) (Math.PI / 180.0), yaw * (float) (Math.PI / 180.0), roll * (float) (Math.PI / 180.0));
		pose.mulPose(new Matrix4f().rotation(q));
		pose.scale(scale, scale, scale);
	}

	public static boolean shiftHeld() { return InputConstants.isKeyDown(InputConstants.KEY_LSHIFT) || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT); }
	public static boolean ctrlHeld() { return InputConstants.isKeyDown(InputConstants.KEY_LCONTROL) || InputConstants.isKeyDown(InputConstants.KEY_RCONTROL); }
	public static void addScale(float d) { scale = Math.max(0.05f, Math.min(4, scale + d)); }

	private static boolean down(int k) { return InputConstants.isKeyDown(k); }

	public static void tick(Minecraft mc) {
		if (mc.player == null) return;
		boolean k = down(InputConstants.KEY_K);
		if (k && !kDown) toggle();
		kDown = k;
		if (!active) return;

		if (down(InputConstants.KEY_W)) tz -= 0.01;
		if (down(InputConstants.KEY_S)) tz += 0.01;
		if (down(InputConstants.KEY_A)) tx -= 0.01;
		if (down(InputConstants.KEY_D)) tx += 0.01;
		if (down(InputConstants.KEY_SPACE)) ty += 0.01;
		if (down(InputConstants.KEY_V)) ty -= 0.01;
		if (down(InputConstants.KEY_Q)) roll -= 1.5f;
		if (down(InputConstants.KEY_E)) roll += 1.5f;
		boolean f = down(InputConstants.KEY_F);
		if (f && !fDown) yaw += 180;
		fDown = f;
		boolean c = down(InputConstants.KEY_C);
		if (c && !cDown) copy(mc);
		cDown = c;
	}

	private static void copy(Minecraft mc) {
		// Full round-trip float precision via Float.toString. JSON display translation is in 1/16-block units
		// (ItemTransform.Deserializer multiplies by 0.0625), so print tx*16 to cancel it out and reproduce the
		// editor pose verbatim. Rotation stays in degrees, x=pitch, y=yaw, z=roll.
		String j = "{\"firstperson_righthand\":{\"rotation\":[" + f(pitch) + "," + f(yaw) + "," + f(roll)
			+ "],\"translation\":[" + f(tx * 16) + "," + f(ty * 16) + "," + f(tz * 16)
			+ "],\"scale\":[" + f(scale) + "," + f(scale) + "," + f(scale) + "]}}";
		try {
			java.awt.datatransfer.Clipboard cb = java.awt.Toolkit.getDefaultToolkit().getSystemClipboard();
			cb.setContents(new java.awt.datatransfer.StringSelection(j), null);
		} catch (Throwable ignored) {}
		mc.player.sendSystemMessage(net.minecraft.network.chat.Component.literal(j));
	}

	private static String f(float v) { return Float.toString(v); }
}