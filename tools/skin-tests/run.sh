#!/bin/sh
# Compiles SkinLook + SkinLookCheck with javac and runs the self-check from the worktree root.
set -e
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
JDK="C:/Users/austin/AppData/Roaming/PrismLauncher/java/java-runtime-epsilon/bin"
cd "$ROOT"
mkdir -p build/skin-tests
"$JDK/javac.exe" -d build/skin-tests \
  src/client/java/com/mzcod/tacticalmovement/client/cosmetics/physics/SkinLook.java \
  tools/skin-tests/SkinLookCheck.java
"$JDK/java.exe" -cp build/skin-tests SkinLookCheck "$@"