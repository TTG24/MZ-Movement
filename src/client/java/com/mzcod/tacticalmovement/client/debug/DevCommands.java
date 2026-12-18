package com.mzcod.tacticalmovement.client.debug;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;

// Development client only (gradlew runClient; never in a player's game): runs the lines of devcmds.txt in the run folder,
// one every few ticks, then deletes it, so the HUD and such can be set up and looked at without typing into the window.
//  * "/command" is sent like a typed command (client commands such as /tacticaledbg included)
//  * "#slot <0-8>" picks a hotbar slot, "#wait <ticks>" waits, "#shot <name>" saves screenshots/<name>.png
//  * "#spin <deg a tick> <ticks>" turns the view, "#forward on|off" holds the walk key, "#wheel <n>" steps like the
//    mouse wheel does in a game (GameHud.nextWeaponSlot) and logs the slot
//  * "#key shift|back|jump|left|right|sprint on|off" holds that key
//  * "#camera first|back|front" sets the view (back: behind the player, to look at a cloak)
//  * "#focus on|off" hides the HUD and turns the screen effects off for body / physics tests (on), or back (off)
//  * "#orbit <yaw offset> <pitch> <distance> <height>" parks the third-person camera at that angle round the player (90:
//    their left side), looking at the point <height> blocks above their feet; "#orbit off" lets it follow again
//  * "#chat" / "#close" opens / closes the chat, "#mouse <x> <y>" (gui px, or "off") a pretend mouse for the chat cards
//  * "#score <name>=<value>" sets a line of the sidebar on this side only (for names /scoreboard will not take)
//  * "#shots <name> <count> <ticks>" saves <count> screenshots <name>_00.png ... one every <ticks> ticks, while the next
//    lines go on (a burst through a short animation)
//  * "#spread <deg>" pins the legs spread wide open (thighs turned out +-deg, a little forward) over every pose, to
//    inspect the torso's underside and the hip join; "#spread off" lets the animation take the legs back
//  * "#set <class under client.> <field> <value>" sets a public static tuning value (e.g. "#set animation.FigurePoses eye 3")
public final class DevCommands {
	private static final Deque<String> QUEUE = new ArrayDeque<>();
	private static int wait, poll;
	/** #spin: degrees a tick still to turn, for how many more ticks. */
	private static float spinPerTick;
	private static int spinTicks;
	/** #orbit: yaw offset from the player's body, pitch, distance, height looked at; null = the normal camera. */
	public static volatile float[] orbit;
	/** #shots: the burst's name, shots still to take, ticks between them, ticks to the next, shots taken. */
	private static String burstName;
	private static int burstLeft, burstEvery, burstTimer, burstIndex;

	private DevCommands() {
	}

	/** Queue a line from outside the file poll (chat input typed by the player). */
	public static void enqueue(String line) {
		QUEUE.add(line);
	}

	public static void register() {
		if (!FabricLoader.getInstance().isDevelopmentEnvironment()) {
			return;
		}
		ClientTickEvents.END_CLIENT_TICK.register(DevCommands::tick);
	}

