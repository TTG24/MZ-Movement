package com.mzcod.tacticalmovement.client.cutscene.body;

/**
 * A body part as a rounded box: the same sections, skin pixels and UVs as BodyRig.box, but with rounded cross-section
 * corners and domed (flat, rounded-rim) ends, for a debug body that reads as human instead of a stack of boxes.
 *
 * <p>Emits quads (4 {@link Sink#vertex} calls each) with the UVs BodyRig.box gives at the same point, in BodyRig.box's
 * winding. BodyRig.box's quads are wound clockwise seen from outside (the right-hand rule across its vertex order points
 * along the opposite of the normal it passes); this mesh copies that exactly, the code being the truth. The mesh is
 * watertight by construction: side strips, caps and domed ends all share ring points exactly (the same floats), so every
 * interior edge is used by exactly two quads.
 */
public final class RoundMesh {
	/** Receives quads: exactly 4 vertex() calls per quad, in BodyRig.box's winding, with outward normals. */
	public interface Sink {
		void vertex(float x, float y, float z, float u, float v, float nx, float ny, float nz);
	}

	private RoundMesh() {
	}

	private static final float PX = 1 / 16f;
	private static final float HALF_PI = (float) Math.PI / 2;

	// One cross-section ring of the mesh: centre, frame, half sizes, and its perimeter sample positions/UVs/normals.
	// Every ring has the same sample layout (front flat, arc, side flat, arc, back flat, arc, side flat, arc), so ring
	// k and ring k+1 pair sample-for-sample into quads with no T-junctions. f0 holds centre + frame for interpolating
	// subdivision rings; inset/phi/endSign describe the dome tilt so subdividing between a dome ring and a side ring
	// fades the normal tilt smoothly.
	private static final class Ring {
		float cx, cy, cz, rx, ry, rz, ux, uy, uz, fx, fy, fz;
		float[] f0 = new float[12];
		float hw, hd, rc; // half sizes and corner radius, blocks
		float row; // this ring's UV row in pixels (side UVs: v = v0 + d + row)
		float inset, phi, endSign;
		float[] px = new float[0], py = new float[0], pz = new float[0]; // positions, blocks
		float[] u = new float[0], v = new float[0]; // UVs, pixels
		float[] nx = new float[0], ny = new float[0], nz = new float[0]; // outward normals
	}

