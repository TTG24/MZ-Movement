#!/bin/bash
# Arm-angle sweep for the shake squat: builds the mod, (re)starts the dev client as Alex, holds each of the debug poses
# shakeA / shakeB / shakeC / shake (the same squat, the upper arms at -1.6 / -2.0 / -2.4 / -2.2) with no beat, and shoots
# each from the side and the quarter to see where the hands land relative to the knees. Contact sheet: build/arm-shots/
# sheet_arms.png (one row per pose). About two minutes.
#   bash tools/arm-shots.sh            # build, fresh dev client, shoot, leave it running
#   bash tools/arm-shots.sh --close    # ... and close it afterwards
cd "$(dirname "$0")/.." || exit 1
export JAVA_HOME=${JAVA_HOME_25:-C:/Users/austin/AppData/Roaming/PrismLauncher/java/java-runtime-epsilon}
OUT=build/arm-shots
LOG=$OUT/devclient.log
mkdir -p "$OUT"
./gradlew build -q || exit 1

powershell -NoProfile -Command "Get-CimInstance Win32_Process -Filter \"Name='java.exe'\" | Where-Object { \$_.CommandLine -match 'KnotClient' } | ForEach-Object { Stop-Process -Id \$_.ProcessId -Force }"
sleep 4
rm -f run/devcmds.txt
(./gradlew runClient --args="--quickPlaySingleplayer hudworld --username AlexTest8 --uuid bd9fb3cc-90b7-31be-b94a-c77623a36b0a" > "$LOG" 2>&1 &)
for i in $(seq 1 300); do grep -qE "logged in with entity id|BUILD FAILED|Exception in thread" "$LOG" 2>/dev/null && break; sleep 1; done
grep -q "logged in with entity id" "$LOG" || { echo "dev client did not join, see $LOG"; exit 1; }
sleep 2

rm -f run/screenshots/arm_*.png
{
	echo '#focus on'
	echo '/time set noon'
	echo '/weather clear'
	echo '/item replace entity @s weapon.mainhand with minecraft:air'
	echo '/item replace entity @s armor.chest with minecraft:air'
	echo '/tacticaledbg figure default'
	echo '/tp @s ~ ~ ~ 0 0'
	echo '#camera back'
	for p in shakeH shakeI shakeJ shake; do
		echo "/tacticaledbg pose $p"
		echo '#wait 25'
		for v in "90 8 2.6 0.55 side" "135 8 2.6 0.55 quarter"; do
			set -- $v
			echo "#orbit $1 $2 $3 $4"
			echo '#wait 4'
			echo "#shot arm_${p}_$5_1"
			echo '#wait 2'
			echo "#shot arm_${p}_$5_2"
		done
		echo '/tacticaledbg pose off'
		echo '#wait 25'
	done
	echo '#orbit off'
} > run/devcmds.tmp && mv run/devcmds.tmp run/devcmds.txt  # one rename: the client must never read it half-written
last=run/screenshots/arm_shake_quarter_2.png
for i in $(seq 1 300); do [ -f "$last" ] && break; sleep 1; done
sleep 2
python - "$OUT" <<'EOF'
import sys, glob, os
from PIL import Image
out = sys.argv[1]
names = sorted(glob.glob("run/screenshots/arm_*.png"), key=os.path.getmtime)
tiles = []
for n in names:
	im = Image.open(n)
	w, h = im.size
	c = im.crop((int(w * 0.32), int(h * 0.18), int(w * 0.68), int(h * 0.86))).resize((480, 340))
	tiles.append(c)
cols = 4  # one row per pose: side, side, quarter, quarter
rows = (len(tiles) + cols - 1) // cols
sheet = Image.new("RGB", (cols * 480, rows * 340))
for i, t in enumerate(tiles):
	sheet.paste(t, ((i % cols) * 480, (i // cols) * 340))
sheet.save(f"{out}/sheet_arms.png")
print(f"{out}/sheet_arms.png: {len(tiles)} shots")
EOF
if [ "$1" = "--close" ]; then
	powershell -NoProfile -Command "Get-CimInstance Win32_Process -Filter \"Name='java.exe'\" | Where-Object { \$_.CommandLine -match 'KnotClient' } | ForEach-Object { Stop-Process -Id \$_.ProcessId -Force }"
fi