#!/bin/bash
# In-game check that the idle animations play smoothly: builds the mod, (re)starts the dev client as Alex, stands still
# in third person for a few minutes (female, then male) with IdleTrace on, and writes run/idle-trace.csv (one row per
# frame: idle kind / progress / envelope and every joint). Analyse with: python tools/idle-trace.py run/idle-trace.csv
#   bash tools/idle-trace.sh [female seconds] [male seconds]
cd "$(dirname "$0")/.." || exit 1
export JAVA_HOME=${JAVA_HOME_25:-C:/Users/austin/AppData/Roaming/PrismLauncher/java/java-runtime-epsilon}
FS=${1:-240}
MS=${2:-150}
OUT=build/idle-trace
LOG=$OUT/devclient.log
mkdir -p "$OUT"
./gradlew build -q || exit 1

powershell -NoProfile -Command "Get-CimInstance Win32_Process -Filter \"Name='java.exe'\" | Where-Object { \$_.CommandLine -match 'KnotClient' } | ForEach-Object { Stop-Process -Id \$_.ProcessId -Force }"
sleep 4
rm -f run/devcmds.txt run/idle-trace.csv run/screenshots/idle_done.png
(./gradlew runClient --args="--quickPlaySingleplayer hudworld --username AlexTest8 --uuid bd9fb3cc-90b7-31be-b94a-c77623a36b0a" > "$LOG" 2>&1 &)
for i in $(seq 1 300); do grep -qE "logged in with entity id|BUILD FAILED|Exception in thread" "$LOG" 2>/dev/null && break; sleep 1; done
grep -q "logged in with entity id" "$LOG" || { echo "dev client did not join, see $LOG"; exit 1; }
sleep 2

{
	echo '#focus on'
	echo '/time set noon'
	echo '/weather clear'
	echo '/item replace entity @s weapon.mainhand with minecraft:air'
	echo '/item replace entity @s weapon.offhand with minecraft:air'
	echo '/tacticaledbg figure default'
	echo '/tacticaledbg figidle 0'
	echo '/tp @s ~ ~ ~ 0 0'
	echo '#camera back'
	echo '#orbit 150 10 3 1'
	echo '#wait 40'
	echo '#set debug.IdleTrace on true'
	echo "#wait $((FS * 20))"
	echo '/tacticaledbg male 0.5'
	echo "#wait $((MS * 20))"
	echo '#set debug.IdleTrace on false'
	echo '/tacticaledbg male default'
	echo '#orbit off'
	echo '#shot idle_done'
} > run/devcmds.tmp && mv run/devcmds.tmp run/devcmds.txt
for i in $(seq 1 $((FS + MS + 200))); do [ -f run/screenshots/idle_done.png ] && break; sleep 1; done
[ -f run/screenshots/idle_done.png ] || echo "timed out"
cp run/idle-trace.csv "$OUT/" 2>/dev/null
wc -l run/idle-trace.csv