	public static void box(float[] sections, float w, float d, float tw, float u0, float v0, float inflate, float corner,
		float roundTop, float roundBottom, boolean capTop, boolean capBottom, Sink out) {
		if (sections == null || sections.length < 26 || (sections.length % 13) != 0) {
			return;
		}
		int n = sections.length / 13;
		if (!(w > 0) || !(d > 0) || !(tw > 0) || !(inflate >= 0)) {
			return;
		}
		if (!Float.isFinite(w) || !Float.isFinite(d) || !Float.isFinite(tw) || !Float.isFinite(u0) || !Float.isFinite(v0)
			|| !Float.isFinite(inflate) || !Float.isFinite(corner) || !Float.isFinite(roundTop) || !Float.isFinite(roundBottom)) {
			return;
		}
		float[][] sec = new float[n][13];
		for (int i = 0; i < n; i++) {
			System.arraycopy(sections, i * 13, sec[i], 0, 13);
			for (int k = 0; k < 13; k++) {
				if (!Float.isFinite(sec[i][k])) {
					return; // junk in, nothing out: never NaN
				}
			}
			if (len(sec[i], 6) < 1e-6f || len(sec[i], 9) < 1e-6f) {
				return;
			}
		}
		// Handedness of the given frames: BodyRig builds right = front x up, but mirror() flips right, so take the sign
		// from the first section rather than assuming it.
		float[] s0 = sec[0];
		float crx = s0[10] * s0[8] - s0[11] * s0[7], cry = s0[11] * s0[6] - s0[9] * s0[8], crz = s0[9] * s0[7] - s0[10] * s0[6];
		float handed = s0[3] * crx + s0[4] * cry + s0[5] * crz;
		if (!(Math.abs(handed) > 1e-7f)) {
			return;
		}
		float sgn = handed > 0 ? 1 : -1;
		float hwp = w / 2 + inflate, hdp = d / 2 + inflate; // half sizes in pixels
		float hw = hwp * PX, hd = hdp * PX;
		float rc = Math.max(0, Math.min(corner, Math.min(hwp, hdp) - 0.01f)) * PX;
		if (rc > 0) {
			rc = Math.min(rc, Math.min(hw - 0.01f * PX, hd - 0.01f * PX));
		}
		// Effective geometric ends: the end sections pushed out along up by inflate, as BodyRig.box does
		float row0 = s0[12], rowLast = sec[n - 1][12];
		float rowTop = row0 - inflate, rowBot = rowLast + inflate;
		float len = rowBot - rowTop;
		if (!(len > 1e-4f)) {
			return;
		}
		float rlim = Math.min(hwp, hdp) - 0.01f;
		float rt = Math.max(0, Math.min(roundTop, Math.min(rlim, len / 2)));
		float rb = Math.max(0, Math.min(roundBottom, Math.min(rlim, Math.max(0, len - rt - 1e-3f))));
		// Perimeter sampling: flats in steps of at most 0.5 px, each corner arc in at least 3 steps per half. With no
		// corner radius the arcs would collapse onto single corner points and their quads would reuse the corner edge
		// many times over, so with rcp = 0 they are left out entirely and the flats meet at the corners instead.
		float rcp = rc * 16;
		int nfw = Math.max(1, (int) Math.ceil(2 * (hwp - rcp) / 0.5f));
		int nfd = Math.max(1, (int) Math.ceil(2 * (hdp - rcp) / 0.5f));
		int nArc = rcp > 0 ? 5 : 0; // per arc: three samples on the first face's half, two on the second's
		int per = 2 * (nfw + 1) + 2 * (nfd + 1) + 4 * nArc;
		int[] face = new int[per];
		float[] qq = new float[per], tt = new float[per];
		int[] fa = new int[per], fb = new int[per]; // an arc sample's corner: the two faces it rolls between
		{
			int j = 0;
			float flw = hwp - rcp, fld = hdp - rcp;
			// front flat: lateral from +flw to -flw (BodyRig's front quad runs +R to -R)
			for (int k = 0; k <= nfw; k++) {
				face[j] = 0; qq[j] = flw - 2 * flw * k / nfw; tt[j] = -1; j++;
			}
			if (nArc > 0) {
				j = arcSamples(face, qq, tt, fa, fb, j, 0, 3, rcp, flw, fld);
			}
			for (int k = 0; k <= nfd; k++) {
				face[j] = 3; qq[j] = fld - 2 * fld * k / nfd; tt[j] = -1; j++;
			}
			if (nArc > 0) {
				j = arcSamples(face, qq, tt, fa, fb, j, 3, 1, rcp, flw, fld);
			}
			for (int k = 0; k <= nfw; k++) {
				face[j] = 1; qq[j] = -flw + 2 * flw * k / nfw; tt[j] = -1; j++;
			}
			if (nArc > 0) {
				j = arcSamples(face, qq, tt, fa, fb, j, 1, 2, rcp, flw, fld);
			}
			for (int k = 0; k <= nfd; k++) {
				face[j] = 2; qq[j] = -fld + 2 * fld * k / nfd; tt[j] = -1; j++;
			}
			if (nArc > 0) {
				j = arcSamples(face, qq, tt, fa, fb, j, 2, 0, rcp, flw, fld);
			}
		}
		// Rings, top to bottom. Key rings: the domes' rings (quarter-circle profile, rings at most 0.5 px apart) and the
		// sections' own rings whose geometric height lies outside the domes. An end section's ring would sit inside its
		// dome's region (its centre is pushed out to the geometric end), so the dome's full-size ring takes its place;
		// gaps between key rings are then subdivided to at most 1 px of row (rule 3), interpolating centre and axes and
		// re-orthonormalising every ring. A ring's row is its UV row: dome rings follow BodyRig's convention that the
		// pushed-out end keeps its section's row (row0 + e at the top, rowLast - e at the bottom, so rows always run
		// top to bottom).
		int domeT = rt > 0 ? Math.max(4, (int) Math.ceil(rt / 0.5f)) : 0;
		int domeB = rb > 0 ? Math.max(4, (int) Math.ceil(rb / 0.5f)) : 0;
		java.util.ArrayList<Ring> keys = new java.util.ArrayList<>();
		if (rt > 0) {
			for (int k = domeT; k >= 0; k--) {
				float phi = HALF_PI * k / domeT;
				float e = rt * (1 - (float) Math.sin(phi));
				float inset = rt * (1 - (float) Math.cos(phi));
				keys.add(mkRing(sec[0], sgn, (inflate - e) * PX, row0 + e, inset, phi, 1, face, qq, tt, fa, fb, hwp, hdp, rcp));
			}
		}
		float lastH = -1e9f;
		float topBound = rowTop + rt, botBound = rowBot - rb;
		for (int i = 0; i < n; i++) {
			float h = sec[i][12] - (i == 0 ? inflate : 0) + (i == n - 1 ? inflate : 0);
			if (h < topBound - 1e-4f || h > botBound + 1e-4f || h < lastH + 1e-4f) {
				continue;
			}
			float uOff = i == 0 ? inflate * PX : (i == n - 1 ? -inflate * PX : 0);
			keys.add(mkRing(sec[i], sgn, uOff, sec[i][12], 0, 0, 0, face, qq, tt, fa, fb, hwp, hdp, rcp));
			lastH = h;
		}
		if (rb > 0) {
			for (int k = 0; k <= domeB; k++) {
				float phi = HALF_PI * k / domeB;
				float e = rb * (1 - (float) Math.sin(phi));
				float inset = rb * (1 - (float) Math.cos(phi));
				keys.add(mkRing(sec[n - 1], sgn, (e - inflate) * PX, rowLast - e, inset, phi, -1, face, qq, tt, fa, fb, hwp, hdp, rcp));
			}
		}
		java.util.ArrayList<Ring> list = new java.util.ArrayList<>();
		for (int i = 0; i < keys.size(); i++) {
			Ring a = keys.get(i);
			list.add(a);
			if (i + 1 >= keys.size()) {
				break;
			}
			Ring b = keys.get(i + 1);
			int inner = (int) Math.ceil(Math.abs(b.row - a.row) - 1f);
			float[] syn = new float[13];
			for (int s = 1; s <= inner; s++) {
				float t = (float) s / (inner + 1);
				for (int k = 0; k < 12; k++) {
					syn[k] = a.f0[k] + (b.f0[k] - a.f0[k]) * t; // centre, right, up, front lerped; row set below
				}
				syn[12] = a.row + (b.row - a.row) * t;
				float inset = a.inset + (b.inset - a.inset) * t, phi = a.phi + (b.phi - a.phi) * t;
				float endSign = a.endSign + (b.endSign - a.endSign) * t;
				list.add(mkRing(syn, sgn, 0, syn[12], inset, phi, endSign, face, qq, tt, fa, fb, hwp, hdp, rcp));
			}
		}
		Ring[] rings = list.toArray(new Ring[0]);
		// Side UVs and normals per sample (positions were set in mkRing)
		for (Ring r : rings) {
			skin(r, face, qq, hwp, hdp, tw, u0, d, v0);
		}
		// Side strips: one quad per ring pair and perimeter sample, in BodyRig.box's cyclic order (top start, top end,
		// bottom end, bottom start), which is the winding BodyRig.box itself emits (clockwise seen from outside).
		for (int k = 0; k + 1 < rings.length; k++) {
			Ring a = rings[k], b = rings[k + 1];
			for (int j = 0; j < per; j++) {
				sideQuad(out, a, j, b, (j + 1) % per);
			}
		}
		if (capTop) {
			cap(rings[0], true, tw, u0, v0, d, out);
		}
		if (capBottom) {
			cap(rings[rings.length - 1], false, tw, u0, v0, d, out);
		}
	}

