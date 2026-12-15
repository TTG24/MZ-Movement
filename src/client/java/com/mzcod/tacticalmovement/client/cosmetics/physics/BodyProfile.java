package com.mzcod.tacticalmovement.client.cosmetics.physics;

/**
 * The human body's proportions for /tacticaledbg human, after the owner's reference (a realistic female figure): the torso
 * an hourglass (shoulders, a narrower waist, hips a little wider than the box) with softly rounded corners, the legs as
 * wide as the hips at the top and shaped thigh, knee, calf and ankle, the arms tapering to the wrist. Pure Java: BodyRig
 * draws the body from it (PartMesh profiles), and the offline previews (tools/body-preview) both.
 */
public final class BodyProfile {
	private BodyProfile() {
	}

	/** The torso's width at row (share of its 8 pixels): narrowing from the shoulders to the waist (row 7.5), out to the hips. */
	public static float width(float row, boolean human) {
		if (!human) {
			return 1;
		}
		return 1 - 0.14F * bell(row, 7.5F, 4.5F) + 0.06F * smooth((row - 8.5F) / 3);
	}

	/** The torso's depth at row (share of its 4 pixels). */
	public static float depth(float row, boolean human) {
		if (!human) {
			return 1;
		}
		return 1 - 0.07F * bell(row, 7.5F, 4.5F) + 0.04F * smooth((row - 8.5F) / 3);
	}

	/** How much the torso's corners are rounded (pixels) in human mode: soft, so the skin's pixels stay where they were. */
	public static final float CORNER = 0.8F;

	/**
	 * Where the box point (x across -4..4, z deep -2..2) at row goes on the profile's cross-section: scaled to the row's width
	 * and depth and, in human mode, with its corners rounded (a point within CORNER of a corner slides onto the arc, keeping its
	 * share of the way along each face). out = {x, z}.
	 */
	public static void crossSection(float x, float z, float row, boolean human, float[] out) {
		float hw = 4 * width(row, human), hd = 2 * depth(row, human);
		float sx = x / 4 * hw, sz = z / 2 * hd;
		if (!human) {
			out[0] = sx;
			out[1] = sz;
			return;
		}
		float rc = Math.min(CORNER, Math.min(hw, hd) * 0.5F);
		float ax = Math.abs(sx), az = Math.abs(sz);
		boolean onFrontBack = Math.abs(Math.abs(z) - 2) < 1e-4F;
		if (onFrontBack && ax > hw - rc) {
			// on the front or back, near a corner: onto the arc, from the face toward the side (0..45 degrees)
			double t = (ax - (hw - rc)) / rc * Math.PI / 4;
			out[0] = Math.signum(sx) * (float) (hw - rc + rc * Math.sin(t));
			out[1] = Math.signum(sz) * (float) (hd - rc + rc * Math.cos(t));
			return;
		}
		if (!onFrontBack && az > hd - rc) {
			// on a side, near a corner: onto the arc, from the side toward the face (90..45 degrees)
			double t = (az - (hd - rc)) / rc * Math.PI / 4;
			out[0] = Math.signum(sx) * (float) (hw - rc + rc * Math.cos(t));
			out[1] = Math.signum(sz) * (float) (hd - rc + rc * Math.sin(t));
			return;
		}
		out[0] = sx;
		out[1] = sz;
	}

	/** How much wider the hips are than the box (the torso's width at its bottom row), which the legs' tops match. */
	public static float hipWidth(boolean human) {
		return width(12, human);
	}

	/** A leg's width at row down it (share of 4 pixels): the hips' width at the top, the thigh tapering to the knee (6), the
	 * calf, a slim ankle. */
	public static float legWidth(float row, boolean human) {
		return human ? profile(row, new float[] {0, hipWidth(true), 3, 1.0F, 6, 0.9F, 8, 0.95F, 12, 0.8F}) : 1;
	}

	public static float legDepth(float row, boolean human) {
		return human ? profile(row, new float[] {0, depth(12, true), 3, 1.0F, 6, 0.9F, 8, 1.0F, 12, 0.85F}) : 1;
	}

	/** An arm's width at row down it: tapering from the shoulder to the wrist. */
	public static float armWidth(float row, boolean human) {
		return human ? profile(row, new float[] {0, 1.0F, 6, 0.9F, 12, 0.85F}) : 1;
	}

