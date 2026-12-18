package com.mzcod.tacticalmovement.client.cosmetics.physics;

/**
 * The general version of TorsoMesh for ANY box-shaped body part (head 8x8x8, arm 4 or 3 wide x 12 x 4, leg 4x12x4, torso
 * 8x12x4): one smooth mesh gridded round the part and down it, its cross-section from a per-row profile (width, depth, corner
 * rounding) with optional heights pushed straight out of it (the torso's female figure), every layer (skin, clothing) this
 * same grid pushed out along its normals by a fixed amount, so the layers share every point, curve and normal and can never
 * cross or flicker against each other.
 *
 * Coordinates are part-local pixels: x across (+ toward the wearer's RIGHT), row down the part (0 at its top .. length at its
 * bottom), z deep (+ toward the BACK; the front face is z = -d/2). Texture coordinates are pixels in the part's box UV layout
 * for (u0, v0, tw): the front/back faces span tw across the geometry's w (a slim 3-wide arm can wear a 4-wide sleeve texture,
 * w=3 tw=4), the sides and the caps span their own face. Pure Java, so the offline previews and checks build exactly what the
 * game draws.
 */
public final class PartMesh {
	/** The part's shape per row: width and depth as shares of w and d (clamped to [0.2, 3] here), and the corner rounding
	 * radius in pixels (clamped to [0, half of the smaller half-size]). */
	public interface Profile {
		float width(float row);

		float depth(float row);

		float corner(float row);

		/** One corner's rounding (pixels): right = the corner on the wearer's right (+x), back = on the back (+z). A limb's
		 * corners facing the body are sharp where it joins the body, so its face lies flat on the body's and the two
		 * meshes meet with no groove. Defaults to corner(row) for all four. */
		default float corner(float row, boolean right, boolean back) {
			return corner(row);
		}

		/** Optional domed top: how many rows down the top edge's rounding reaches (0: none, the top edge a plain box edge,
		 * as every part but the figure's arms). The arm's top cap otherwise meets its sides at a hard right angle, which
		 * shows as a sharp box corner at the shoulder once the arm turns out of the leaned body (sneaking, crouching). */
		default float domeRows() {
			return 0;
		}

		/** With domeRows() > 0: moves the cross-section point xz (x, z pixels, in place) of a row near the top, drawing the
		 * outline in by share c (0..1: 1 at the top row, easing on a quarter circle to 0 at domeRows(), so the top rounds
		 * into the sides tangentially); hw, hd: the row's half-sizes. Must be a monotone map of the cross-section (a scale
		 * along each axis, say), so the ring can never fold over itself. Default: unchanged. */
		default void dome(float c, float hw, float hd, float[] xz) {
		}
	}

	/** Optional heights pushed straight out (horizontally, in the row's plane) from the cross-section: s = pixels round the
	 * part's perimeter from the FRONT face's centre (+ toward the wearer's left), back = whether to measure from the back
	 * face's centre instead (+ toward the wearer's right). Return 0 for none. (The torso's female figure uses this.) */
	public interface Heights {
		float front(float s, float row);

		float back(float s, float row);

		/** Whether shift() moves anything (so plain parts skip it). */
		default boolean shifts() {
			return false;
		}

		/** How far the skin at s (round the front: front = true, else round the back) and row is carried, after the heights:
		 * out[0] along the surface (pixels, + as s grows), out[1] down the rows. The points move, and their texture with
		 * them (the figure's bounce: the soft part and the skin over it move, not just the shape under a still skin). */
		default void shift(float s, float row, boolean front, float[] out) {
			out[0] = 0;
			out[1] = 0;
		}

		/** Changes whenever the heights do (the figure's bounce, once a frame), so a built mesh can be reused until then. */
		default int version() {
			return 0;
		}

		/** Whether crease() gives anything (so other parts skip it). */
		default boolean creases() {
			return false;
		}

		/** How deep in a crease of the heights the point at s (round the front: front = true, else round the back) and row
		 * is, 0..1 (the male body's grooves): kept per point with the build, for a soft shading term (ColorPlacer.crease).
		 * The front's and the back's are added. */
		default float crease(float s, float row, boolean front) {
			return 0;
		}
	}

	/** Receives the mesh's quads: 4 corners each (part-local pixels), their normals and texture pixels (u, v). */
	/** Maps a part-local point and normal (as emit gives them) to wherever it is drawn: out = x, y, z, nx, ny, nz. */
	public interface Placer {
		void place(float x, float row, float z, float nx, float ny, float nz, float[] out);
	}

	public interface Sink {
		void vertex(float x, float row, float z, float nx, float ny, float nz, float u, float v);
	}

	/** A Placer that also gives each point a colour (ARGB): color() is the colour of the point it placed last. With a
	 * ColorSink, emitPlaced works each point's colour out once with its place, and hands it to every corner. */
	public interface ColorPlacer extends Placer {
		int color();

		/** The colour of a point `amount` (0..1, Heights.crease) deep in a crease: by default unchanged. */
		default int crease(int color, float amount) {
			return color;
		}
	}

	/** A Sink that takes each vertex's colour (from a ColorPlacer) as well. */
	public interface ColorSink extends Sink {
		void vertex(float x, float row, float z, float nx, float ny, float nz, float u, float v, int color);

		@Override
		default void vertex(float x, float row, float z, float nx, float ny, float nz, float u, float v) {
			vertex(x, row, z, nx, ny, nz, u, v, 0xFFFFFFFF);
		}
	}

	/** Passes of normal smoothing (as TorsoMesh): in a tight inward crease raw normals converge so sharply that an outer
	 * layer pinched in to meet an inner one; averaging the normals with their neighbours a few times keeps the layers apart. */
	public static final int NORMAL_SMOOTHING = 3;

	/** Sizes and steps are clamped into these ranges, so a zero, negative, huge or NaN input still builds a finite mesh. */
	private static final float MIN_SIZE = 0.25F, MAX_SIZE = 32F, MIN_STEP = 0.1F, MAX_STEP = 4F;

	private final float w, d, length, step, rowStep, frontSpan, sideSpan;
	private final int nFront, nSide, ring, rowCount;

	/** Positions and normals, [row * ring + k], and the scratch the build and emit reuse (no per-frame allocation). */
	private final float[] px, py, pz, nx, ny, nz, sx, sy, sz, pushX, pushZ, arcLen;
	/** The four corners' rounding per row (right/back bit each), and each point's horizontal outward direction (built per
	 * row: the sealed edge rows' directions are needed again at emit, and the rounding eases down the rows). */
	private final float[] rc = new float[4], hdx, hdz;
	private final float[] boxXZ = new float[2], cs = new float[2], la = new float[3], lb = new float[3], lc = new float[3], ld = new float[3], uv2 = new float[2];