	private static float len(float[] a, int o) {
		return (float) Math.sqrt(a[o] * a[o] + a[o + 1] * a[o + 1] + a[o + 2] * a[o + 2]);
	}

	private static final float[] ARC_TH = { (float) Math.PI / 12, (float) Math.PI / 6, (float) Math.PI / 4,
		(float) Math.PI / 3, 5 * (float) Math.PI / 12 };

	/**
	 * Fills the five samples of one corner arc, which rolls from faceA's flat (theta 0) to faceB's flat (theta PI/2):
	 * three samples on faceA's half, two on faceB's half (theta PI/2 is the next flat's first sample, not repeated), so
	 * each half gets three steps as the rules require. Every sample keeps the UV of the plain-rectangle boundary point it
	 * rolled from (rule 2): flatHalf + rcp*4*theta/PI on faceA's half, flatHalf + rcp*(2 - 4*theta/PI) on faceB's half,
	 * both signed by which end of the flat the arc meets.
	 */
	private static int arcSamples(int[] face, float[] qq, float[] tt, int[] fa, int[] fb, int j, int faceA, int faceB,
			float rcp, float flw, float fld) {
		float sa = (faceA == 1 || faceA == 2) ? 1 : -1;
		float sb = (faceB == 0 || faceB == 3) ? 1 : -1;
		float ha = faceA <= 1 ? flw : fld, hb = faceB <= 1 ? flw : fld;
		for (int k = 0; k < 5; k++) {
			float t = ARC_TH[k];
			fa[j] = faceA;
			fb[j] = faceB;
			tt[j] = t;
			if (k < 3) {
				face[j] = faceA;
				qq[j] = sa * (ha + rcp * 4 * t / (float) Math.PI);
			} else {
				face[j] = faceB;
				qq[j] = sb * (hb + rcp * (2 - 4 * t / (float) Math.PI));
			}
			j++;
		}
		return j;
	}

