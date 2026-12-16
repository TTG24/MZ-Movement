"""Finds pops in an idle trace (run/idle-trace.csv from tools/idle-trace.sh / debug.IdleTrace).

A pop is a frame where a joint moves far more than its neighbouring frames (a jump), or its speed changes far faster
than a smooth ease allows (an instant start / stop). Prints the idles seen, the worst frames and every idle change.
  python tools/idle-trace.py run/idle-trace.csv
"""
import csv
import sys

KINDS_F = {0: "-", 1: "shift", 2: "hip", 3: "look", 4: "stretch"}

rows = list(csv.DictReader(open(sys.argv[1])))
if not rows:
    sys.exit("empty trace")
cols = [c for c in rows[0] if c.endswith(("_xr", "_yr", "_zr", "_x", "_y", "_z"))]
t = [float(r["t"]) for r in rows]
v = {c: [float(r[c]) for r in rows] for c in cols}
kind = [int(r["kind"]) for r in rows]
env = [float(r["env"]) for r in rows]
w = [float(r["w"]) for r in rows]
n = len(rows)
dts = sorted(t[i + 1] - t[i] for i in range(n - 1))
med_dt = dts[len(dts) // 2]
print(f"{n} frames over {t[-1] - t[0]:.1f} s, median frame {med_dt * 1000:.2f} ms")


def unit(c):
    return 1.0 if c.endswith("r") else 1.0 / 16.0  # pixels -> about radians at a 1-block lever


# idles seen (runs of one kind)
runs = []
s = 0
for i in range(1, n + 1):
    if i == n or kind[i] != kind[s]:
        runs.append((kind[s], t[s] - t[0], t[i - 1] - t[0], max(env[s:i])))
        s = i
print("\nidle runs (kind, from s, to s, peak env):")
for k, a, b, pe in runs:
    if k:
        print(f"  {k} {a:7.2f} {b:7.2f}  {pe:.2f}")

# per-frame jumps: speed (per second) of each joint; a pop = speed far over the neighbours' and big in absolute terms
events = []
for c in cols:
    x = v[c]
    u = unit(c)
    for i in range(2, n - 2):
        dt = t[i] - t[i - 1]
        if dt <= 0 or dt > 0.1:
            continue
        d = abs(x[i] - x[i - 1]) * u
        nb = max(abs(x[i - 1] - x[i - 2]), abs(x[i + 1] - x[i])) * u
        # jump: > 0.04 rad in one frame and 3x both neighbours
        if d > 0.04 and d > 3.0 * nb:
            events.append(("jump", t[i] - t[0], c, d, nb, kind[i - 1], kind[i], env[i - 1], env[i], w[i]))
        # velocity kink: the speed changes by > 3 rad/s within one frame (a smooth ease at these sizes stays well under)
        v1 = (x[i] - x[i - 1]) * u / dt
        dt0 = t[i - 1] - t[i - 2]
        if 0 < dt0 < 0.1:
            v0 = (x[i - 1] - x[i - 2]) * u / dt0
            if abs(v1 - v0) > 3.0 and abs(v1 - v0) > 0.5 * max(abs(v1), abs(v0)):
                events.append(("kink", t[i] - t[0], c, abs(v1 - v0), v0, kind[i - 1], kind[i], env[i - 1], env[i], w[i]))

print(f"\n{len(events)} suspicious frames")
# group by time (within 0.05 s)
events.sort(key=lambda e: e[1])
groups = []
for e in events:
    if groups and e[1] - groups[-1][-1][1] < 0.05:
        groups[-1].append(e)
    else:
        groups.append([e])
for g in groups[:80]:
    e0 = g[0]
    worst = max(g, key=lambda e: e[3])
    joints = sorted({e[2] for e in g})
    print(f"  t={e0[1]:7.2f}s {worst[0]} kind {e0[5]}->{e0[6]} env {e0[7]:.2f}->{e0[8]:.2f} w {e0[9]:.2f} "
          f"worst {worst[2]} {worst[3]:.3f} (nb {worst[4]:.3f}); {len(joints)} joints: {' '.join(joints[:8])}")

# idle changes: the largest per-frame move of any joint within 0.3 s of each start / end, against the run's typical
print("\nlargest single-frame move (rad) near each idle change vs the median frame move during idles:")
mid = []
for c in cols:
    u = unit(c)
    mid += [abs(v[c][i] - v[c][i - 1]) * u for i in range(1, n) if kind[i]]
mid.sort()
print(f"  median move during idles {mid[len(mid) // 2]:.4f}, 99th pct {mid[int(len(mid) * 0.99)]:.4f}")
for i in range(1, n):
    if kind[i] != kind[i - 1]:
        lo, hi = i, i
        while lo > 1 and t[i] - t[lo] < 0.3:
            lo -= 1
        while hi < n - 1 and t[hi] - t[i] < 0.3:
            hi += 1
        best = (0, "")
        for c in cols:
            u = unit(c)
            for j in range(lo + 1, hi + 1):
                d = abs(v[c][j] - v[c][j - 1]) * u
                if d > best[0]:
                    best = (d, c)
        print(f"  t={t[i] - t[0]:7.2f}s {kind[i - 1]}->{kind[i]} env {env[i - 1]:.3f}->{env[i]:.3f}: max {best[0]:.4f} ({best[1]})")
