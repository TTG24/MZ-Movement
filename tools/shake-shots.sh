#!/bin/bash
# In-game test of the shake (/shake): builds the mod, (re)starts the dev client as Alex, shakes and shoots the shake
# from the sides, behind, in front and in quarter view at several beats of it, bare, in pants and on the male body. Contact
# sheets go to build/shake-shots/ (sheet_bare.png, sheet_pants.png, sheet_male.png). About three minutes. Pair with
# tools/run-checks.sh.
#   bash tools/shake-shots.sh            # build, fresh dev client, shoot, leave it running
#   bash tools/shake-shots.sh --close    # ... and close it afterwards
cd "$(dirname "$0")/.." || exit 1
export JAVA_HOME=${JAVA_HOME_25:-C:/Users/austin/AppData/Roaming/PrismLauncher/java/java-runtime-epsilon}
OUT=build/shake-shots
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

rm -f run/screenshots/sh_*.png
{
	echo '#focus on'
	echo '/time set noon'
	echo '/weather clear'
	echo '/item replace entity @s weapon.mainhand with minecraft:air'
	echo '/item replace entity @s armor.chest with minecraft:air'
	echo '/tacticaledbg figure default'
	echo '/tp @s ~ ~ ~ 0 0'
	echo '#camera back'
	for pass in bare pants male; do
		if [ $pass = pants ]; then
			echo '/item replace entity @s armor.legs with minecraft:leather_leggings[equippable={slot:"legs",asset_id:"mzcos:legs_camo_cargo"}]'
		else
			echo '/item replace entity @s armor.legs with minecraft:air'
		fi
		if [ $pass = male ]; then
			# the male body (muscle 0.5 = the default); AlexTest8's slim skin would be female by default, so set it outright
			echo '/tacticaledbg male 0.5'
		fi
		echo '/shake'
		echo '#wait 30'
		# sideL, sideR, back, front, quarter: six beats of the shake each (the beat is ~6.7 ticks, the shots ~2 ticks
		# apart, so the six tiles cover roughly a full cycle of it)
		for v in "90 8 2.6 0.55 sideL" "-90 8 2.6 0.55 sideR" "0 12 2.6 0.55 back" "180 5 2.6 0.6 front" "135 8 2.6 0.55 quarter"; do
			set -- $v
			echo "#orbit $1 $2 $3 $4"
			echo '#wait 4'
			for n in 1 2 3 4 5 6; do echo "#shot sh_${pass}_$5_$n"; echo '#wait 2'; done
		done
		echo '/shake off'
		echo '#wait 20'
	done
	echo '#orbit off'
	echo '/item replace entity @s armor.legs with minecraft:air'
} > run/devcmds.tmp && mv run/devcmds.tmp run/devcmds.txt  # one rename: the client must never read it half-written
last=run/screenshots/sh_male_quarter_6.png
for i in $(seq 1 300); do [ -f "$last" ] && break; sleep 1; done
sleep 2
python - "$OUT" <<'EOF'
import sys, glob, os
from PIL import Image
out = sys.argv[1]
for tag in ("bare", "pants", "male"):
	names = sorted(glob.glob(f"run/screenshots/sh_{tag}_*.png"), key=os.path.getmtime)
	tiles = []
	for n in names:
		im = Image.open(n)
		w, h = im.size
		c = im.crop((int(w * 0.32), int(h * 0.18), int(w * 0.68), int(h * 0.86))).resize((360, 340))
		tiles.append(c)
	cols = 6  # one row per view: its six shots around the shake
	rows = (len(tiles) + cols - 1) // cols
	sheet = Image.new("RGB", (cols * 360, rows * 340))
	for i, t in enumerate(tiles):
		sheet.paste(t, ((i % cols) * 360, (i // cols) * 340))
	sheet.save(f"{out}/sheet_{tag}.png")
	print(f"{out}/sheet_{tag}.png: {len(tiles)} shots")
EOF
if [ "$1" = "--close" ]; then
	powershell -NoProfile -Command "Get-CimInstance Win32_Process -Filter \"Name='java.exe'\" | Where-Object { \$_.CommandLine -match 'KnotClient' } | ForEach-Object { Stop-Process -Id \$_.ProcessId -Force }"
fi