	/**
	 * Builds one ring: orthonormalises the given frame keeping up exact and deriving right from the given handedness
	 * (BodyRig's mirror() flips right, so the sign cannot be assumed), shrinks the cross-section by inset pixels, and
	 * samples the shared perimeter layout into positions and normals tilted toward the end by phi (rule 4). uOff shifts
	 * the centre along the given up axis (the inflate push and the dome's e offset); row is this ring's UV row.
	 */
	private static Ring mkRing(float[] s, float sgn, float uOff, float row, float inset, float phi, float endSign,
			int[] face, float[] qq, float[] tt, int[] fa, int[] fb, float hwp, float hdp, float rcp) {
		Ring r = new Ring();
		float ux = s[6], uy = s[7], uz = s[8];
		float ul = (float) Math.sqrt(ux * ux + uy * uy + uz * uz);
		if (!(ul > 1e-9f)) {
			ux = 0; uy = 1; uz = 0; ul = 1; // validation rejects these; stay finite whatever happens
		}
		ux /= ul; uy /= ul; uz /= ul;
		r.cx = s[0] + ux * uOff;
		r.cy = s[1] + uy * uOff;
		r.cz = s[2] + uz * uOff;
		float fu = s[9] * ux + s[10] * uy + s[11] * uz;
		float fx = s[9] - ux * fu, fy = s[10] - uy * fu, fz = s[11] - uz * fu;
		float fl = (float) Math.sqrt(fx * fx + fy * fy + fz * fz);
		if (!(fl > 1e-6f)) {
			// front parallel to up: pick any perpendicular
			float tx = Math.abs(uy) < 0.9f ? 0 : 1, ty = Math.abs(uy) < 0.9f ? 1 : 0, tz = 0;
			float tu = tx * ux + ty * uy + tz * uz;
			fx = tx - ux * tu;
			fy = ty - uy * tu;
			fz = tz - uz * tu;
			fl = (float) Math.sqrt(fx * fx + fy * fy + fz * fz);
		}
		fx /= fl; fy /= fl; fz /= fl;
		float rx = sgn * (fy * uz - fz * uy), ry = sgn * (fz * ux - fx * uz), rz = sgn * (fx * uy - fy * ux);
		r.rx = rx; r.ry = ry; r.rz = rz;
		r.fx = uy * rz - uz * ry; r.fy = uz * rx - ux * rz; r.fz = ux * ry - uy * rx; // up x right: exactly orthonormal
		r.ux = ux; r.uy = uy; r.uz = uz;
		r.f0[0] = r.cx; r.f0[1] = r.cy; r.f0[2] = r.cz;
		r.f0[3] = rx; r.f0[4] = ry; r.f0[5] = rz;
		r.f0[6] = ux; r.f0[7] = uy; r.f0[8] = uz;
		r.f0[9] = r.fx; r.f0[10] = r.fy; r.f0[11] = r.fz;
		float hwx = hwp - inset, hdx = hdp - inset; // half sizes in pixels
		// Rule 4's rc' = min(rc, hw', hd') with a 0.02 px epsilon: at a dome tip the flats shrink to almost nothing, and
		// keeping them at least 0.02 px wide stops the tip ring's and the cap's inner ring's samples collapsing onto one
		// point at 1e-4-block resolution, which would pile the cap's tiny quads onto shared edges.
		float rcx = Math.max(0, Math.min(rcp, Math.min(hwx, hdx) - 0.02f));
		float flw = hwp - rcp, fld = hdp - rcp;
		float sw = flw > 1e-6f ? (hwx - rcx) / flw : 0, sd = fld > 1e-6f ? (hdx - rcx) / fld : 0;
		int per = face.length;
		r.px = new float[per]; r.py = new float[per]; r.pz = new float[per];
		r.nx = new float[per]; r.ny = new float[per]; r.nz = new float[per];
		r.hw = hwx * PX; r.hd = hdx * PX; r.rc = rcx * PX; r.row = row;
		r.inset = inset; r.phi = phi; r.endSign = endSign;
		float cp = (float) Math.cos(phi), sp = (float) Math.sin(phi) * endSign;
		for (int j = 0; j < per; j++) {
			float a, b, na, nb;
			if (tt[j] < 0) {
				switch (face[j]) {
					case 0 -> { a = qq[j] * sw; b = hdx; na = 0; nb = 1; }
					case 1 -> { a = qq[j] * sw; b = -hdx; na = 0; nb = -1; }
					case 2 -> { a = hwx; b = qq[j] * sd; na = 1; nb = 0; }
					default -> { a = -hwx; b = qq[j] * sd; na = -1; nb = 0; }
				}
			} else {
				float t = tt[j], ct = (float) Math.cos(t), st = (float) Math.sin(t);
				int A = fa[j], B = fb[j];
				float scx = (A == 2 || B == 2) ? 1 : -1, scy = (A == 0 || B == 0) ? 1 : -1;
				// the two faces' outward normals in the (right, front) plane
				float aax = A == 2 ? 1 : (A == 3 ? -1 : 0), aay = A == 0 ? 1 : (A == 1 ? -1 : 0);
				float abx = B == 2 ? 1 : (B == 3 ? -1 : 0), aby = B == 0 ? 1 : (B == 1 ? -1 : 0);
				na = aax * ct + abx * st;
				nb = aay * ct + aby * st;
				a = scx * (hwx - rcx) + rcx * na;
				b = scy * (hdx - rcx) + rcx * nb;
			}
			r.px[j] = r.cx + (r.rx * a + r.fx * b) * PX;
			r.py[j] = r.cy + (r.ry * a + r.fy * b) * PX;
			r.pz[j] = r.cz + (r.rz * a + r.fz * b) * PX;
			float wx = r.rx * na + r.fx * nb, wy = r.ry * na + r.fy * nb, wz = r.rz * na + r.fz * nb;
			r.nx[j] = wx * cp + r.ux * sp;
			r.ny[j] = wy * cp + r.uy * sp;
			r.nz[j] = wz * cp + r.uz * sp;
		}
		return r;
	}

