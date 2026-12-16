# Player body model: how it fits together, and how to test it fast

The debug female figure (`/tacticaledbg figure <a> <b>`, local player only) and the human proportions
(`/tacticaledbg human on`) are drawn from a few pure-Java classes, so shapes can be tuned and checked without the game.

| Class (`src/client/java/.../cosmetics/physics/`) | What it is |
| --- | --- |
| `BodyProfile` | proportions: torso width/depth per row (hourglass, hips), corner rounding, leg and arm tapers |
| `FigureSurface` | the female figure as heights on the torso's surface (two lobes front, two back; wrap onto the sides) |
| `PartMesh` | one smooth mesh round any box-shaped part (torso, head, arm, leg) from a profile (and, for the torso, the figure's heights); every layer is this mesh pushed out along its normals |
| `SectionMapper` | places a part's mesh on its posed sections, smooth through a bent elbow, knee or lean |
| `FigureJiggle` | the soft-part bounce (offsets and lift fed into `FigureSurface`) |
| `BodyRig.meshTorso` / `meshPart` (cutscene/body) | draw a layer of a part's mesh on the posed body: torso skin 0, outer layer 0.25, pants 0.5, shirt 0.75 px; head hat 0.5; arm sleeve and leg pants overlay 0.25 |

Because the skin, its outer layer, pants and shirt are the same mesh at fixed offsets, they share every point and normal and
cannot cross. Cosmetic sleeves, pant legs and cloaks stay cloth (`SkinCloth`, `ClothSim`); the rounded skin limbs sit inside them.

## Fast loop

1. Change a number in `FigureSurface` / `BodyProfile` (or the mesh).
2. `bash tools/run-checks.sh` — every self-check plus the preview, about a minute. The preview writes contact sheets to
   `build/checks/preview-out/` (`sheet_bare.png`, `sheet_dressed.png`) and fails if any skin or pants pixel shows through the
   shirt from 36 angles (`clip_worst.png` shows the worst view). It also poses the whole body (standing, walking, an arm raised
   with the elbow bent, sneaking) from 16 angles each (`body_*.png`), and counts holes (cracks between parts, missing caps) and
   pokes (a part's own skin through its sleeve, pants or hat), and seams ("inside": connected pixels where you see a part's
   back side, i.e. into it through a gap; 6 poses incl. stride and split, from below and above too; up to 10 per pose pass:
   a sharp corner or a 90-degree elbow seen edge-on).

How the hips and shoulders move (1.8.55): a joined leg's mesh is placed by LimbBlend, not bent round one curve. Each point
is a blend of where the pelvis carries it (the torso continued down) and where the leg does, weighted by row: the front of
the hip goes over to the leg over rows 0..1, the back (the seat) over rows 1..3, so the seat stays a round shape on the
pelvis and the leg below is just the leg, full thickness right up to the hip (1.8.57: longer zones pinched the thigh thin
seen from the side, the preview's "thick" metric, gated at 0.85 of standing; the front of the hip creases into the body
instead). The outside of the bend turns round the joint, the inside blends straight (it
tucks into the body). In a deep bend (the tactical crouch, 142 degrees at the hip) the pelvis turns under with the thighs
first (LimbBlend.pelvisTilt: half of the bend past 70 degrees, at most 40). Arms use the same blend at the shoulder (their
top flat on the shoulder, turning about the model's pivot 2 px down). In game, tools/hip-shots.sh shoots all this with the
dev orbit camera (#orbit), bare and in pants; the preview's poses include the game's exact crouch and crouch-walk.

How the body joins: the legs' tops (PartMesh on the torso's 0.25 grid, inner corners sharp at the top, sockets +-2 hip
widths) land point for point on the torso's sealed bottom ring in every layer (PartMeshCheck (j)), with the torso's bottom
cap under them as a safety net. The seat runs from the lower torso over the top of the thighs (FigureSurface.seatOnLeg),
so it is one surface across the join. Arms: BodyRig.join tilts the arm's top with part of a forward/back swing
(ARM_TILT) and bends it on an arc, so a raised arm's shoulder creases instead of folding over itself.
Knees and elbows: BodyRig.limb gives a limb five sections (rows 0, 4, 6 at the joint, 8, 12). The lower bone's frame is the
upper one's turned by the joint's bend (BodyRig.bend), the joint's section by half of it. Never make it from the front hint
projected onto the lower bone: past 90 degrees that points the other way, the lower limb turns 180 degrees about its bone and
the joint twists through itself (a crack across the outside of the knee or elbow on the mesh body, a pinched X on the box
body). `JointZoom` (run by run-checks.sh) checks that frame from 0 to 180 degrees and shoots a knee and an elbow bent 0..160
close up, mesh and box (`build/checks/joint-zoom/joint_*.png`); the preview's `deepbend` and `kneel` poses cover it on the
whole body.
3. When it looks right offline: `bash tools/figure-shots.sh --close` — builds the mod, runs the dev client as Alex, shoots
   bare/dressed from front and back (below, level, above), walking and sneaking; sheets in `build/figure-shots/`.

`BodyPreview` alone (faster while tuning):

```
javac -d OUT src/client/java/com/mzcod/tacticalmovement/client/cosmetics/physics/{PartMesh,SectionMapper,BodyProfile,FigureSurface}.java \
      tools/body-preview/MeshRaster.java tools/body-preview/BodyPreview.java
java -cp OUT BodyPreview outDir [human 0|1] [size 0..1]
```

The male body (wide skins and the dressing room's Male pick; `/tacticaledbg male <muscle>|off|default`) is the same
system: `BodyProfile.Male` (proportions per muscle 0..1, cached per hundredth) and `MaleSurface` (pecs, abs, upper back,
glutes carried onto the thighs, quads, calves, biceps, triceps as heights; no bounce). `java -cp OUT BodyPreview outDir 1 1
male=<muscle>` runs the same poses on it (4 px arms; `-Darmw=3` for a slim player forced male); run-checks.sh runs it at
muscle 0, 0.5 and 1 (seams allowed MALE_SEAM_FACTOR times the figure's), PartMeshCheck (j) checks its join, and
`FigureCostBench male` its cost. Limb widths must not grow within a joint's blend zone (the arm's top 4 rows, the leg's top
2.5): a bulge there folds the blend at the shoulder or hip.

`MeshRaster` (written by the local Qwen agent) is a small z-buffered software renderer with an id buffer, so a test can count
which layer is visible at every pixel.

Wording: in commits, release notes and anything public, call this the "female figure" — nothing more explicit.

## The mesh zombie body (ZombieBody)

Arena zombies, denizens, giants, screamers and soldiers are drawn with the same part meshes (`client/zombie/ZombieBody`,
`ZombieShading`, `ZombieLooks`; the game glue is `ZombieFigure`, the jaw `ZombieMouth`), posed by the bone matrices their
Blockbench model's animations give each frame. `bash tools/zombie-preview/run.sh` builds every kind in a dozen animation
frames from three sides next to the old boxes (`build/zombie-preview/zombie_<kind>.png`), the mouth shut to wide
(`mouth.png`), every look with its female weight and pixel guess (`looks.png`, `report.txt`) and times 30 zombies a frame
per detail level (`JOPTS=-Dzp.timing=true` splits it by part). In game: `/tacticaledbg zombiefig ...` (on|off, bones,
wire, mouth, kind, look, female, detail, shade, hit, corpse, stats).
