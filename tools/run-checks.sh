#!/bin/bash
# Every self-check of the cloth and body model (pure Java, no game): solvers, wind, garments, colliders, the female figure
# shape, its bounce, the male body, and the torso mesh preview (0 inner-layer pixels may show through the shirt from 36 angles).
# Run from anywhere: bash tools/run-checks.sh   (needs a JDK 25: Corretto 25 or Prism's java-runtime-epsilon)
cd "$(dirname "$0")/.." || exit 1
P=src/client/java/com/mzcod/tacticalmovement/client/cosmetics/physics
T=tools/cloth-tests
JAVAC='C:/Program Files/Amazon Corretto/jdk25.0.5_1/bin/javac.exe'
JAVA='C:/Program Files/Amazon Corretto/jdk25.0.5_1/bin/java.exe'
OUT=build/checks; mkdir -p "$OUT"
run() { # name class files...
	local n=$1 c=$2; shift 2
	rm -rf "$OUT/$n"; mkdir -p "$OUT/$n"
	if ! "$JAVAC" -nowarn -d "$OUT/$n" "$@" 2>&1 | grep -v '^Note:'; then :; fi
	echo "===== $c"
	"$JAVA" -cp "$OUT/$n" $c 2>&1 | grep -vE '^ +[0-9]+ ' | tail -${TAILN:-40}
}
run sim ClothSimCheck $P/ClothSim.java $T/ClothSimCheck.java
run wind ClothWindCheck $P/ClothWind.java $T/stub-wind/ClothSim.java $T/ClothWindCheck.java
run skin SkinClothCheck $P/SkinCloth.java $T/stub-skincloth/ClothSim.java $T/SkinClothCheck.java
run col ClothCollidersCheck $P/ClothColliders.java $T/stub-colliders/ClothSim.java $T/ClothCollidersCheck.java
run surface FigureSurfaceCheck $P/FigureSurface.java $T/FigureSurfaceCheck.java
run jig FigureJiggleCheck $P/FigureJiggle.java $T/FigureJiggleCheck.java
run figcol FigureCollidersCheck $P/FigureShape.java $P/FigureSurface.java $P/ClothColliders.java $T/stub-colliders/ClothSim.java $P/FigureColliders.java $T/FigureCollidersCheck.java
TAILN=400 run idle IdleJumpCheck $P/ClothSim.java $P/ClothWind.java $P/SkinCloth.java $T/IdleJumpCheck.java
run partmesh PartMeshCheck $P/PartMesh.java $P/BodyProfile.java $P/MaleSurface.java $P/FigureSurface.java $T/PartMeshCheck.java
run mapper SectionMapperCheck $P/SectionMapper.java $T/SectionMapperCheck.java
run limbblend LimbBlendCheck $P/LimbBlend.java $P/SectionMapper.java $P/PartMesh.java $P/BodyProfile.java $P/MaleSurface.java $P/FigureSurface.java $T/LimbBlendCheck.java
run figcloth FigureClothCheck $P/PartMesh.java $P/SectionMapper.java $P/BodyProfile.java $P/MaleSurface.java $P/FigureSurface.java $P/GarmentFit.java $P/SkinCloth.java $P/FigureCloth.java $T/stub-skincloth/ClothSim.java $T/FigureClothCheck.java
run npc FakePlayerRuleCheck src/client/java/com/mzcod/tacticalmovement/client/npc/FakePlayerRule.java $T/FakePlayerRuleCheck.java
echo "===== BodyPreview (torso: 0 px through the shirt; posed body: 0 holes, 0 pokes, seams within tolerance, thighs full)"
rm -rf "$OUT/preview"; mkdir -p "$OUT/preview"
"$JAVAC" -nowarn -d "$OUT/preview" $P/PartMesh.java $P/SectionMapper.java $P/LimbBlend.java $P/BodyProfile.java $P/MaleSurface.java $P/FigureSurface.java src/client/java/com/mzcod/tacticalmovement/client/cutscene/body/HipSeam.java tools/body-preview/MeshRaster.java tools/body-preview/BodyPreview.java tools/body-preview/JointZoom.java && "$JAVA" -cp "$OUT/preview" BodyPreview "$OUT/preview-out" 1 1 | grep -E "^(clipping|pose|posed|SEAM|THIN)"
# a knee and an elbow bent 0..160 degrees close up (mesh, its layer, the plain body's box): the lower limb's frame must follow
# the bend (no 180-degree flip past 90) and the joint show no crack; sheets in build/checks/joint-zoom
echo "===== JointZoom (knee and elbow close-ups)"
"$JAVA" -cp "$OUT/preview" JointZoom "$OUT/joint-zoom" | grep -E "^joint"
# the male body (BodyProfile.Male, MaleSurface) over the same poses at muscle 0, 0.5 and 1, its wide (4 px) arms; its seams
# may show MALE_SEAM_FACTOR times the figure's (no full seat over the back of the hips)
for M in 0 0.5 1; do
	echo "===== BodyPreview male, muscle $M"
	"$JAVA" -cp "$OUT/preview" BodyPreview "$OUT/preview-male-$M" 1 1 male=$M | grep -E "^(clipping|posed|SEAM|THIN|pose (standing|walking|crouch |sprint))"
done
# the mesh zombie body (ZombieBody): every kind x animation x detail finite and within its boxes; every walk, sprint,
# duck walk and crawl swinging both legs (knee and foot, the mesh as far as the boxes: legs.txt); sheets in build/zombie-preview
echo "===== ZombiePreview (mesh zombie body)"
bash tools/zombie-preview/run.sh build/zombie-preview 2>&1 | grep -E "^(check|CHECK|bench|leg check)|<<"