	/** Corner rounding (pixels) of the head, the arms and the legs in human mode: soft, so the skin's pixels stay put. */
	public static final float HEAD_CORNER = 1.2F, ARM_CORNER = 0.6F, LEG_CORNER = 0.8F;

	/** The head's shape (a box with softly rounded edges in human mode; a plain box otherwise). */
	public static PartMesh.Profile head(boolean human) {
		return constant(human ? HEAD_CORNER : 0);
	}

	/** How many pixels down a limb its corners facing the body ease from sharp (lying flat on the body) to fully rounded. */
	public static final float JOIN_CORNER_ROWS = 3;

	/** One side's arm (right: the wearer's right arm): rounded, but the corners against the torso sharp at the shoulder. */
	public static PartMesh.Profile arm(boolean human, boolean right) {
		PartMesh.Profile base = joined(arm(human), right, human ? ARM_CORNER : 0);
		if (!human) {
			return base;
		}
		return domed(base, right);
	}

	/** A joined arm profile with the figure's rounded shoulder (armDome) on top. */
	private static PartMesh.Profile domed(PartMesh.Profile base, boolean right) {
		return new PartMesh.Profile() {
			public float width(float row) {
				return base.width(row);
			}

			public float depth(float row) {
				return base.depth(row);
			}

			public float corner(float row) {
				return base.corner(row);
			}

			@Override
			public float corner(float row, boolean cornerRight, boolean back) {
				return base.corner(row, cornerRight, back);
			}

			@Override
			public float domeRows() {
				return ARM_DOME_ROWS;
			}

			@Override
			public void dome(float c, float hw, float hd, float[] xz) {
				armDome(c, hw, hd, xz, right);
			}
		};
	}

	/**
	 * The figure's rounded shoulder (the arm's domed top, PartMesh.Profile.dome): the top edge curves over into the top cap
	 * within ARM_DOME_ROWS rows. Without it the flat top cap met the sides at a hard box edge, which stood up as a sharp ridge
	 * on the shoulder once the arm turned out of the leaned body (sneaking, the tactical crouch, an item held out): the
	 * back-top edge, on the outside of that forward turn, most. So the outer side rounds by ARM_DOME_OUT of the arm's width,
	 * the back top edge by up to ARM_DOME_BACK of its depth and the front one by ARM_DOME_FRONT (little: the front is the
	 * inside of a forward reach, where a sloped top folds over itself as the rows below turn up into it), each easing toward
	 * the body to ARM_DOME_INNER of that; the side against the body does not round, so the arm still lies flat on the chest.
	 */
	public static final float ARM_DOME_ROWS = 2.5F, ARM_DOME_OUT = 0.4F, ARM_DOME_BACK = 0.39F, ARM_DOME_FRONT = 0.08F, ARM_DOME_INNER = 0.27F;

	/** The arm's dome (see ARM_DOME_ROWS) at share c on the cross-section point xz (in place) of the right (right = true) or
	 * left arm, hw / hd the row's half-sizes: the width scaled toward the side against the body, the front and back halves'
	 * depth scaled about the middle by amounts growing toward the outside. All scales, so the outline cannot fold. */
	static void armDome(float c, float hw, float hd, float[] xz, boolean right) {
		if (!(c > 0) || !(hw > 0) || !(hd > 0)) {
			return;
		}
		c = Math.min(c, 1);
		float s = right ? 1 : -1, x = xz[0] * s;
		// 0 at the side against the body, 1 at the outer side
		float t = (x + hw) / (2 * hw);
		t = t < 0 ? 0 : (t > 1 ? 1 : t);
		float fb = (ARM_DOME_INNER + (1 - ARM_DOME_INNER) * smooth(t)) * (xz[1] > 0 ? ARM_DOME_BACK : ARM_DOME_FRONT);
		float keepW = 1 - ARM_DOME_OUT * c, keepD = 1 - 2 * fb * c;
		xz[0] = (-hw + (x + hw) * keepW) * s;
		xz[1] = xz[1] * keepD;
	}

	/** How round a leg is below its top (pixels of corner rounding: about three quarters of a round thigh / calf). */
	public static final float LEG_ROUND = 1.4F;

	/**
	 * One side's leg. At its top exactly the torso's bottom half (outer corners LEG_CORNER as the torso's, the corners toward
	 * the other leg sharp), so the two legs' tops tile the torso's bottom; over the first JOIN_CORNER_ROWS rows every corner
	 * rounds out to LEG_ROUND, so the thigh, knee and calf are round rather than a slab with softened edges.
	 */
	public static PartMesh.Profile leg(boolean human, boolean right) {
		if (!human) {
			return joined(leg(false), right, 0);
		}
		return rounded(leg(true), right);
	}