	/** A part w x length x d pixels, gridded every `step` pixels round and down; each face gets round(face / step) points
	 * spaced evenly, so every face starts exactly at its corner even when w / step or d / step is not a whole number.
	 * Invalid sizes and steps are clamped (never NaN). Allocates its arrays here, once. */
	public PartMesh(float w, float d, float length, float step) {
		this(w, d, length, step, step);
	}

	/** A part gridded every `step` pixels round it and every `rowStep` down it (a coarser row step costs little smoothness
	 * on a part that curves mostly round its girth, and halves its vertices). */
	public PartMesh(float w, float d, float length, float step, float rowStepWanted) {
		this.w = fixSize(w);
		this.d = fixSize(d);
		this.length = fixSize(length);
		float st = Float.isNaN(step) || step < MIN_STEP ? 0.25F : Math.min(step, MAX_STEP);
		this.step = Math.max(st, MIN_STEP);
		this.nFront = Math.max(1, Math.round(this.w / this.step));
		this.nSide = Math.max(1, Math.round(this.d / this.step));
		float rs = Float.isNaN(rowStepWanted) || rowStepWanted < MIN_STEP ? this.step : Math.min(rowStepWanted, MAX_STEP);
		this.rowCount = Math.max(2, Math.round(this.length / rs) + 1);
		// the row spacing lands exactly on `length` (and equals `step` when length / step is whole, as the torso's is)
		this.rowStep = this.length / (this.rowCount - 1);
		this.frontSpan = this.w / this.nFront;
		this.sideSpan = this.d / this.nSide;
		this.ring = 2 * (this.nFront + this.nSide);
		int n = this.rowCount * this.ring;
		this.px = new float[n];
		this.py = new float[n];
		this.pz = new float[n];
		this.nx = new float[n];
		this.ny = new float[n];
		this.nz = new float[n];
		this.sx = new float[n];
		this.sy = new float[n];
		this.sz = new float[n];
		this.pushX = new float[n];
		this.pushZ = new float[n];
		this.hdx = new float[n];
		this.hdz = new float[n];
		this.arcLen = new float[ring + 1];
		this.placed = new float[n * 6];
		this.shiftRow = new float[ring];
		this.uA = new float[ring];
		this.uB = new float[ring];
		this.baseX = new float[n];
		this.baseZ = new float[n];
		arcLengths();
	}

	private static float fixSize(float v) {
		if (Float.isNaN(v)) {
			return 1F;
		}
		return v < MIN_SIZE ? MIN_SIZE : Math.min(v, MAX_SIZE);
	}

	/** Which face ring point k is on: 0 front, 1 left, 2 back, 3 right. */
	private int face(int k) {
		if (k < nFront) {
			return 0;
		}
		if (k < nFront + nSide) {
			return 1;
		}
		if (k < 2 * nFront + nSide) {
			return 2;
		}
		return 3;
	}

	/** How far along its face (pixels from the face's start) ring point k is, counted on face f; a face's last point is the
	 * next face's first, so the quad ending at the corner asks for it as f's end and reaches the face's full width. */
	private float along(int k, int f) {
		int start = f == 0 ? 0 : f == 1 ? nFront : f == 2 ? nFront + nSide : 2 * nFront + nSide;
		int kk = k < start ? k + ring : k;
		return (kk - start) * (f == 1 || f == 3 ? sideSpan : frontSpan);
	}

	/** The plain box point of ring point k on face f: x across (+ right), z deep (+ back). */
	private void boxPoint(int k, int f, float[] xz) {
		float a = along(k, f);
		float hw = w * 0.5F, hd = d * 0.5F;
		switch (f) {
			case 0 -> { // front: the wearer's right (x +w/2) to the left, at z = -d/2
				xz[0] = hw - a;
				xz[1] = -hd;
			}
			case 1 -> { // left side: front (z -d/2) to back, at x = -w/2
				xz[0] = -hw;
				xz[1] = -hd + a;
			}
			case 2 -> { // back: the wearer's left to the right, at z = +d/2
				xz[0] = -hw + a;
				xz[1] = hd;
			}
			default -> { // right side: back (z +d/2) to front, at x = +w/2
				xz[0] = hw;
				xz[1] = hd - a;
			}
		}
	}

	/** Texture u (pixels) of ring point k counted on face f, in the box layout for (u0, v0, tw): the front/back faces' u
	 * spans tw across the geometry's w (a slim arm may wear a wider sleeve texture), the sides span their own d. */
	private float u(int k, int f) {
		float a = along(k, f);
		return switch (f) {
			case 0 -> (u0 + d) + (a / w) * tw; // front: the wearer's right (x +w/2) at u0 + d
			case 1 -> (u0 + d + tw) + a; // left side: front at u0 + d + tw, back at u0 + 2d + tw
			case 2 -> (u0 + 2 * d + tw) + (a / w) * tw; // back: the wearer's left (x -w/2) at u0 + 2d + tw
			default -> u0 + a; // right side: back at u0, front at u0 + d
		};
	}

	// u0 / v0 / tw are per-emit, but the side UVs are computed per quad; keep them as emit-time fields to stay allocation-free
	private float u0, v0, tw;
	/** emitPlaced's mapped copy of one layer: x, y, z, nx, ny, nz per grid point. */
	private final float[] placed;
	/** emitPlaced's colour per grid point (a ColorPlacer's), made on first use. */
	private int[] placedColor;
	/** Each grid point's crease (Heights.crease, 0..1) from the last build, when its heights have any (creased); made on
	 * first use. */
	private float[] crease;
	private boolean creased;
	/** emit's texture u per ring point k at the start (uA) and the end (uB, counted on k's own face) of quad k: the same for
	 * every row, so worked out once a layer rather than once a quad. */
	private final float[] uA, uB;
	/** The cross-section before any heights (positions x / z per grid point) of the profile last built from: the profile's
	 * answers never change, so a rebuild for new heights (the figure's bounce, every frame) starts from this copy instead of
	 * rounding every corner again. hdx / hdz (pushDirs) depend on it alone too and are kept as they are. */
	private final float[] baseX, baseZ;
	private Profile baseProfile;
	private boolean baseOk;
	/** How many times build() has run (both the cached early return and a full rebuild). The hip seam (BodyRig's HipSeam)
	 * averages the torso's bottom row with the legs' top rows whenever a mesh is rebuilt -- a build re-smooths every normal,
	 * undoing that -- so it watches this counter to know when its averaging is stale. */
	public int builds;
	/** pushHeights' scratch: one ring's shift down the rows, and the two shift() answers. */
	private final float[] shiftRow;
	private final float[] shiftF = new float[2], shiftB = new float[2];
	private final float[] place6 = new float[6], capA = new float[6], capB = new float[6], capC = new float[6];