	/**
	 * Fills one ring's side UVs with BodyRig.box's rule: all four sides at v = v0 + d + row, and u from the sample's
	 * full-size lateral coordinate on its face (arc samples keep the UV of the plain-boundary point they rolled from, so
	 * that coordinate is the pre-rounding one).
	 */
	private static void skin(Ring r, int[] face, float[] qq, float hwp, float hdp, float tw, float u0, float d, float v0) {
		int per = face.length;
		r.u = new float[per];
		r.v = new float[per];
		float v = v0 + d + r.row, side = u0 + d;
		for (int j = 0; j < per; j++) {
			float q = qq[j];
			switch (face[j]) {
				case 0 -> r.u[j] = side + tw * (hwp - q) / (2 * hwp);
				case 1 -> r.u[j] = side + d + tw + tw * (q + hwp) / (2 * hwp);
				case 2 -> r.u[j] = u0 + d * (q + hdp) / (2 * hdp);
				default -> r.u[j] = side + tw + d * (hdp - q) / (2 * hdp); // left spans d px: u0+d+tw at +front to u0+2d+tw at -front
			}
			r.v[j] = v;
		}
	}

	/**
	 * Emits a flat cap over an end ring: rings scaled uniformly toward the ring's centre (the outer ring IS the side
	 * surface's ring, the same floats, so the mesh stays watertight) plus a fan to the centre, spaced at most 1 px, with
	 * the cap's UVs stretched over the whole cap rectangle so every skin pixel still shows (rule 4). The winding copies
	 * BodyRig.box's cap quads. BodyRig's bottom cap runs v0 at -front to v0+d at +front, same as its top cap, so both
	 * caps use the same v rule here (the task text's opposite bottom-v disagrees with the code; the code is the truth).
	 */
	private static void cap(Ring e, boolean top, float tw, float u0, float v0, float d, Sink out) {
		int per = e.px.length;
		float hwx = e.hw * 16, hdx = e.hd * 16;
		if (!(hwx > 1e-6f) || !(hdx > 1e-6f)) {
			return; // nothing sensible to emit on a collapsed cross-section
		}
		// Outline offsets from the cap centre: positions in blocks, and the same offsets in pixels along right/front
		float[] ox = new float[per], oy = new float[per], oz = new float[per];
		float[] oa = new float[per], ob = new float[per];
		float maxD = 0;
		for (int j = 0; j < per; j++) {
			ox[j] = e.px[j] - e.cx;
			oy[j] = e.py[j] - e.cy;
			oz[j] = e.pz[j] - e.cz;
			oa[j] = (ox[j] * e.rx + oy[j] * e.ry + oz[j] * e.rz) * 16;
			ob[j] = (ox[j] * e.fx + oy[j] * e.fy + oz[j] * e.fz) * 16;
			float m = oa[j] * oa[j] + ob[j] * ob[j];
			if (m > maxD) {
				maxD = m;
			}
		}
		int K = Math.max(2, (int) Math.ceil((float) Math.sqrt(maxD))); // ring spacing at most 1 px (rule 4)
		float nx = top ? e.ux : -e.ux, ny = top ? e.uy : -e.uy, nz = top ? e.uz : -e.uz;
		float uBase = top ? u0 + d : u0 + d + tw; // cap u runs u0+d..u0+d+tw (top) or u0+d+tw..u0+d+2tw (bottom)
		for (int k = 0; k + 1 < K; k++) {
			float t0 = 1 - (float) k / K, t1 = 1 - (float) (k + 1) / K;
			for (int j = 0; j < per; j++) {
				int j2 = (j + 1) % per;
				// Corner 0 is the outer ring: the side surface's last ring, the exact same floats, so the cap and the
				// side share their boundary edge bit-for-bit and the mesh stays watertight.
				float x0, y0, z0, x3, y3, z3;
				if (k == 0) {
					x0 = e.px[j]; y0 = e.py[j]; z0 = e.pz[j];
					x3 = e.px[j2]; y3 = e.py[j2]; z3 = e.pz[j2];
				} else {
					x0 = e.cx + t0 * ox[j]; y0 = e.cy + t0 * oy[j]; z0 = e.cz + t0 * oz[j];
					x3 = e.cx + t0 * ox[j2]; y3 = e.cy + t0 * oy[j2]; z3 = e.cz + t0 * oz[j2];
				}
				float x1 = e.cx + t1 * ox[j], y1 = e.cy + t1 * oy[j], z1 = e.cz + t1 * oz[j];
				float x2 = e.cx + t1 * ox[j2], y2 = e.cy + t1 * oy[j2], z2 = e.cz + t1 * oz[j2];
				// Cap UVs: the grid's (a, b) in pixels, stretched over the whole cap rectangle (rule 4)
				float a0 = t0 * oa[j], b0 = t0 * ob[j], a1 = t1 * oa[j], b1 = t1 * ob[j];
				float a2 = t1 * oa[j2], b2 = t1 * ob[j2], a3 = t0 * oa[j2], b3 = t0 * ob[j2];
				// With no corner radius two neighbouring outline samples are the same corner point and this quad
				// collapses onto a segment; keeping it would use the corner's radial edge four times instead of twice
				if (flatQuad(x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3)) {
					continue;
				}
				if (top) {
					capVert(out, x0, y0, z0, a0, b0, uBase, tw, hwx, v0, d, hdx, nx, ny, nz);
					capVert(out, x1, y1, z1, a1, b1, uBase, tw, hwx, v0, d, hdx, nx, ny, nz);
					capVert(out, x2, y2, z2, a2, b2, uBase, tw, hwx, v0, d, hdx, nx, ny, nz);
					capVert(out, x3, y3, z3, a3, b3, uBase, tw, hwx, v0, d, hdx, nx, ny, nz);
				} else {
					capVert(out, x0, y0, z0, a0, b0, uBase, tw, hwx, v0, d, hdx, nx, ny, nz);
					capVert(out, x3, y3, z3, a3, b3, uBase, tw, hwx, v0, d, hdx, nx, ny, nz);
					capVert(out, x2, y2, z2, a2, b2, uBase, tw, hwx, v0, d, hdx, nx, ny, nz);
					capVert(out, x1, y1, z1, a1, b1, uBase, tw, hwx, v0, d, hdx, nx, ny, nz);
				}
			}
		}
		// Fan to the centre from the innermost ring (same t expression as the last ring quad's inner edge)
		float tI = 1 - (float) (K - 1) / K;
		for (int j = 0; j < per; j++) {
			int j2 = (j + 1) % per;
			float x0 = e.cx + tI * ox[j], y0 = e.cy + tI * oy[j], z0 = e.cz + tI * oz[j];
			float x1 = e.cx + tI * ox[j2], y1 = e.cy + tI * oy[j2], z1 = e.cz + tI * oz[j2];
			float a0 = tI * oa[j], b0 = tI * ob[j], a1 = tI * oa[j2], b1 = tI * ob[j2];
			// The centre is repeated, not a rim point: each spoke C-P_j is then used by exactly two fan quads, the rim
			// edge by the fan and the ring quad, and the only extra edge is the zero-length C-C. With no corner radius
			// two neighbouring rim samples are the same point and the quad collapses; skipping it keeps each corner's
			// spoke at exactly two uses.
			if (flatQuad(e.cx, e.cy, e.cz, x1, y1, z1, x0, y0, z0, e.cx, e.cy, e.cz)) {
				continue;
			}
			if (top) {
				capVert(out, e.cx, e.cy, e.cz, 0, 0, uBase, tw, hwx, v0, d, hdx, nx, ny, nz);
				capVert(out, x1, y1, z1, a1, b1, uBase, tw, hwx, v0, d, hdx, nx, ny, nz);
				capVert(out, x0, y0, z0, a0, b0, uBase, tw, hwx, v0, d, hdx, nx, ny, nz);
				capVert(out, e.cx, e.cy, e.cz, 0, 0, uBase, tw, hwx, v0, d, hdx, nx, ny, nz);
			} else {
				capVert(out, e.cx, e.cy, e.cz, 0, 0, uBase, tw, hwx, v0, d, hdx, nx, ny, nz);
				capVert(out, x0, y0, z0, a0, b0, uBase, tw, hwx, v0, d, hdx, nx, ny, nz);
				capVert(out, x1, y1, z1, a1, b1, uBase, tw, hwx, v0, d, hdx, nx, ny, nz);
				capVert(out, e.cx, e.cy, e.cz, 0, 0, uBase, tw, hwx, v0, d, hdx, nx, ny, nz);
			}
		}
	}