	/** A leg profile whose top tiles the torso's bottom half (outer corners LEG_CORNER, inner ones sharp), rounding out to
	 * LEG_ROUND over the first JOIN_CORNER_ROWS rows. */
	private static PartMesh.Profile rounded(PartMesh.Profile base, boolean right) {
		return new PartMesh.Profile() {
			public float width(float row) {
				return base.width(row);
			}

			public float depth(float row) {
				return base.depth(row);
			}

			public float corner(float row) {
				return LEG_CORNER + (LEG_ROUND - LEG_CORNER) * smooth(row / JOIN_CORNER_ROWS);
			}

			@Override
			public float corner(float row, boolean cornerRight, boolean back) {
				boolean inner = right != cornerRight;
				return (inner ? 0 : LEG_CORNER) + (LEG_ROUND - (inner ? 0 : LEG_CORNER)) * smooth(row / JOIN_CORNER_ROWS);
			}
		};
	}

	private static PartMesh.Profile joined(PartMesh.Profile base, boolean right, float full) {
		return new PartMesh.Profile() {
			public float width(float row) {
				return base.width(row);
			}

			public float depth(float row) {
				return base.depth(row);
			}

			public float corner(float row) {
				return base.corner(row);
			}

			@Override
			public float corner(float row, boolean cornerRight, boolean back) {
				// the corners on the body's side of the limb: the right limb's left (-x) ones, the left limb's right ones
				boolean inner = right != cornerRight;
				return inner ? full * smooth(row / JOIN_CORNER_ROWS) : base.corner(row);
			}
		};
	}

	/** An arm's shape: tapering to the wrist, softly rounded (human mode). */
	public static PartMesh.Profile arm(boolean human) {
		return new PartMesh.Profile() {
			public float width(float row) {
				return armWidth(row, human);
			}

			public float depth(float row) {
				return armWidth(row, human);
			}

			public float corner(float row) {
				return human ? ARM_CORNER : 0;
			}
		};
	}

	/** A leg's shape: thigh, knee, calf, ankle, softly rounded (human mode). */
	public static PartMesh.Profile leg(boolean human) {
		return new PartMesh.Profile() {
			public float width(float row) {
				return legWidth(row, human);
			}

			public float depth(float row) {
				return legDepth(row, human);
			}

			public float corner(float row) {
				return human ? LEG_CORNER : 0;
			}
		};
	}

	/** The torso's shape (the hourglass), for PartMesh. */
	public static PartMesh.Profile torso(boolean human) {
		return new PartMesh.Profile() {
			public float width(float row) {
				return BodyProfile.width(row, human);
			}

			public float depth(float row) {
				return BodyProfile.depth(row, human);
			}

			public float corner(float row) {
				return human ? CORNER : 0;
			}
		};
	}

	/**
	 * The male body's proportions at one muscle value (0..1): on the same pixel boxes as every skin (8 x 12 x 4 torso, 4 or 3
	 * wide arms, 4 x 12 x 4 legs), so skins map as they always did. Against the female profile: the chest full to the box's
	 * width and a touch deeper, a V-taper to a waist narrower than the chest but not pinched, hips narrower than hers (still
	 * the legs' tops: hipWidth), straighter thighs, slightly thicker arms with a deltoid at the top and a forearm; corners a
	 * little rounder at the shoulders. Muscle widens the chest, arms, thighs and calves and trims the waist; the muscles
	 * themselves are heights (MaleSurface). Immutable and cached per hundredth of muscle (of), so its profile objects are the
	 * same while the muscle is (PartMesh reuses a profile's cross-section by identity).
	 */
	public static final class Male {
		/** The hips' width share: the torso's bottom row and the legs' tops. */
		public static final float HIP = 0.97F, HIP_DEPTH = 1.0F;
		private static final Male[] CACHE = new Male[101];

		public final float muscle;
		private final float[] widthRows, depthRows, legWidthRows, legDepthRows, armRows;
		private final PartMesh.Profile torso, armR, armL, legR, legL;