	/** Signed pixels round the ring from point `centre` to point k (the shorter way round the perimeter, + in the ring's
	 * direction), from the accumulated per-face spacings so it is right when the faces' steps differ. */
	private float arc(int k, int centre) {
		float diff = arcLen[k] - arcLen[centre];
		float p = arcLen[ring];
		if (diff > p * 0.5F) {
			diff -= p;
		} else if (diff < -p * 0.5F) {
			diff += p;
		}
		return diff;
	}

	/** Whether the bottom cap takes the front face's column below its rows (the torso's painted seat) instead of the box's
	 * own bottom face (every other part: on a head that column is the face). */
	public boolean bottomOnFront;

	/** Whether the top / bottom edge row is a seam to another part's mesh (the torso's bottom onto the legs' tops). */
	private boolean sealTop, sealBottom;

	/** Marks the top / bottom edge row as a seam to another part's mesh: there every layer is offset straight out
	 * horizontally along the ring's own direction (hdx/hdz, y untouched), not along the smoothed 3D normal, so two meshes
	 * whose edge rings coincide keep coinciding in every layer. Vertex normals stay the smoothed ones; only positions change. */
	public void seal(boolean top, boolean bottom) {
		this.sealTop = top;
		this.sealBottom = bottom;
	}

	/** Whether the last build had a profile (its corners may be sharp); a plain box keeps the plain diagonal corner pushes. */
	private boolean shaped;
	/** Whether the last build's top is domed (Profile.domeRows): the top cap's rim then takes its normals half from the
	 * rounded sides, so the shading runs on over the cap instead of breaking at its rim. */
	private boolean domed;

	/**
	 * Builds the mesh: each point of the box goes onto the profile's cross-section (the box point scaled to the row's width
	 * and depth, each of its four corners rounded by that corner's corner(row, right, back) like BodyProfile.crossSection),
	 * then the heights move it straight out along the outline's horizontal normal (as TorsoMesh.build does, so the bust and
	 * seat bounce on the shaped torso); normals from the neighbours round and down, smoothed NORMAL_SMOOTHING passes. profile
	 * null = plain box; heights null = none. NaN profile values are clamped (width/depth to [0.2, 3], each corner to [0,
	 * half]), so nothing can come out NaN.
	 */
	/** The most a corner can round, as a share of the part's thinner half-size at that row. */
	public static final float CORNER_CAP = 0.95F;

	public void build(Profile profile, Heights heights) {
		this.shaped = profile != null;
		this.creased = heights != null && heights.creases();
		if (creased && crease == null) {
			crease = new float[px.length];
		}
		float domeRows = profile == null ? 0F : profile.domeRows();
		domeRows = domeRows > 0F && Float.isFinite(domeRows) ? Math.min(domeRows, length) : 0F;
		this.domed = domeRows > 0F;
		// the same profile as last time (a profile answers the same for the same row): its cross-section and directions as
		// they were, exactly; heights only from here on
		if (baseOk && profile == baseProfile) {
			System.arraycopy(baseX, 0, px, 0, px.length);
			System.arraycopy(baseZ, 0, pz, 0, pz.length);
			for (int r = 0; r < rowCount; r++) {
				float row = r * rowStep;
				java.util.Arrays.fill(py, r * ring, (r + 1) * ring, row);
				if (heights != null) {
					pushHeights(r, row, heights);
				}
			}
			normals();
			smoothNormals(NORMAL_SMOOTHING);
			builds++;
			return;
		}
		baseOk = false;
		float hw0 = w * 0.5F, hd0 = d * 0.5F;
		for (int r = 0; r < rowCount; r++) {
			float row = r * rowStep;
			float width = profile == null ? 1F : fixShare(profile.width(row));
			float depth = profile == null ? 1F : fixShare(profile.depth(row));
			float hw = hw0 * width, hd = hd0 * depth;
			// a corner rounds over the outer stretch of each face it joins, so it can take up to the thinner half-size before it
			// meets the next corner along that face (a little less, so every face keeps a sliver of flat and no two ring points
			// land together); half of that, as before, kept a 4-pixel leg a slab with softened edges
			float cap = Math.min(hw, hd) * CORNER_CAP;
			for (int q = 0; q < 4; q++) {
				rc[q] = profile == null ? 0F : clampCorner(profile.corner(row, (q & 1) != 0, (q & 2) != 0), cap);
			}
			for (int k = 0; k < ring; k++) {
				boxPoint(k, face(k), boxXZ);
				int i = r * ring + k;
				if (profile == null) {
					px[i] = boxXZ[0];
					pz[i] = boxXZ[1];
				} else {
					// on a face or a side: the raw box point's face decides which arc branch rounds its corner
					boolean onFace = boxXZ[1] == -hd0 || boxXZ[1] == hd0;
					crossSection(boxXZ[0], boxXZ[1], hw0, hd0, hw, hd, rc, onFace, cs);
					px[i] = cs[0];
					pz[i] = cs[1];
				}
				py[i] = row;
			}
			if (row < domeRows) {
				dome(r, row, domeRows, profile, hw, hd);
			}
			// the directions for every row, sealed edge rows included (emit needs them again, heights or not)
			pushDirs(r);
			System.arraycopy(px, r * ring, baseX, r * ring, ring);
			System.arraycopy(pz, r * ring, baseZ, r * ring, ring);
			if (heights != null) {
				pushHeights(r, row, heights);
			}
		}
		baseProfile = profile;
		baseOk = true;
		normals();
		smoothNormals(NORMAL_SMOOTHING);
		builds++;
	}

	/**
	 * The domed top (Profile.dome): each point of row r moved by the profile by share c of its full doming, c a quarter
	 * circle in the rows (1 at the top, 0 with a vertical tangent at `rows`), so the sides curve over into the top cap.
	 */
	private void dome(int r, float row, float rows, Profile profile, float hw, float hd) {
		float t = 1F - row / rows;
		float c = 1F - (float) Math.sqrt(Math.max(0F, 1F - t * t));
		int base = r * ring;
		for (int k = 0; k < ring; k++) {
			int i = base + k;
			cs[0] = px[i];
			cs[1] = pz[i];
			profile.dome(c, hw, hd, cs);
			if (Float.isFinite(cs[0]) && Float.isFinite(cs[1])) {
				px[i] = cs[0];
				pz[i] = cs[1];
			}
		}
	}

	/** One corner's rounding in pixels: NaN or nothing positive is 0 (sharp), and no corner rounds past half the thinner
	 * half-size (its two arcs would cross). */
	private static float clampCorner(float c, float cap) {
		if (!(c > 0F)) {
			return 0F;
		}
		return Math.min(c, cap);
	}

	private static float fixShare(float v) {
		if (Float.isNaN(v)) {
			return 1F;
		}
		return v < 0.2F ? 0.2F : Math.min(v, 3F);
	}

