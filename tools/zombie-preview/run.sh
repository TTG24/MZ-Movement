#!/bin/bash
# Offline preview of the mesh zombie body (ZombieBody): sheets of every kind in a few animation frames, the mouth, every
# look (the female ones marked), every walk and sprint through a step (walks.png), a build benchmark (30 zombies a
# frame), and the checks: the mesh within its boxes, and every walk / sprint / duck walk / crawl swinging both legs as far
# as the boxes do (legs.txt; exit 1 on a still or lagging leg). No game needed.
# Usage: bash tools/zombie-preview/run.sh [outDir]   (default build/zombie-preview; needs a JDK 25)
cd "$(dirname "$0")/../.." || exit 1
OUT=${1:-build/zombie-preview}
JAVAC='C:/Program Files/Amazon Corretto/jdk25.0.5_1/bin/javac.exe'
JAVA='C:/Program Files/Amazon Corretto/jdk25.0.5_1/bin/java.exe'
G=~/.gradle/caches/modules-2/files-2.1
GSON=$(cygpath -w "$(ls $G/com.google.code.gson/gson/2.10.1/*/gson-2.10.1.jar)")
JOML=$(cygpath -w "$(ls $G/org.joml/joml/1.10.8/*/joml-1.10.8.jar)")
CP="$GSON;$JOML"
P=src/client/java/com/mzcod/tacticalmovement/client/cosmetics/physics
Z=src/client/java/com/mzcod/tacticalmovement/client/zombie
CLS=build/zombie-preview-classes
rm -rf "$CLS"; mkdir -p "$CLS" "$OUT"
"$JAVAC" -nowarn -cp "$CP" -d "$CLS" $Z/BbModel.java $Z/ZombieBody.java $Z/ZombieShading.java $Z/ZombieLooks.java \
	$P/SkinLook.java $P/PartMesh.java $P/SectionMapper.java $P/LimbBlend.java $P/BodyProfile.java $P/MaleSurface.java $P/FigureSurface.java \
	tools/zombie-preview/ZombiePreview.java || exit 1
"$JAVA" $JOPTS -cp "$CLS;$CP" com.mzcod.tacticalmovement.client.zombie.ZombiePreview "$OUT" .
