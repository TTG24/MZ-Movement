package com.mzcod.tacticalmovement.client.npc;

import java.util.UUID;

/**
 * Which players are a server plugin's NPCs (FancyNpcs, Citizens, ...) rather than people. Plain Java, so
 * tools/cloth-tests/FakePlayerRuleCheck runs it without the game; FakePlayers feeds it what the client knows.
 *
 * A real player always has a tab-list entry, and it is listed: the server sends it (listed) before it spawns the player (the
 * client will not spawn a player without one) and keeps it until they leave. An NPC plugin sends the entry only to carry
 * the skin and keeps it out of the tab list: FancyNpcs (showInTab false) sends it unlisted, Citizens takes it away again a
 * moment after the spawn. Citizens' NPCs also have version 2 UUIDs, which no real player has (online mode: version 4,
 * offline mode: version 3), so they are told apart even when shown in the tab list.
 */
public final class FakePlayerRule {
	private FakePlayerRule() {
	}

	/**
	 * Whether a player entity is an NPC.
	 *
	 * @param exempt   never one: the local player, the mod's own copies of the player (cutscene bodies)
	 * @param hasEntry the client has a tab-list entry (PlayerInfo) for its UUID
	 * @param listed   that entry is shown in the tab list
	 * @param uuid     the entity's UUID
	 */
	public static boolean npc(boolean exempt, boolean hasEntry, boolean listed, UUID uuid) {
		if (exempt) {
			return false;
		}
		if (uuid != null && uuid.version() == 2) {
			return true;
		}
		return !hasEntry || !listed;
	}

	/** The rule's cases: an empty string if they all hold, else one line per case that failed. */
	public static String check() {
		UUID v4 = UUID.fromString("0f3c2a10-5b7e-4c1d-9a2b-3c4d5e6f7a8b");
		UUID v3 = UUID.nameUUIDFromBytes("OfflinePlayer:Steve".getBytes(java.nio.charset.StandardCharsets.UTF_8));
		UUID v2 = UUID.fromString("0f3c2a10-5b7e-2c1d-9a2b-3c4d5e6f7a8b");
		StringBuilder fails = new StringBuilder();
		expect(fails, "listed entry (online player)", npc(false, true, true, v4), false);
		expect(fails, "listed entry (offline-mode player)", npc(false, true, true, v3), false);
		expect(fails, "unlisted entry (FancyNpcs showInTab false)", npc(false, true, false, v4), true);
		expect(fails, "no entry (Citizens after the spawn)", npc(false, false, false, v4), true);
		expect(fails, "version 2 UUID, listed (Citizens shown in tab)", npc(false, true, true, v2), true);
		expect(fails, "local player / own copy, no entry", npc(true, false, false, v4), false);
		expect(fails, "local player / own copy, version 2 UUID", npc(true, true, true, v2), false);
		expect(fails, "no UUID, listed", npc(false, true, true, null), false);
		return fails.toString();
	}

	private static void expect(StringBuilder fails, String name, boolean got, boolean want) {
		if (got != want) {
			fails.append("FAIL ").append(name).append(": ").append(got ? "NPC" : "real").append(", expected ")
				.append(want ? "NPC" : "real").append('\n');
		}
	}
}