	/** Where the box point (x across, z deep; hw0/hd0 its half-sizes) lands on the row's cross-section: scaled to hw/hd and,
	 * with a corner's rc > 0, its corners rounded (a point within rc of a corner slides onto that corner's arc, keeping its
	 * share of the way along each face). A corner's geometry depends only on the corner's own position and radius -- the
	 * distance from the corner and rc -- never on the part's half-sizes, so two parts sharing a corner's size and radius (the
	 * torso's bottom on the legs' tops) round it identically. rc is the four corners' rounding (bit 0 = the +x side, bit 1
	 * = the +z side); a sharp corner (< 1e-9) leaves its points on the box. out = {x, z}. */
	private static void crossSection(float x, float z, float hw0, float hd0, float hw, float hd, float[] rc, boolean onFace, float[] out) {
		float sx = x / hw0 * hw, sz = z / hd0 * hd;
		float ax = Math.abs(sx), az = Math.abs(sz);
		boolean right = sx >= 0F, back = sz >= 0F;
		float r = rc[right ? (back ? 3 : 1) : (back ? 2 : 0)];
		if (r > 1e-9F) {
			if (onFace && ax > hw - r) {
				// on the front or back, near a corner: onto the arc, from the face toward the side (0..45 degrees)
				double t = (ax - (hw - r)) / r * Math.PI / 4;
				out[0] = Math.signum(sx) * (float) (hw - r + r * Math.sin(t));
				out[1] = Math.signum(sz) * (float) (hd - r + r * Math.cos(t));
				return;
			}
			if (!onFace && az > hd - r) {
				// on a side, near a corner: onto the arc, from the side toward the face (90..45 degrees)
				double t = (az - (hd - r)) / r * Math.PI / 4;
				out[0] = Math.signum(sx) * (float) (hw - r + r * Math.cos(t));
				out[1] = Math.signum(sz) * (float) (hd - r + r * Math.sin(t));
				return;
			}
		}
		out[0] = sx;
		out[1] = sz;
	}

	/** Each ring point's horizontal outward direction at row r (a unit vector in x/z): the cross-section's outward normal by
	 * central differences round the ring, checked against the direction from the axis -- except at a SHARP corner (rounding
	 * below 1e-4 pixels), where it is the front or back face's own normal, (0, -1) on the front and (0, +1) on the back,
	 * instead of the diagonal the neighbours give: a leg's inner back corner then lies flat against the torso's back and the
	 * two meshes' points move together. Stored per point (hdx/hdz): the heights push along it and emit's sealed edge rows
	 * offset along it, so the two can never disagree. */
	private void pushDirs(int r) {
		int base = r * ring;
		for (int k = 0; k < ring; k++) {
			int k0 = k == 0 ? ring - 1 : k - 1, k1 = k + 1 == ring ? 0 : k + 1, i = base + k;
			float tx = px[base + k1] - px[base + k0], tz = pz[base + k1] - pz[base + k0];
			float hx = -tz, hz = tx;
			if (hx * px[i] + hz * pz[i] < 0) {
				hx = -hx;
				hz = -hz;
			}
			float hl = (float) Math.sqrt(hx * hx + hz * hz);
			if (!(hl > 1e-9F)) {
				hdx[i] = 0;
				hdz[i] = 0;
			} else {
				hdx[i] = hx / hl;
				hdz[i] = hz / hl;
			}
		}
		if (shaped) {
			// the four corner points (one ring point per corner): front-right k 0, front-left nFront, back-left
			// nFront + nSide, back-right 2 * nFront + nSide; a sharp one pushes straight out of its face
			sharpDir(base, 0, 1, false);
			sharpDir(base, nFront, 0, false);
			sharpDir(base, nFront + nSide, 2, true);
			sharpDir(base, 2 * nFront + nSide, 3, true);
		}
	}

	/** A sharp corner's point (rounding below 1e-4 pixels) pushes straight out of the face it sits on -- (0, -1) on the
	 * front, (0, +1) on the back -- not along the diagonal its neighbours give; a rounded corner keeps the diagonal (the
	 * arc's own normal, which the central differences already follow). q is the corner's index (bit 0 = +x, bit 1 = +z). */
	private void sharpDir(int base, int k, int q, boolean back) {
		if (rc[q] < 1e-4F) {
			hdx[base + k] = 0;
			hdz[base + k] = back ? 1F : -1F;
		}
	}

	/** The heights pass, exactly as TorsoMesh.build does it: h = front + back at the point's arc distance from each face's
	 * centre, pushed along the point's stored horizontal direction (pushDirs), then every point pushed at once (so the
	 * surface cannot fold). */
	private void pushHeights(int r, float row, Heights heights) {
		int frontCentre = nFront / 2, backCentre = nFront + nSide + nFront / 2;
		int base = r * ring;
		if (creased) {
			for (int k = 0; k < ring; k++) {
				float c = heights.crease(arc(k, frontCentre), row, true) + heights.crease(arc(k, backCentre), row, false);
				crease[base + k] = c > 0 ? Math.min(1F, c) : 0F; // (NaN: none)
			}
		}
		for (int k = 0; k < ring; k++) {
			int i = base + k;
			float h = heights.front(arc(k, frontCentre), row) + heights.back(arc(k, backCentre), row);
			if (Float.isNaN(h) || h <= 0F) {
				pushX[i] = 0;
				pushZ[i] = 0;
			} else {
				pushX[i] = hdx[i] * h;
				pushZ[i] = hdz[i] * h;
			}
		}
		for (int k = 0; k < ring; k++) {
			int i = base + k;
			px[i] += pushX[i];
			pz[i] += pushZ[i];
		}
		if (!heights.shifts()) {
			return;
		}
		// the skin carried along the surface (round the ring: the direction of growing s, which is growing k on the front
		// and the back faces) and down the rows; directions taken from the pushed ring before anything moves
		for (int k = 0; k < ring; k++) {
			int i = base + k;
			heights.shift(arc(k, frontCentre), row, true, shiftF);
			heights.shift(arc(k, backCentre), row, false, shiftB);
			float ds = shiftF[0] + shiftB[0], dr = shiftF[1] + shiftB[1];
			if (!(ds != 0 || dr != 0) || !Float.isFinite(ds) || !Float.isFinite(dr)) {
				pushX[i] = 0;
				pushZ[i] = 0;
				shiftRow[k] = 0;
				continue;
			}
			int k0 = k == 0 ? ring - 1 : k - 1, k1 = k + 1 == ring ? 0 : k + 1;
			float tx = px[base + k1] - px[base + k0], tz = pz[base + k1] - pz[base + k0];
			float tl = (float) Math.sqrt(tx * tx + tz * tz);
			pushX[i] = tl > 1e-9F ? tx / tl * ds : 0;
			pushZ[i] = tl > 1e-9F ? tz / tl * ds : 0;
			shiftRow[k] = dr;
		}
		for (int k = 0; k < ring; k++) {
			int i = base + k;
			px[i] += pushX[i];
			pz[i] += pushZ[i];
			py[i] += shiftRow[k];
		}
	}