	private static void tick(Minecraft mc) {
		if (mc.player == null || mc.player.connection == null) {
			return;
		}
		// a pause menu (the window lost focus, or Esc) stops the singleplayer server, and with it the commands: close it
		if (mc.gui.screen() instanceof net.minecraft.client.gui.screens.PauseScreen) {
			mc.gui.setScreen(null);
		}
		if (QUEUE.isEmpty() && ++poll % 20 == 0) {
			Path file = mc.gameDirectory.toPath().resolve("devcmds.txt");
			if (Files.exists(file)) {
				try {
					QUEUE.addAll(Files.readAllLines(file));
					Files.delete(file);
				} catch (IOException ignored) {
				}
			}
		}
		if (burstLeft > 0 && --burstTimer <= 0) {
			burstTimer = burstEvery;
			burstLeft--;
			String name = burstName + "_" + String.format("%02d", burstIndex++);
			Screenshot.grab(mc.gameDirectory, name + ".png", mc.gameRenderer.mainRenderTarget(), 1,
				message -> com.mzcod.tacticalmovement.TacticalMovement.LOGGER.info("[devcmds] shot {} saved", name));
		}
		if (spinTicks > 0) {
			spinTicks--;
			mc.player.setYRot(mc.player.getYRot() + spinPerTick);
		}
		if (wait > 0) {
			wait--;
			return;
		}
		String line = QUEUE.poll();
		if (line == null) {
			return;
		}
		line = line.trim();
		if (line.isEmpty()) {
			return;
		}
		com.mzcod.tacticalmovement.TacticalMovement.LOGGER.info("[devcmds] {}", line);
		wait = 4;
		if (line.startsWith("/")) {
			mc.player.connection.sendCommand(line.substring(1));
		} else if (line.startsWith("#slot ")) {
			mc.player.getInventory().setSelectedSlot(Integer.parseInt(line.substring(6).trim()));
		} else if (line.startsWith("#wait ")) {
			wait = Integer.parseInt(line.substring(6).trim());
		} else if (line.startsWith("#score ") && mc.level != null) {
			// a sidebar line set here only (names with spaces, which /scoreboard will not take): #score Zombies Left=24
			String[] kv = line.substring(7).split("=", 2);
			var board = mc.level.getScoreboard();
			var objective = board.getDisplayObjective(net.minecraft.world.scores.DisplaySlot.SIDEBAR);
			if (objective != null) {
				board.getOrCreatePlayerScore(net.minecraft.world.scores.ScoreHolder.forNameOnly(kv[0].trim()), objective)
					.set(Integer.parseInt(kv[1].trim()));
			}
		} else if (line.startsWith("#orbit ")) {
			// "#orbit <yaw offset> <pitch> <distance> <height>" or "#orbit off": the third-person camera parked round the player
			String[] a = line.substring(7).trim().split("\\s+");
			if (a[0].equals("off")) {
				orbit = null;
			} else {
				orbit = new float[] {Float.parseFloat(a[0]), Float.parseFloat(a[1]), a.length > 2 ? Float.parseFloat(a[2]) : 3,
					a.length > 3 ? Float.parseFloat(a[3]) : 0.9F};
				if (mc.player != null) {
					mc.player.sendSystemMessage(net.minecraft.network.chat.Component
						.literal("Camera parked round the player: '#orbit off' returns to the normal camera.")
						.withStyle(net.minecraft.ChatFormatting.GRAY));
				}
			}
		} else if (line.startsWith("#spin ")) {
			String[] a = line.substring(6).trim().split("\\s+");
			spinPerTick = Float.parseFloat(a[0]);
			spinTicks = Integer.parseInt(a[1]);
		} else if (line.startsWith("#focus ")) {
			// "#focus on|off": only what a body / physics test looks at: the HUD hidden (as F1) and the mod's screen effects
			// (fire / snow / blood vignettes) off, so shots are clean and timings are not paid for overlays
			boolean on = line.substring(7).trim().equals("on");
			if (mc.gui.hud.isHidden() != on) {
				mc.gui.hud.toggle();
			}
			com.mzcod.tacticalmovement.client.ScreenFx.setEnabled(!on);
		} else if (line.startsWith("#camera ")) {
			String v = line.substring(8).trim();
			mc.options.setCameraType(v.equals("back") ? net.minecraft.client.CameraType.THIRD_PERSON_BACK
				: v.equals("front") ? net.minecraft.client.CameraType.THIRD_PERSON_FRONT : net.minecraft.client.CameraType.FIRST_PERSON);
		} else if (line.startsWith("#forward ")) {
			mc.options.keyUp.setDown(line.endsWith("on"));
		} else if (line.startsWith("#key ")) {
			// "#key shift|back|jump|left|right|sprint on|off" holds that key (sneaking, walking backwards...)
			String[] k = line.substring(5).trim().split("\\s+");
			var o = mc.options;
			var key = switch (k[0]) {
				case "shift" -> o.keyShift;
				case "back" -> o.keyDown;
				case "jump" -> o.keyJump;
				case "left" -> o.keyLeft;
				case "right" -> o.keyRight;
				case "sprint" -> o.keySprint;
				// or any key by its name (key.tacticalmovement.stance: hold it to go prone)
				default -> java.util.Arrays.stream(o.keyMappings).filter(m -> m.getName().equals(k[0])).findFirst().orElse(null);
			};
			if (key != null && k.length > 1) {
				key.setDown(k[1].equals("on"));
			}
		} else if (line.startsWith("#wheel ")) {
			int next = com.mzcod.tacticalmovement.client.GameHud.nextWeaponSlot(Double.parseDouble(line.substring(7).trim()),
				mc.player.getInventory().getSelectedSlot());
			if (next >= 0) {
				mc.player.getInventory().setSelectedSlot(next);
			}
			com.mzcod.tacticalmovement.TacticalMovement.LOGGER.info("[devcmds] wheel -> slot {}", next);
		} else if (line.equals("#perf")) {
			com.mzcod.tacticalmovement.TacticalMovement.LOGGER.info("[devcmds] perf: hud bands {}", com.mzcod.tacticalmovement.client.HudSway.takePerf());
		} else if (line.equals("#chat")) {
			mc.gui.setScreen(new net.minecraft.client.gui.screens.ChatScreen("", false));
		} else if (line.equals("#close")) {
			mc.gui.setScreen(null);
		} else if (line.startsWith("#mouse ")) {
			// a pretend mouse (gui px) for the chat cards only; "#mouse off" lets the real one back
			String[] xy = line.substring(7).trim().split("\\s+");
			com.mzcod.tacticalmovement.client.ChatFeed.devMouseX = xy[0].equals("off") ? -1 : Integer.parseInt(xy[0]);
			com.mzcod.tacticalmovement.client.ChatFeed.devMouseY = xy[0].equals("off") ? -1 : Integer.parseInt(xy[1]);
		} else if (line.startsWith("#spread ")) {
			// "#spread <deg>" / "#spread off": the legs pinned spread wide (FigurePoses.debugSpreadDeg) to inspect the
			// torso's underside; the pin overrides every held pose's own spread
			String v = line.substring(8).trim();
			com.mzcod.tacticalmovement.client.animation.FigurePoses.debugSpreadDeg = v.equals("off") ? -1F : Float.parseFloat(v);
			com.mzcod.tacticalmovement.TacticalMovement.LOGGER.info("[devcmds] spread {}", v);
		} else if (line.startsWith("#shots ")) {
			String[] a = line.substring(7).trim().split("\\s+");
			burstName = a[0];
			burstLeft = Integer.parseInt(a[1]);
			burstEvery = Math.max(1, Integer.parseInt(a[2]));
			burstTimer = 0;
			burstIndex = 0;
			wait = 0;
		} else if (line.startsWith("#skin ")) {
			// "#skin <name>": the mod's textures/entity/<name>.png as the local player's slim skin (dev: test skins such as ref);
			// "#skin off" back to the real one
			com.mzcod.tacticalmovement.client.debug.DevSkins.set(line.substring(6).trim());
		} else if (line.startsWith("#set ")) {
			// "#set <class under client.> <public static field> <value>": a tuning value changed in place (float, int, boolean)
			String[] a = line.substring(5).trim().split("\\s+");
			try {
				java.lang.reflect.Field f = Class.forName("com.mzcod.tacticalmovement.client." + a[0]).getField(a[1]);
				Class<?> t = f.getType();
				f.set(null, t == float.class ? (Object) Float.parseFloat(a[2]) : t == int.class ? (Object) Integer.parseInt(a[2])
					: t == boolean.class ? (Object) Boolean.parseBoolean(a[2]) : (Object) Double.parseDouble(a[2]));
				com.mzcod.tacticalmovement.TacticalMovement.LOGGER.info("[devcmds] set {}.{} = {}", a[0], a[1], f.get(null));
			} catch (ReflectiveOperationException | RuntimeException ex) {
				com.mzcod.tacticalmovement.TacticalMovement.LOGGER.warn("[devcmds] set failed: {}", ex.toString());
			}
		} else if (line.startsWith("#shot ")) {
			String name = line.substring(6).trim();
			Screenshot.grab(mc.gameDirectory, name + ".png", mc.gameRenderer.mainRenderTarget(), 1,
				message -> com.mzcod.tacticalmovement.TacticalMovement.LOGGER.info("[devcmds] shot {} saved", name));
		}
	}
}
