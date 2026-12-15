#!/bin/bash
# In-game test of the player body and the female figure: builds the mod, (re)starts the dev client as Alex (the figure is
# judged on the Alex skin), poses the standard set of angles bare and dressed, walking and sneaking, and writes contact
# sheets to build/figure-shots/. Pair it with tools/run-checks.sh (the offline checks and preview run in seconds; this takes
# about a minute).
#   bash tools/figure-shots.sh            # build, start a fresh dev client, shoot, leave the client running
#   bash tools/figure-shots.sh --close    # ... and close the dev client afterwards
# Needs JAVA_HOME at a JDK 25 for gradle (Prism's java-runtime-epsilon) and Python with Pillow for the sheets.
cd "$(dirname "$0")/.." || exit 1
export JAVA_HOME=${JAVA_HOME_25:-C:/Users/austin/AppData/Roaming/PrismLauncher/java/java-runtime-epsilon}
OUT=build/figure-shots
LOG=$OUT/devclient.log
mkdir -p "$OUT"
./gradlew build -q || exit 1

# a fresh dev client (an old one would eat the command file)
powershell -NoProfile -Command "Get-CimInstance Win32_Process -Filter \"Name='java.exe'\" | Where-Object { \$_.CommandLine -match 'KnotClient' } | ForEach-Object { Stop-Process -Id \$_.ProcessId -Force }"
sleep 4
rm -f run/devcmds.txt
# AlexTest8 with this UUID gets the slim Alex default skin
(./gradlew runClient --args="--quickPlaySingleplayer hudworld --username AlexTest8 --uuid bd9fb3cc-90b7-31be-b94a-c77623a36b0a" > "$LOG" 2>&1 &)
for i in $(seq 1 300); do grep -qE "logged in with entity id|BUILD FAILED|Exception in thread" "$LOG" 2>/dev/null && break; sleep 1; done
grep -q "logged in with entity id" "$LOG" || { echo "dev client did not join, see $LOG"; exit 1; }
sleep 2

rm -f run/screenshots/fs_*.png
{
	echo '#focus on'
	echo '/time set noon'
	echo '/weather clear'
	echo '/item replace entity @s weapon.mainhand with minecraft:air'
	echo '/item replace entity @s armor.chest with minecraft:air'
	echo '/item replace entity @s armor.legs with minecraft:air'
	echo '/tacticaledbg figure default'
	for dress in bare dressed; do
		if [ $dress = dressed ]; then
			echo '/item replace entity @s armor.chest with minecraft:leather_chestplate[equippable={slot:"chest",asset_id:"mzcos:chest_flannel_shirt__none"}]'
			echo '/item replace entity @s armor.legs with minecraft:leather_leggings[equippable={slot:"legs",asset_id:"mzcos:legs_camo_cargo"}]'
		fi
		# front camera: looking down puts the camera below (+70), back camera: looking up puts it below (-70)
		for cam in front back; do
			for p in level below above; do
				case $cam$p in
					frontlevel|backlevel) pitch=10 ;;
					frontbelow) pitch=70 ;;
					backbelow) pitch=-70 ;;
					frontabove) pitch=-40 ;;
					backabove) pitch=40 ;;
				esac
				echo "/tp @s ~ ~ ~ 0 $pitch"
				echo "#camera $cam"
				echo '#wait 30'
				echo "#shot fs_${dress}_${cam}_${p}"
			done
		done
	done
	echo '/tp @s ~ ~ ~ 0 10'
	echo '#camera front'
	echo '#forward on'
	for i in 1 2 3 4; do echo '#wait 3'; echo "#shot fs_walk_front_$i"; done
	echo '#forward off'
	echo '#camera back'
	echo '#forward on'
	for i in 1 2 3 4; do echo '#wait 3'; echo "#shot fs_walk_back_$i"; done
	echo '#forward off'
	echo '#key shift on'
	echo '#wait 20'
	echo '#shot fs_sneak_back'
	echo '#camera front'
	echo '#wait 20'
	echo '#shot fs_sneak_front'
	echo '#key shift off'
} > run/devcmds.tmp && mv run/devcmds.tmp run/devcmds.txt  # one rename: the client must never read it half-written
for i in $(seq 1 300); do [ ! -f run/devcmds.txt ] && [ -f run/screenshots/fs_sneak_front.png ] && break; sleep 1; done
grep -iE "exception" "$LOG" | grep -v Realms | tail -3

python - "$OUT" <<'EOF'
import sys, glob, os
from PIL import Image
out = sys.argv[1]
P = 'run/screenshots/'
def sheet(names, path, box, scale, ncol):
	cs = []
	for n in names:
		f = P + n + '.png'
		if not os.path.exists(f):
			continue
		im = Image.open(f); w, h = im.size
		cs.append(im.crop((int(w * box[0]), int(h * box[1]), int(w * box[2]), int(h * box[3]))))
	if not cs:
		return
	cw, ch = cs[0].size; nrow = (len(cs) + ncol - 1) // ncol
	g = Image.new('RGB', (cw * ncol, ch * nrow))
	for i, c in enumerate(cs):
		g.paste(c, (cw * (i % ncol), ch * (i // ncol)))
	g.resize((int(cw * ncol * scale), int(ch * nrow * scale))).save(path)
	print(path)
for dress in ['bare', 'dressed']:
	sheet(['fs_%s_%s_%s' % (dress, c, p) for c in ['front', 'back'] for p in ['level', 'below', 'above']], out + '/sheet_%s.png' % dress,
		(0.25, 0.05, 0.75, 0.98), 0.3, 3)
sheet(['fs_walk_front_%d' % i for i in range(1, 5)] + ['fs_walk_back_%d' % i for i in range(1, 5)] + ['fs_sneak_front', 'fs_sneak_back'],
	out + '/sheet_motion.png', (0.38, 0.28, 0.62, 0.85), 0.5, 5)
EOF

if [ "$1" = "--close" ]; then
	powershell -NoProfile -Command "Get-CimInstance Win32_Process -Filter \"Name='java.exe'\" | Where-Object { \$_.CommandLine -match 'KnotClient' } | ForEach-Object { Stop-Process -Id \$_.ProcessId -Force }"
fi