	/** The accumulated perimeter position (pixels) of each ring point, for arc distances when the faces' spacings differ. */
	private void arcLengths() {
		arcLen[0] = 0;
		for (int k = 1; k < ring; k++) {
			arcLen[k] = arcLen[k - 1] + (face(k - 1) == 1 || face(k - 1) == 3 ? sideSpan : frontSpan);
		}
		arcLen[ring] = arcLen[ring - 1] + (face(ring - 1) == 1 || face(ring - 1) == 3 ? sideSpan : frontSpan);
	}

	/** Smooth normals: central differences round the ring (wrapping) and down the rows (clamped), oriented out of the part. */
	private void normals() {
		for (int r = 0; r < rowCount; r++) {
			int r0 = Math.max(0, r - 1), r1 = Math.min(rowCount - 1, r + 1);
			for (int k = 0; k < ring; k++) {
				int k0 = k == 0 ? ring - 1 : k - 1, k1 = k + 1 == ring ? 0 : k + 1;
				int i = r * ring + k;
				float ax = px[r * ring + k1] - px[r * ring + k0], ay = py[r * ring + k1] - py[r * ring + k0], az = pz[r * ring + k1] - pz[r * ring + k0];
				float bx = px[r1 * ring + k] - px[r0 * ring + k], by = py[r1 * ring + k] - py[r0 * ring + k], bz = pz[r1 * ring + k] - pz[r0 * ring + k];
				// round the ring (front -> left -> back -> right) x down the rows
				float cx = ay * bz - az * by, cy = az * bx - ax * bz, cz = ax * by - ay * bx;
				// out of the body: away from the part's axis at this row
				float ox = px[i], oz = pz[i];
				if (cx * ox + cz * oz < 0) {
					cx = -cx;
					cy = -cy;
					cz = -cz;
				}
				float len = (float) Math.sqrt(cx * cx + cy * cy + cz * cz);
				if (len > 1e-9F) {
					nx[i] = cx / len;
					ny[i] = cy / len;
					nz[i] = cz / len;
				} else {
					float ol = (float) Math.sqrt(ox * ox + oz * oz);
					nx[i] = ol > 0 ? ox / ol : 0;
					ny[i] = 0;
					nz[i] = ol > 0 ? oz / ol : 1;
				}
			}
		}
	}

	/** Averages each normal with its four grid neighbours (round the ring wrapping, down the rows clamped), `passes` times. */
	private void smoothNormals(int passes) {
		for (int pass = 0; pass < passes; pass++) {
			for (int r = 0; r < rowCount; r++) {
				int r0 = Math.max(0, r - 1), r1 = Math.min(rowCount - 1, r + 1);
				for (int k = 0; k < ring; k++) {
					int k0 = k == 0 ? ring - 1 : k - 1, k1 = k + 1 == ring ? 0 : k + 1, i = r * ring + k;
					int a = r * ring + k0, b = r * ring + k1, c = r0 * ring + k, d = r1 * ring + k;
					float x = 2 * nx[i] + nx[a] + nx[b] + nx[c] + nx[d], y = 2 * ny[i] + ny[a] + ny[b] + ny[c] + ny[d];
					float z = 2 * nz[i] + nz[a] + nz[b] + nz[c] + nz[d];
					float len = (float) Math.sqrt(x * x + y * y + z * z);
					sx[i] = len > 1e-9F ? x / len : nx[i];
					sy[i] = len > 1e-9F ? y / len : ny[i];
					sz[i] = len > 1e-9F ? z / len : nz[i];
				}
			}
			System.arraycopy(sx, 0, nx, 0, nx.length);
			System.arraycopy(sy, 0, ny, 0, ny.length);
			System.arraycopy(sz, 0, nz, 0, nz.length);
		}
	}

	/** Point i of row r of the layer `offset` pixels out, into out (x, row, z): along the smoothed normal -- or, on a sealed
	 * edge row, straight out horizontally along the ring's own direction (the one the heights push along), y untouched, so
	 * two meshes sealed to each other keep coinciding in every layer even where their 3D normals still differ. A degenerate
	 * direction (a collapsed ring point) falls back to the normal, so nothing can come out stuck or NaN. */
	private void layer(int i, int r, float offset, float[] out) {
		if ((r == 0 && sealTop || r == rowCount - 1 && sealBottom)) {
			float hx = hdx[i], hz = hdz[i];
			if (hx != 0F || hz != 0F) {
				out[0] = px[i] + hx * offset;
				out[1] = py[i];
				out[2] = pz[i] + hz * offset;
				return;
			}
		}
		out[0] = px[i] + nx[i] * offset;
		out[1] = py[i] + ny[i] * offset;
		out[2] = pz[i] + nz[i] * offset;
	}

	/** Grid point i's crease from the last build (Heights.crease, 0..1; 0 when its heights have none). */
	public float crease(int i) {
		return creased ? crease[i] : 0F;
	}

	public int ringSize() {
		return ring;
	}

	public int rows() {
		return rowCount;
	}

	public float x(int i) {
		return px[i];
	}

	public float row(int i) {
		return py[i];
	}

	public float z(int i) {
		return pz[i];
	}

	public float nx(int i) {
		return nx[i];
	}

	public float ny(int i) {
		return ny[i];
	}

	public float nz(int i) {
		return nz[i];
	}

	/** Sets grid point i's normal (the smoothed one emit shades with) -- used to write a normal averaged with another
	 * part's at a seam (HipSeam) back into both meshes' edge rows. */
	public void setNormal(int i, float x, float y, float z) {
		nx[i] = x;
		ny[i] = y;
		nz[i] = z;
	}

	/**
	 * Emits one layer pushed `offset` pixels out along the normals: the side quads round the part, and the caps if asked --
	 * each cap starts exactly on the layer's own edge ring and only its centre stands the offset off (as TorsoMesh's caps
	 * do), so no gap opens round the rim. Texture pixels in the box layout for (u0, v0, tw); 4 vertex() calls per quad.
	 */
	public void emit(float offset, boolean capTop, boolean capBottom, float u0, float v0, float tw, Sink out) {
		this.u0 = u0;
		this.v0 = v0;
		this.tw = tw;
		for (int r = 0; r + 1 < rowCount; r++) {
			for (int k = 0; k < ring; k++) {
				int k1 = k + 1 == ring ? 0 : k + 1, f = face(k);
				int i00 = r * ring + k, i01 = r * ring + k1, i10 = (r + 1) * ring + k, i11 = (r + 1) * ring + k1;
				layer(i00, r, offset, la);
				layer(i01, r, offset, lb);
				layer(i11, r + 1, offset, lc);
				layer(i10, r + 1, offset, ld);
				float ua = u(k, f), ub = u(k1, f), va = v0 + d + r * rowStep, vb = v0 + d + (r + 1) * rowStep;
				out.vertex(la[0], la[1], la[2], nx[i00], ny[i00], nz[i00], ua, va);
				out.vertex(lb[0], lb[1], lb[2], nx[i01], ny[i01], nz[i01], ub, va);
				out.vertex(lc[0], lc[1], lc[2], nx[i11], ny[i11], nz[i11], ub, vb);
				out.vertex(ld[0], ld[1], ld[2], nx[i10], ny[i10], nz[i10], ua, vb);
			}
		}
		if (capTop) {
			cap(0, offset, out);
		}
		if (capBottom) {
			cap(rowCount - 1, offset, out);
		}
	}

