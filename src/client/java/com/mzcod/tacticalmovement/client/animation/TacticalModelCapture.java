package com.mzcod.tacticalmovement.client.animation;

import net.minecraft.client.model.player.PlayerModel;

/** The local player's live model, captured each setupAnim by PlayerModelMixin for the debug dumps (/tacticaledbg pronedump). */
public final class TacticalModelCapture {
	public static PlayerModel localModel;

	private TacticalModelCapture() {
	}
}