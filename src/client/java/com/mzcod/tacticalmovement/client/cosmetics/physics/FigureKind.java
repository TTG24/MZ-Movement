package com.mzcod.tacticalmovement.client.cosmetics.physics;

import net.minecraft.client.renderer.entity.state.AvatarRenderState;

/**
 * Which body a player is drawn with: the female figure, the male figure, or the plain Minecraft body. Every animation and
 * pose layer asks this ONE question, so the female and male animation sets never run on the wrong body.
 *
 * The rule lives in Figure (sizeFor: the female figure; maleFor: the male body, for the dressing room's Male pick and wide
 * skins by default); this only reads which one the player's Figure.Shape is.
 */
public enum FigureKind {
	NONE, FEMALE, MALE;

	public static FigureKind of(AvatarRenderState state) {
		Figure.Shape shape = Figure.of(state);
		return shape == null ? NONE : shape.male() ? MALE : FEMALE;
	}

	public boolean female() {
		return this == FEMALE;
	}

	public boolean male() {
		return this == MALE;
	}
}