	/**
	 * emit, with every point mapped by `placer` ONCE: a grid point is a corner of four quads, and mapping it per corner did
	 * the (costly: frames, blends) placement four times over. The sink gets the placed positions and normals; same quads,
	 * same order, same texture as emit.
	 */
	public void emitPlaced(float offset, boolean capTop, boolean capBottom, float u0, float v0, float tw, Placer placer, Sink out) {
		this.u0 = u0;
		this.v0 = v0;
		this.tw = tw;
		float[] m = placed;
		// a colouring placer into a colour-taking sink: each point's colour worked out with its place, once
		ColorPlacer cp = placer instanceof ColorPlacer c && out instanceof ColorSink ? c : null;
		ColorSink cs = cp != null ? (ColorSink) out : null;
		int[] col = null;
		if (cp != null) {
			if (placedColor == null) {
				placedColor = new int[px.length];
			}
			col = placedColor;
		}
		for (int r = 0; r < rowCount; r++) {
			for (int k = 0; k < ring; k++) {
				int i = r * ring + k;
				layer(i, r, offset, la);
				placer.place(la[0], la[1], la[2], nx[i], ny[i], nz[i], place6);
				System.arraycopy(place6, 0, m, i * 6, 6);
				if (col != null) {
					col[i] = creased && crease[i] > 0 ? cp.crease(cp.color(), crease[i]) : cp.color();
				}
			}
		}
		for (int k = 0; k < ring; k++) {
			int k1 = k + 1 == ring ? 0 : k + 1, f = face(k);
			uA[k] = u(k, f);
			uB[k] = u(k1, f);
		}
		for (int r = 0; r + 1 < rowCount; r++) {
			float va = v0 + d + r * rowStep, vb = v0 + d + (r + 1) * rowStep;
			for (int k = 0; k < ring; k++) {
				int k1 = k + 1 == ring ? 0 : k + 1;
				int p00 = r * ring + k, p01 = r * ring + k1, p10 = (r + 1) * ring + k, p11 = (r + 1) * ring + k1;
				int i00 = p00 * 6, i01 = p01 * 6, i10 = p10 * 6, i11 = p11 * 6;
				float ua = uA[k], ub = uB[k];
				if (cs != null) {
					cs.vertex(m[i00], m[i00 + 1], m[i00 + 2], m[i00 + 3], m[i00 + 4], m[i00 + 5], ua, va, col[p00]);
					cs.vertex(m[i01], m[i01 + 1], m[i01 + 2], m[i01 + 3], m[i01 + 4], m[i01 + 5], ub, va, col[p01]);
					cs.vertex(m[i11], m[i11 + 1], m[i11 + 2], m[i11 + 3], m[i11 + 4], m[i11 + 5], ub, vb, col[p11]);
					cs.vertex(m[i10], m[i10 + 1], m[i10 + 2], m[i10 + 3], m[i10 + 4], m[i10 + 5], ua, vb, col[p10]);
					continue;
				}
				out.vertex(m[i00], m[i00 + 1], m[i00 + 2], m[i00 + 3], m[i00 + 4], m[i00 + 5], ua, va);
				out.vertex(m[i01], m[i01 + 1], m[i01 + 2], m[i01 + 3], m[i01 + 4], m[i01 + 5], ub, va);
				out.vertex(m[i11], m[i11 + 1], m[i11 + 2], m[i11 + 3], m[i11 + 4], m[i11 + 5], ub, vb);
				out.vertex(m[i10], m[i10 + 1], m[i10 + 2], m[i10 + 3], m[i10 + 4], m[i10 + 5], ua, vb);
			}
		}
		if (capTop) {
			capPlaced(0, offset, placer, cp, cs, out);
		}
		if (capBottom) {
			capPlaced(rowCount - 1, offset, placer, cp, cs, out);
		}
	}

	// ---- the outer layer in 3D: voxel walls ----

	/** Whether the texture's texel (u, v), in whole texture pixels, is painted (not transparent). */
	public interface Opacity {
		boolean opaque(int u, int v);
	}

	/** Per cell (row r, ring k: r * ring + k) whether its texel is painted, worked out per emitVoxelWalls. */
	private boolean[] cellOpaque;
	/** The walls' placed corners, cached per grid point, inner/outer and wall direction (8 slots a point, 6 floats each),
	 * valid while wallStamp matches wallFrame: two walls in a row share their corner, placed once. */
	private float[] wallPlaced;
	private int[] wallStamp, wallColor;
	private int wallFrame;
	private final float[] wIn = new float[3], wOut = new float[3], wIn2 = new float[3], wDir = new float[3];
	private final int[] wSlot = new int[4];

