package com.mzcod.tacticalmovement.client.cosmetics;

import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.player.PlayerModel;

/**
 * A player model that is only clothing. Being a player model it is posed by every animation exactly as the body under it,
 * and drawn by the same bending-body code, which draws it as this piece (see PlayerRig).
 */
public final class ClothingModel extends PlayerModel {
	/**
	 * What is drawn, and how far it stands off the body (pixels): a boot goes over a trouser leg, a shirt over a belt.
	 * inflate: on the box body (the normal one); torso / limbs: on the female figure's meshes, where every layer is the same
	 * mesh pushed out (skin 0, its outer layer 0.25), so each piece needs its own distance to never cross another. The last
	 * four are real armour, drawn this way on figure players only (vanilla's boxes would let the figure poke through).
	 */
	public enum Piece {
		SHIRT(0.40F, 0.75F, 0.5F), PANTS(0.30F, 0.5F, 0.5F), SHOES(0.50F, 0, 0.75F),
		HELMET(1.0F, 0, 1.0F), CHESTPLATE(1.0F, 1.0F, 1.0F), LEGGINGS(0.5F, 0.5F, 0.5F), BOOTS(1.0F, 0, 1.0F);

		public final float inflate;
		/** On the figure: the torso layer's and the arms' or legs' layer's distance out (pixels; 0 = none). */
		public final float torso, limbs;

		Piece(float inflate, float torso, float limbs) {
			this.inflate = inflate;
			this.torso = torso;
			this.limbs = limbs;
		}

		/** Real armour (drawn on figure players only), not a cosmetic. */
		public boolean armour() {
			return ordinal() >= HELMET.ordinal();
		}

		/** Worn on the arms (a shirt's sleeves, a chestplate's), not the legs. */
		public boolean arms() {
			return this == SHIRT || this == CHESTPLATE;
		}
	}

	/** The armour models for figure players (Piece.armour()), [piece][slim], made on first use (render thread). */
	private static final ClothingModel[][] ARMOUR = new ClothingModel[Piece.values().length][2];

	/** The model a figure player's armour piece is drawn with: posed as the body, drawn on its meshes (BodyRig.drawClothing). */
	public static ClothingModel armour(Piece piece, boolean slim) {
		ClothingModel[] m = ARMOUR[piece.ordinal()];
		int k = slim ? 1 : 0;
		if (m[k] == null) {
			m[k] = new ClothingModel(piece, slim);
		}
		return m[k];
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