		/** The male body at muscle m (clamped to 0..1, NaN = 0.5), rounded to a hundredth; one shared instance each. */
		public static Male of(float m) {
			int i = Math.round(MaleSurface.clamp(m) * 100);
			Male c = CACHE[i];
			if (c == null) {
				c = new Male(i / 100F);
				CACHE[i] = c;
			}
			return c;
		}

		private Male(float m) {
			muscle = m;
			widthRows = new float[] {0, 1.0F, 3.5F, 1.0F, 8.5F, 0.93F - 0.04F * m, 12, HIP};
			depthRows = new float[] {0, 1.0F, 4, 1.0F + 0.03F * m, 8.5F, 0.95F - 0.02F * m, 12, HIP_DEPTH};
			legWidthRows = new float[] {0, HIP, 6, 0.9F + 0.02F * m, 8, 0.95F + 0.04F * m, 12, 0.84F};
			legDepthRows = new float[] {0, HIP_DEPTH, 6, 0.9F, 8, 0.98F + 0.03F * m, 12, 0.86F};
			armRows = new float[] {0, 1.0F, 6, 0.9F + 0.03F * m, 8, 0.95F + 0.05F * m, 12, 0.86F};
			Male self = this;
			torso = new PartMesh.Profile() {
				public float width(float row) {
					return self.width(row);
				}

				public float depth(float row) {
					return self.depth(row);
				}

				public float corner(float row) {
					// the shoulders' vertical edges a little rounder than the waist's
					return CORNER;
				}
			};
			PartMesh.Profile arm = new PartMesh.Profile() {
				public float width(float row) {
					return self.armWidth(row);
				}

				public float depth(float row) {
					return self.armWidth(row);
				}

				public float corner(float row) {
					return ARM_CORNER;
				}
			};
			armR = domed(joined(arm, true, ARM_CORNER), true);
			armL = domed(joined(arm, false, ARM_CORNER), false);
			PartMesh.Profile leg = new PartMesh.Profile() {
				public float width(float row) {
					return self.legWidth(row);
				}

				public float depth(float row) {
					return self.legDepth(row);
				}

				public float corner(float row) {
					return LEG_CORNER;
				}
			};
			legR = rounded(leg, true);
			legL = rounded(leg, false);
		}

		/** The torso's width at row (share of its 8 pixels). */
		public float width(float row) {
			return profile(row, widthRows);
		}

		/** The torso's depth at row (share of its 4 pixels). */
		public float depth(float row) {
			return profile(row, depthRows);
		}

		public float hipWidth() {
			return HIP;
		}

		public float legWidth(float row) {
			return profile(row, legWidthRows);
		}

		public float legDepth(float row) {
			return profile(row, legDepthRows);
		}

		/** An arm's width and depth at row (shares). */
		public float armWidth(float row) {
			return profile(row, armRows);
		}

		public PartMesh.Profile torso() {
			return torso;
		}

		/** The head is the figure's (human) head. */
		public PartMesh.Profile head() {
			return HUMAN_HEAD;
		}

		public PartMesh.Profile arm(boolean right) {
			return right ? armR : armL;
		}

		public PartMesh.Profile leg(boolean right) {
			return right ? legR : legL;
		}
	}

	private static final PartMesh.Profile HUMAN_HEAD = head(true);

	private static PartMesh.Profile constant(float corner) {
		return new PartMesh.Profile() {
			public float width(float row) {
				return 1;
			}

			public float depth(float row) {
				return 1;
			}

			public float corner(float row) {
				return corner;
			}
		};
	}

	/** Piecewise smooth (smoothstep between the given rows) through (row, value) pairs. */
	private static float profile(float row, float[] rv) {
		if (row <= rv[0]) {
			return rv[1];
		}
		for (int i = 2; i < rv.length; i += 2) {
			if (row <= rv[i]) {
				float t = (row - rv[i - 2]) / (rv[i] - rv[i - 2]);
				return rv[i - 1] + (rv[i + 1] - rv[i - 1]) * t * t * (3 - 2 * t);
			}
		}
		return rv[rv.length - 1];
	}

	/** 1 at centre, easing (cos^2) to 0 by reach either side. */
	private static float bell(float row, float centre, float reach) {
		float t = Math.abs(row - centre) / reach;
		if (!(t < 1)) {
			return 0;
		}
		float c = (float) Math.cos(Math.PI / 2 * t);
		return c * c;
	}

	private static float smooth(float t) {
		t = t < 0 ? 0 : (t > 1 ? 1 : t);
		return t * t * (3 - 2 * t);
	}
}
