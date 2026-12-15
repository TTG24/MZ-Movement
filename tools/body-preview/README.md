# Player body model: how it fits together, and how to test it fast

The debug female figure (`/tacticaledbg figure <a> <b>`, local player only) and the human proportions
(`/tacticaledbg human on`) are drawn from a few pure-Java classes, so shapes can be tuned and checked without the game.

| Class (`src/client/java/.../cosmetics/physics/`) | What it is |
| --- | --- |
| `BodyProfile` | proportions: torso width/depth per row (hourglass, hips), corner rounding, leg and arm tapers |
| `FigureSurface` | the female figure as heights on the torso's surface (two lobes front, two back; wrap onto the sides) |
| `TorsoMesh` | one smooth mesh round the torso built from the two above; every layer is this mesh pushed out along its normals |
| `FigureJiggle` | the soft-part bounce (offsets and lift fed into `FigureSurface`) |
| `BodyRig.meshTorso` (cutscene/body) | maps the mesh onto the posed torso and draws a layer (skin 0, skin outer layer 0.25, pants 0.5, shirt 0.75 px) |

Because the skin, its outer layer, pants and shirt are the same mesh at fixed offsets, they share every point and normal and
cannot cross. Sleeves, pant legs and cloaks are still cloth (`SkinCloth`, `ClothSim`).

## Fast loop

1. Change a number in `FigureSurface` / `BodyProfile` (or the mesh).
2. `bash tools/run-checks.sh` — every self-check plus the preview, about a minute. The preview writes contact sheets to
   `build/checks/preview-out/` (`sheet_bare.png`, `sheet_dressed.png`) and fails if any skin or pants pixel shows through the
   shirt from 36 angles (`clip_worst.png` shows the worst view).
3. When it looks right offline: `bash tools/figure-shots.sh --close` — builds the mod, runs the dev client as Alex, shoots
   bare/dressed from front and back (below, level, above), walking and sneaking; sheets in `build/figure-shots/`.

`BodyPreview` alone (faster while tuning):

```
javac -d OUT src/client/java/com/mzcod/tacticalmovement/client/cosmetics/physics/{TorsoMesh,BodyProfile,FigureSurface}.java \
      tools/body-preview/MeshRaster.java tools/body-preview/BodyPreview.java
java -cp OUT BodyPreview outDir [human 0|1] [size 0..1]
```

`MeshRaster` (written by the local Qwen agent) is a small z-buffered software renderer with an id buffer, so a test can count
which layer is visible at every pixel.

Wording: in commits, release notes and anything public, call this the "female figure" — nothing more explicit.