	/** One cap vertex: UV from the cap-grid point (a, b) in pixels, stretched over the whole cap rectangle. */
	private static void capVert(Sink out, float x, float y, float z, float a, float b, float uBase, float tw, float hwx,
			float v0, float d, float hdx, float nx, float ny, float nz) {
		out.vertex(x, y, z, uBase + tw * (hwx - a) / (2 * hwx), v0 + d * (b + hdx) / (2 * hdx), nx, ny, nz);
	}

	/** One side quad (a,j),(a,j2),(b,j2),(b,j) — unless it has zero area (see flatQuad). */
	private static void sideQuad(Sink out, Ring a, int j, Ring b, int j2) {
		if (flatQuad(a.px[j], a.py[j], a.pz[j], a.px[j2], a.py[j2], a.pz[j2], b.px[j2], b.py[j2], b.pz[j2],
				b.px[j], b.py[j], b.pz[j])) {
			return;
		}
		vert(out, a, j);
		vert(out, a, j2);
		vert(out, b, j2);
		vert(out, b, j);
	}

	/** True when the quad's two triangles (0,1,2) and (0,2,3) both have ~zero area, i.e. the quad collapsed onto a
	 * segment. That happens where two neighbouring perimeter samples are the same corner point (no corner radius);
	 * emitting such a quad would use the corner's edge four times instead of twice, so they are skipped (rule 5). The
	 * threshold sits far below the smallest real quad — ring spacing is at least 1e-4 blocks, so real quads are orders
	 * of magnitude above it, while collapsed ones differ by at most a float ulp. */
	private static boolean flatQuad(float x0, float y0, float z0, float x1, float y1, float z1, float x2, float y2,
			float z2, float x3, float y3, float z3) {
		float u1x = x1 - x0, u1y = y1 - y0, u1z = z1 - z0;
		float u2x = x2 - x0, u2y = y2 - y0, u2z = z2 - z0;
		float u3x = x3 - x0, u3y = y3 - y0, u3z = z3 - z0;
		float t1x = u1y * u2z - u1z * u2y, t1y = u1z * u2x - u1x * u2z, t1z = u1x * u2y - u1y * u2x;
		float t2x = u2y * u3z - u2z * u3y, t2y = u2z * u3x - u2x * u3z, t2z = u2x * u3y - u2y * u3x;
		return t1x * t1x + t1y * t1y + t1z * t1z + t2x * t2x + t2y * t2y + t2z * t2z <= 1e-15f;
	}

	private static void vert(Sink out, Ring r, int j) {
		out.vertex(r.px[j], r.py[j], r.pz[j], r.u[j], r.v[j], r.nx[j], r.ny[j], r.nz[j]);
	}
}