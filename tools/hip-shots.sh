#!/bin/bash
# In-game test of the female figure's hips and legs in motion: builds the mod, (re)starts the dev client as Alex, and shoots
# the figure with the dev orbit camera (#orbit: a fixed angle round the player) crouching (the mod's tactical crouch),
# crouch-walking, walking, sprinting and sneaking, from the sides, behind, below and in front, bare and in pants. Contact sheets
# go to build/hip-shots/ (sheet_bare.png, sheet_pants.png). About two minutes. Pair with tools/run-checks.sh.
#   bash tools/hip-shots.sh            # build, fresh dev client, shoot, leave it running
#   bash tools/hip-shots.sh --close    # ... and close it afterwards
cd "$(dirname "$0")/.." || exit 1
export JAVA_HOME=${JAVA_HOME_25:-C:/Users/austin/AppData/Roaming/PrismLauncher/java/java-runtime-epsilon}
OUT=build/hip-shots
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

rm -f run/screenshots/hs_*.png
{
	echo '#focus on'
	echo '/time set noon'
	echo '/weather clear'
	echo '/item replace entity @s weapon.mainhand with minecraft:air'
	echo '/item replace entity @s armor.chest with minecraft:air'
	echo '/tacticaledbg figure default'
	echo '/tp @s ~ ~ ~ 0 0'
	echo '#camera back'
	for dress in bare pants; do
		if [ $dress = pants ]; then
			echo '/item replace entity @s armor.legs with minecraft:leather_leggings[equippable={slot:"legs",asset_id:"mzcos:legs_camo_cargo"}]'
		else
			echo '/item replace entity @s armor.legs with minecraft:air'
		fi
		# the tactical crouch, still: both sides, behind, from below behind, in front
		echo '/tacticaledbg cstance'
		echo '#wait 40'
		for v in "90 8 2.4 0.55 sideL" "-90 8 2.4 0.55 sideR" "0 12 2.4 0.55 back" "0 -30 2.2 0.5 below" "180 10 2.4 0.6 front" "135 8 2.4 0.55 quarter"; do
			set -- $v
			echo "#orbit $1 $2 $3 $4"
			echo '#wait 6'
			echo "#shot hs_${dress}_crouch_$5"
		done
		# crouch-walking, side on
		echo '#orbit 90 8 2.6 0.55'
		echo '#forward on'
		echo '#wait 10'
		for n in 1 2 3 4; do echo "#shot hs_${dress}_crouchwalk_$n"; echo '#wait 3'; done
		echo '#forward off'
		echo '/tacticaledbg cstance'
		echo '#wait 30'
		# walking and sprinting, side on and behind
		echo '#orbit 90 5 3 0.9'
		echo '#forward on'
		echo '#wait 10'
		for n in 1 2 3 4; do echo "#shot hs_${dress}_walk_$n"; echo '#wait 3'; done
		echo '#key sprint on'
		echo '#wait 10'
		for n in 1 2 3 4; do echo "#shot hs_${dress}_sprint_$n"; echo '#wait 2'; done
		echo '#orbit 0 8 3 0.9'
		echo '#wait 4'
		echo "#shot hs_${dress}_sprint_back"
		echo '#key sprint off'
		echo '#forward off'
		echo '#wait 10'
		# sneaking (vanilla), side and behind
		echo '#key shift on'
		echo '#wait 15'
		echo '#orbit 90 8 2.6 0.7'
		echo '#wait 5'
		echo "#shot hs_${dress}_sneak_side"
		echo '#orbit 0 8 2.6 0.7'
		echo '#wait 5'
		echo "#shot hs_${dress}_sneak_back"
		echo '#key shift off'
		echo '#wait 10'
	done
	echo '#orbit off'
	echo '/item replace entity @s armor.legs with minecraft:air'
} > run/devcmds.tmp && mv run/devcmds.tmp run/devcmds.txt  # one rename: the client must never read it half-written
last=run/screenshots/hs_pants_sneak_back.png
for i in $(seq 1 300); do [ -f "$last" ] && break; sleep 1; done
sleep 2
python - "$OUT" <<'EOF'
import sys, glob, os
from PIL import Image
out = sys.argv[1]
for dress in ("bare", "pants"):
	names = sorted(glob.glob(f"run/screenshots/hs_{dress}_*.png"), key=os.path.getmtime)
	tiles = []
	for n in names:
		im = Image.open(n)
		w, h = im.size
		c = im.crop((int(w * 0.32), int(h * 0.18), int(w * 0.68), int(h * 0.86))).resize((360, 340))
		tiles.append(c)
	cols = 6
	rows = (len(tiles) + cols - 1) // cols
	sheet = Image.new("RGB", (cols * 360, rows * 340))
	for i, t in enumerate(tiles):
		sheet.paste(t, ((i % cols) * 360, (i // cols) * 340))
	sheet.save(f"{out}/sheet_{dress}.png")
	print(f"{out}/sheet_{dress}.png: {len(tiles)} shots")
EOF
if [ "$1" = "--close" ]; then
	powershell -NoProfile -Command "Get-CimInstance Win32_Process -Filter \"Name='java.exe'\" | Where-Object { \$_.CommandLine -match 'KnotClient' } | ForEach-Object { Stop-Process -Id \$_.ProcessId -Force }"
fi