	/**
	 * The layer `outer` pixels out as voxels, the way the skin's outer layer is a shell of pixels standing off the body: the
	 * shell itself is the layer emitPlaced draws at `outer` (its unpainted texels cut out by the texture), and this adds the
	 * pixels' sides -- a wall from `inner` up to `outer` along every grid edge between a painted cell and an unpainted one
	 * (round the ring and down the rows), and along the part's open top / bottom rims (not sealed ones) under a painted cell.
	 * Each wall takes its painted texel's colour (the texel's centre, as a voxel's side). Same (u0, v0, tw) layout as the
	 * emitPlaced call for this layer, through the same placer and sink (4 vertex() calls a wall).
	 */
	public void emitVoxelWalls(float inner, float outer, float u0, float v0, float tw, Opacity op, Placer placer, Sink out) {
		this.u0 = u0;
		this.v0 = v0;
		this.tw = tw;
		int cellRows = rowCount - 1, n = rowCount * ring;
		if (cellOpaque == null) {
			cellOpaque = new boolean[cellRows * ring];
			wallPlaced = new float[n * 8 * 6];
			wallStamp = new int[n * 8];
			wallColor = new int[n * 8];
		}
		boolean any = false;
		for (int k = 0; k < ring; k++) {
			int k1 = k + 1 == ring ? 0 : k + 1, f = face(k);
			int tu = (int) Math.floor((u(k, f) + u(k1, f)) * 0.5F);
			for (int r = 0; r < cellRows; r++) {
				boolean o = op.opaque(tu, (int) Math.floor(v0 + d + (r + 0.5F) * rowStep));
				cellOpaque[r * ring + k] = o;
				any |= o;
			}
		}
		if (!any) {
			return;
		}
		if (++wallFrame == 0) {
			java.util.Arrays.fill(wallStamp, 0);
			wallFrame = 1;
		}
		ColorPlacer cp = placer instanceof ColorPlacer c && out instanceof ColorSink ? c : null;
		ColorSink cs = cp != null ? (ColorSink) out : null;
		for (int r = 0; r < cellRows; r++) {
			for (int k = 0; k < ring; k++) {
				int k0 = k == 0 ? ring - 1 : k - 1;
				boolean here = cellOpaque[r * ring + k], left = cellOpaque[r * ring + k0];
				// round the ring: the edge at ring point k, between cell k-1 and cell k, faces the unpainted one
				if (here != left) {
					int painted = here ? k : k0;
					wall(r * ring + k, r, (r + 1) * ring + k, r + 1, 0, here, inner, outer, r, painted, placer, cp, cs, out);
				}
				// down the rows: the edge at row r, between cell r-1 and cell r (or the open rim above row 0)
				int k1 = k + 1 == ring ? 0 : k + 1;
				if (r == 0) {
					if (here && !sealTop) {
						wall(k, 0, k1, 0, 1, true, inner, outer, 0, k, placer, cp, cs, out);
					}
				} else if (here != cellOpaque[(r - 1) * ring + k]) {
					wall(r * ring + k, r, r * ring + k1, r, 1, here, inner, outer, here ? r : r - 1, k, placer, cp, cs, out);
				}
				if (r == cellRows - 1 && here && !sealBottom) {
					wall(rowCount * ring - ring + k, rowCount - 1, rowCount * ring - ring + k1, rowCount - 1, 1, false, inner, outer, r, k,
						placer, cp, cs, out);
				}
			}
		}
	}

	/**
	 * One voxel wall along the grid edge p (row rp) .. q (row rq), from the layer `inner` out to `outer`. type 0: the edge
	 * runs down the rows and the wall faces round the ring; 1: it runs round the ring and the wall faces down the rows. neg:
	 * it faces the other way (back round the ring / up the rows). Textured with cell (cr, ck)'s texel centre.
	 */
	private void wall(int p, int rp, int q, int rq, int type, boolean neg, float inner, float outer, int cr, int ck, Placer placer,
		ColorPlacer cp, ColorSink cs, Sink out) {
		int f = face(ck), ck1 = ck + 1 == ring ? 0 : ck + 1;
		float tu = (float) Math.floor((u(ck, f) + u(ck1, f)) * 0.5F) + 0.5F;
		float tv = (float) Math.floor(v0 + d + (cr + 0.5F) * rowStep) + 0.5F;
		// which way round: the quad's own normal (as the side quads': edge 1 x edge 2) must face the wall's direction
		wallDir(p, rp, type, neg, wDir);
		float fx = wDir[0], fy = wDir[1], fz = wDir[2];
		wallDir(q, rq, type, neg, wDir);
		fx += wDir[0];
		fy += wDir[1];
		fz += wDir[2];
		layer(p, rp, inner, wIn);
		layer(p, rp, outer, wOut);
		layer(q, rq, inner, wIn2);
		float ax = wOut[0] - wIn[0], ay = wOut[1] - wIn[1], az = wOut[2] - wIn[2];
		float bx = wIn2[0] - wIn[0], by = wIn2[1] - wIn[1], bz = wIn2[2] - wIn[2];
		float nxq = ay * bz - az * by, nyq = az * bx - ax * bz, nzq = ax * by - ay * bx;
		boolean flip = nxq * fx + nyq * fy + nzq * fz < 0;
		int dir = type * 2 + (neg ? 1 : 0);
		// corners: inner p, outer p, outer q, inner q (or reversed)
		wSlot[0] = wallVertex(p, rp, false, dir, inner, outer, placer, cp);
		wSlot[flip ? 3 : 1] = wallVertex(p, rp, true, dir, inner, outer, placer, cp);
		wSlot[2] = wallVertex(q, rq, true, dir, inner, outer, placer, cp);
		wSlot[flip ? 1 : 3] = wallVertex(q, rq, false, dir, inner, outer, placer, cp);
		float[] m = wallPlaced;
		for (int c = 0; c < 4; c++) {
			int s = wSlot[c], i = s * 6;
			if (cs != null) {
				cs.vertex(m[i], m[i + 1], m[i + 2], m[i + 3], m[i + 4], m[i + 5], tu, tv, wallColor[s]);
			} else {
				out.vertex(m[i], m[i + 1], m[i + 2], m[i + 3], m[i + 4], m[i + 5], tu, tv);
			}
		}
	}

	/** Grid point i (row r) of a wall placed (once a frame for each slot): inner or outer, its own wall direction as the
	 * normal. Returns its slot in wallPlaced / wallColor. */
	private int wallVertex(int i, int r, boolean outerSide, int dir, float inner, float outer, Placer placer, ColorPlacer cp) {
		int slot = i * 8 + (outerSide ? 4 : 0) + dir;
		if (wallStamp[slot] == wallFrame) {
			return slot;
		}
		wallStamp[slot] = wallFrame;
		layer(i, r, outerSide ? outer : inner, la);
		wallDir(i, r, dir >> 1, (dir & 1) != 0, wDir);
		placer.place(la[0], la[1], la[2], wDir[0], wDir[1], wDir[2], place6);
		System.arraycopy(place6, 0, wallPlaced, slot * 6, 6);
		if (cp != null) {
			wallColor[slot] = cp.color();
		}
		return slot;
	}

	/** The unit direction a wall at grid point i (row r) faces: type 0 round the ring (toward growing k), 1 down the rows
	 * (toward growing row); neg turns it round. */
	private void wallDir(int i, int r, int type, boolean neg, float[] out) {
		int k = i - r * ring;
		float x, y, z;
		if (type == 0) {
			int a = r * ring + (k == 0 ? ring - 1 : k - 1), b = r * ring + (k + 1 == ring ? 0 : k + 1);
			x = px[b] - px[a];
			y = py[b] - py[a];
			z = pz[b] - pz[a];
		} else {
			int a = Math.max(0, r - 1) * ring + k, b = Math.min(rowCount - 1, r + 1) * ring + k;
			x = px[b] - px[a];
			y = py[b] - py[a];
			z = pz[b] - pz[a];
		}
		float l = (float) Math.sqrt(x * x + y * y + z * z);
		if (!(l > 1e-9F)) {
			x = type == 0 ? 1 : 0;
			y = type == 0 ? 0 : 1;
			z = 0;
			l = 1;
		}
		float sg = neg ? -1F / l : 1F / l;
		out[0] = x * sg;
		out[1] = y * sg;
		out[2] = z * sg;
	}

