package com.mzcod.tacticalmovement.client.cosmetics.physics;

import net.minecraft.client.renderer.entity.state.AvatarRenderState;

/**
 * Which body a player is drawn with: the female figure, the male figure, or the plain Minecraft body. Every animation and
 * pose layer asks this ONE question, so the female and male animation sets never run on the wrong body.
 *
 * (Being built: until the male body exists, every figure is FEMALE; the male agent makes of() answer MALE for the players the
 * rule gives the male body: Figure.sizeFor's "Male" pick, and wide skins by default.)
 */
public enum FigureKind {
	NONE, FEMALE, MALE;

	public static FigureKind of(AvatarRenderState state) {
		Figure.Shape shape = Figure.of(state);
		return shape == null ? NONE : FEMALE;
	}

	public boolean female() {
		return this == FEMALE;
	}

	public boolean male() {
		return this == MALE;
	}
}
