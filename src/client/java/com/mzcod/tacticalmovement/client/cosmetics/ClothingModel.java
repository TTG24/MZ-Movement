package com.mzcod.tacticalmovement.client.cosmetics;

import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.player.PlayerModel;

/**
 * A player model that is only clothing. Being a player model it is posed by every animation exactly as the body under it,
 * and drawn by the same bending-body code, which draws it as this piece (see PlayerRig).
 */
public final class ClothingModel extends PlayerModel {
	/** What is drawn, and how far it stands off the body (pixels): a boot goes over a trouser leg, a shirt over a belt. */
	public enum Piece {
		SHIRT(0.40F), PANTS(0.30F), SHOES(0.50F);

		public final float inflate;

		Piece(float inflate) {
			this.inflate = inflate;
		}
	}

	private final Piece piece;

	public ClothingModel(Piece piece, boolean slim) {
		super(LayerDefinition.create(PlayerModel.createMesh(CubeDeformation.NONE, slim), 64, 64).bakeRoot(), slim);
		this.piece = piece;
	}

	public Piece piece() {
		return piece;
	}

	/**
	 * The player this model was last posed for. The model is shared by every player and drawn later than it is posed;
	 * the game poses it again with the right player right before drawing, so at draw time this is the player being drawn
	 * (the cloth physics needs to know whose garment it is moving, and where they are).
	 */
	private net.minecraft.client.renderer.entity.state.AvatarRenderState posedFor;

	@Override
	public void setupAnim(net.minecraft.client.renderer.entity.state.AvatarRenderState state) {
		super.setupAnim(state);
		posedFor = state;
	}

	public net.minecraft.client.renderer.entity.state.AvatarRenderState posedFor() {
		return posedFor;
	}
}