	/** cap, placed: the rim points re-placed with the cap's own normal (once each), the centre once (cp / cs: the colouring
	 * placer and its sink, or null). */
	private void capPlaced(int r, float offset, Placer placer, ColorPlacer cp, ColorSink cs, Sink out) {
		boolean top = r == 0;
		float upY = top ? -1 : 1;
		float cx = 0, cz = 0;
		for (int k = 0; k < ring; k++) {
			cx += px[r * ring + k];
			cz += pz[r * ring + k];
		}
		cx /= ring;
		cz /= ring;
		float ccy = r * rowStep + upY * offset;
		capUv(top, cx, cz, uv2);
		float uc = uv2[0], vc = uv2[1];
		placer.place(cx, ccy, cz, 0, upY, 0, capC);
		int colC = cp != null ? cp.color() : 0;
		boolean soft = top && domed;
		layer(r * ring, r, offset, la);
		rimNormal(r * ring, upY, soft);
		placer.place(la[0], la[1], la[2], rim[0], rim[1], rim[2], capA);
		int colA = cp != null ? cp.color() : 0;
		capUv(top, la[0], la[2], uv2);
		float ua = uv2[0], va = uv2[1];
		for (int k = 0; k < ring; k++) {
			int k1 = k + 1 == ring ? 0 : k + 1;
			layer(r * ring + k1, r, offset, lb);
			rimNormal(r * ring + k1, upY, soft);
			placer.place(lb[0], lb[1], lb[2], rim[0], rim[1], rim[2], capB);
			int colB = cp != null ? cp.color() : 0;
			capUv(top, lb[0], lb[2], uv2);
			float ub = uv2[0], vb = uv2[1];
			if (cs != null) {
				cs.vertex(capA[0], capA[1], capA[2], capA[3], capA[4], capA[5], ua, va, colA);
				cs.vertex(capB[0], capB[1], capB[2], capB[3], capB[4], capB[5], ub, vb, colB);
				cs.vertex(capC[0], capC[1], capC[2], capC[3], capC[4], capC[5], uc, vc, colC);
				cs.vertex(capC[0], capC[1], capC[2], capC[3], capC[4], capC[5], uc, vc, colC);
			} else {
				out.vertex(capA[0], capA[1], capA[2], capA[3], capA[4], capA[5], ua, va);
				out.vertex(capB[0], capB[1], capB[2], capB[3], capB[4], capB[5], ub, vb);
				out.vertex(capC[0], capC[1], capC[2], capC[3], capC[4], capC[5], uc, vc);
				out.vertex(capC[0], capC[1], capC[2], capC[3], capC[4], capC[5], uc, vc);
			}
			System.arraycopy(capB, 0, capA, 0, 6);
			colA = colB;
			ua = ub;
			va = vb;
		}
	}

	private final float[] rim = new float[3];

	/** A cap's rim normal into rim: straight up / down, or on a domed top (soft) halfway to the side's own normal there. */
	private void rimNormal(int i, float upY, boolean soft) {
		if (!soft) {
			rim[0] = 0;
			rim[1] = upY;
			rim[2] = 0;
			return;
		}
		float x = nx[i], y = ny[i] + upY, z = nz[i];
		float l = (float) Math.sqrt(x * x + y * y + z * z);
		if (!(l > 1e-6F)) {
			rim[0] = 0;
			rim[1] = upY;
			rim[2] = 0;
			return;
		}
		rim[0] = x / l;
		rim[1] = y / l;
		rim[2] = z / l;
	}

	/** A cap over ring row r: a fan of quads from the ring to the centroid, textured like the box's top cap (u0+d .. u0+d+tw
	 * across right to left, v0 back .. v0+d front) or bottom cap (u0+d+tw .. u0+d+2tw, v0 front .. v0+d back) face. */
	private void cap(int r, float offset, Sink out) {
		boolean top = r == 0;
		float cyRow = r * rowStep;
		float upY = top ? -1 : 1;
		// the cap's centre: the ring's centroid (the raw ring's, only lifted by the offset, as TorsoMesh does)
		float cx = 0, cz = 0;
		for (int k = 0; k < ring; k++) {
			cx += px[r * ring + k];
			cz += pz[r * ring + k];
		}
		cx /= ring;
		cz /= ring;
		float ccy = cyRow + upY * offset;
		boolean soft = top && domed;
		for (int k = 0; k < ring; k++) {
			int k1 = (k + 1) % ring;
			// the cap starts exactly on this layer's own edge (so no gap opens round the rim), and only its centre stands
			// the offset off the plain cap
			layer(r * ring + k, r, offset, la);
			layer(r * ring + k1, r, offset, lb);
			capUv(top, la[0], la[2], uv2);
			float ua = uv2[0], va = uv2[1];
			capUv(top, lb[0], lb[2], uv2);
			float ub = uv2[0], vb = uv2[1];
			capUv(top, cx, cz, uv2);
			rimNormal(r * ring + k, upY, soft);
			out.vertex(la[0], la[1], la[2], rim[0], rim[1], rim[2], ua, va);
			rimNormal(r * ring + k1, upY, soft);
			out.vertex(lb[0], lb[1], lb[2], rim[0], rim[1], rim[2], ub, vb);
			out.vertex(cx, ccy, cz, 0, upY, 0, uv2[0], uv2[1]);
			out.vertex(cx, ccy, cz, 0, upY, 0, uv2[0], uv2[1]);
		}
	}

	/** Texture pixels of a cap point: the box layout, the point clamped into the box's own cross-section (the layer's rim
	 * can stand outside it). */
	private void capUv(boolean top, float x, float z, float[] uv) {
		float hw = w * 0.5F, hd = d * 0.5F;
		float cx = Math.max(-hw, Math.min(hw, x)), cz = Math.max(-hd, Math.min(hd, z));
		if (top) {
			uv[0] = (u0 + d) + (hw - cx) * (tw / w);
			uv[1] = v0 + (hd - cz);
		} else if (bottomOnFront) {
			// the torso's bottom cap onto the painted seat: the front face's own column (u0+d .. u0+d+tw, the same u as the
			// front face's points at this x), running on down past the front face's rows (v0+d+length .. v0+d+length+d),
			// where the skin paints the seat -- the cap and the torso's lower front are one continuous surface
			uv[0] = (u0 + d) + (hw - cx) * (tw / w);
			uv[1] = v0 + length + hd - cz;
		} else {
			// the box's own bottom face (u0+d+tw .. u0+d+2tw, v0 front .. v0+d back), as Minecraft maps it. Every part but
			// the torso: the front column below the face rows is the FACE on a head (a second face painted under the chin)
			uv[0] = (u0 + d + tw) + (hw - cx) * (tw / w);
			uv[1] = v0 + (cz + hd);
		}
	}
}