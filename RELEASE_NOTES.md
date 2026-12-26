# MZ-Movement 1.11.22

Fabric mod for Minecraft 26.4 and 26.4.1. Install it with Fabric API. Goes with the server's MinecraftZombies 1.14.30,
MZMovementPlugin 0.4.17 and Cosmetics 1.4.0.

## New since 1.11.21

- **Cleaner game log.** The mod no longer writes a `[diag]` line to your log for every message the server sends it.

# MZ-Movement 1.11.21

Fabric mod for Minecraft 26.4 and 26.4.1. Install it with Fabric API. Goes with the server's MinecraftZombies 1.14.30,
MZMovementPlugin 0.4.17 and Cosmetics 1.4.0.

Screen effects work on 26.4 again, and gun animations stay with their own gun.

## New since 1.11.8

- **Reloads and inspects stop when you switch weapons.** A reload, inspect, pickup look-over, recoil or bolt animation
  no longer carries on with the weapon you switched to, for you and for the players around you. Its leftover sounds
  stop too.
- **Fixed: screen effects on Minecraft 26.4.** Fog, snow, sand, fire, water, dust, scratches and bile failed to load
  when a game started, which could drop you from the server.
- **Fixed: thick smoke through windows.** The normal sky no longer shows through glass in areas full of smoke.

# MZ-Movement 1.11.8

Fabric mod for Minecraft 26.4. Install it with Fabric API. Goes with the server's MinecraftZombies 1.14.27,
MZMovementPlugin 0.4.17 and Cosmetics 1.4.0.

Minecraft 26.4, and your skin's outer layer in 3D.

## New since 1.11.7

- **Minecraft 26.4.** The mod now runs on Minecraft 26.4 (Fabric API for 26.4).
- **The outer skin layer in 3D.** The hat, jacket, sleeve and pants layers of your skin are drawn as real raised pixels
  sitting close over the body, like a voxel skin layer: hair, collars, cuffs and hems have their own depth and edges
  instead of a flat sheet. Under cosmetic shirts and pants the layer stays flat so it never pokes through the cloth.
  First-person sleeves too.
- **Smoother body.** The female figure's hips run into the thighs without a seam, the legs join the body cleanly
  from every angle (walking, sneaking, from below), and the shape sits more naturally.
- **Fixed:** a second copy of the face showed on the underside of the head (players and mesh zombies alike); it now
  shows the head's own bottom texture, as in vanilla.

# MZ-Movement 1.11.7

Fabric mod for Minecraft 26.3. Install it with Fabric API. Goes with the server's MinecraftZombies 1.14.26,
MZMovementPlugin 0.4.16 and Cosmetics 1.4.0.

Every pose and animation under one command, and idles that actually play on the server.

## New since 1.11.5

- **`/e` for emotes.** `/e` lists every pose and animation in chat (click one to fill it in). `/e <pose>` holds a
  pose on the ground: `sit`, `sitopen`, `sitlean`, `back`, `stomach`, `kneel`, `kneel1`, `pinup`, `recline`, `lounge`,
  `kneelarch` and `overshoulder` (the ones marked with a `*` also take `left` or `right`). `/e shake` plays the shake.
  The same emote again, `/e off`, moving or jumping ends it. `/e` replaces `/shake` and `/tacticaledbg pose`. Only
  you see emotes for now.
- **Idles play smoothly on the server.** The idle animations (weight shifts, a hand on the hip, looking around,
  stretching, crossed arms) are timed off the world's clock, and on a world as old as the server's that clock only
  moved every six seconds: idles showed up as a still pose and one could swap to the next in a single frame. They now
  ease in, play through and ease out, one after another, in singleplayer and on the server alike.

# MZ-Movement 1.11.5

Fabric mod for Minecraft 26.3. Install it with Fabric API. Goes with the server's MinecraftZombies 1.14.26,
MZMovementPlugin 0.4.16 and Cosmetics 1.4.0.

A new dance emote, and knees and elbows that hold together however far they bend.

## New since 1.11.3

- **`/shake`: a dance emote.** Squat wide on both feet with your hands on your thighs and pop your hips to the beat.
  Your feet stay planted and your hands stay on your thighs while the hips move, the female figure's soft-body bounce
  follows the beat, and the camera switches to third person so you can watch. `/shake` again, moving or jumping ends
  it. Only you see it for now.
- **Knees and elbows stay one piece.** Bent past a right angle (sitting, kneeling, crouching, aiming with the arms up)
  a knee or elbow used to twist on itself: a crack across the outside of the joint on the smooth bodies, a pinched,
  upside-down box on the plain one. The joint now turns with the bend at any angle.

# MZ-Movement 1.11.3

Fabric mod for Minecraft 26.3. Install it with Fabric API. Goes with the server's MinecraftZombies 1.14.26,
MZMovementPlugin 0.4.16 and Cosmetics 1.4.0.

One debug command instead of two.

## New since 1.11.2

- **`/tdb` is now part of `/tacticaledbg`.** The old custom-pose debug command (`/tacticaldb`, alias `/tdb`) is
  merged in: `/tacticaledbg p [name]` holds a pose, `a [name]` plays its animation, `stop` cancels it and
  `tune [part <x> <y> <z>]` lists or edits the pose's angles.

# MZ-Movement 1.11.2

Fabric mod for Minecraft 26.3. Install it with Fabric API. Goes with the server's MinecraftZombies 1.14.26,
MZMovementPlugin 0.4.16 and Cosmetics 1.4.0.

Zombies get smooth bodies with a working jaw and four new looks, poses get five new members and show in first
person, and the male body gets more definition.

## New since 1.10.0

- **Smooth zombie bodies.** Zombies, denizens, giants, screamers and soldiers are drawn as smooth, rounded bodies
  instead of boxes, keeping every animation they had: idles, walks, sprints, crawls, the claw, rising out of the
  ground, ducking, latching on, burning and their corpses. Softer shading with darker creases, detail that drops
  with distance, and the box model comes back by itself if anything goes wrong.
- **A jaw that moves.** A zombie's jaw opens when it claws, groans, screams or gets hurt, hangs a little slack while
  it stands, and hinges at the ear like a real one: the back of the head stays put.
- **Four new zombie looks:** a nurse, a woman in a coat and headscarf, a factory worker in overalls and a bandana,
  and a woman in a nightgown. The women's looks (and the dress look) get a light female body shape.
- **Every zombie leg walks.** Two dragged-leg walks barely moved the dragged leg; it now hauls forward with each
  step, and the default limp is a little softer.
- **Five new poses** for both bodies: `pinup`, `recline`, `lounge`, `kneelarch` and `overshoulder`
  (`/tacticaledbg pose <name> [left|right]`), each with its own female and male version.
- **Poses in first person.** Holding a pose, your view moves into the posed head and you can look down at your own
  body: looking down while sitting shows your chest with your knees beyond. Mirrors show the pose too.
- **Clean pose exits.** Walking, sprinting or jumping out of a pose hands straight over to the real animation, with
  no bouncing and no snap back into place.
- **Smoother idles.** The idle animations and the ready stance ease in and out instead of starting in one frame.
- **Male body.** A flatter, broader chest with a clear lower edge, light abs and a faint V towards the hips, all
  following the Muscles slider.
- **Lighting.** The smooth bodies are lit from above as they should be (some tops were shaded dark before).
- **Plugin NPCs look normal.** Lobby NPCs and other fake players from server plugins are drawn as plain Minecraft
  characters, without the mod's bodies or animations.
- **Impact marks.** Mud bricks mark as stone, hanging signs and shelves as wood, roots, vines and small plants as soft.
- **Debug:** `/tacticaledbg zombiefig ...` switches the zombie bodies off and on and shows their bones, wireframe,
  jaw, looks and timings; `/tacticaledbg npc` tells whether a player counts as a plugin NPC.

# MZ-Movement 1.10.0

Fabric mod for Minecraft 26.3. Install it with Fabric API. Goes with the server's MinecraftZombies 1.14.24,
MZMovementPlugin 0.4.15 and Cosmetics 1.4.0.

Cosmetic clothes and cloaks move as real cloth, and players can pick a smooth Male or Female body with their own
animations.

## New since 1.8.33

- **Cloaks are real cloth.** A worn cloak hangs from the shoulders and trails behind you when you walk, run and turn,
  falls and settles, stays off your body and out of walls, and blows in the wind, rain and the Ambience areas
  (storms gusty, mist calm, fire an updraft). Wet cloaks hang heavier.
- **Shirts and pants are cloth too.** Every cosmetic shirt and pair of pants moves with you: snug at the collar,
  shoulders and waistband, looser towards the hems and cuffs. Items can be tight, regular or loose.
- **Pick your body.** The dressing room has a Body choice, Male or Female, when the server runs Cosmetics:
  - **Female**: a smooth female figure with Bust and Hips sliders and a soft bounce when moving.
  - **Male**: a broader build with a Muscles slider (no bounce).
  - Everyone with the mod sees each player's pick and sliders. With no pick, slim-skin players get the female figure
    and wide-skin players the male body.
  - `/mzfigure others off` shows everyone else with the plain Minecraft body (`on` brings them back).
- **One smooth body.** The chosen body is drawn as one joined, rounded mesh: no gaps at the shoulders and hips in any
  pose, soft skin shading, and your own arms look the same in first person.
- **Clothes fit the body.** Shirts, pants, shoes, cloaks, hats and armour fit both bodies at every size and in every
  stance, without clipping.
- **Their own animations.** Each body has its own walk, sprint, jump and landing, sneak, tactical crouch and prone,
  plus a few idle animations that play when you stand still.
- **Fast.** The bodies draw in less detail further away, so a full lobby costs little frame rate.
- **Debug poses.** `/tacticaledbg pose sit|sitopen|sitlean|back|stomach|kneel|kneel1 [left|right]|off` for testing
  the bodies and clothes.

# MZ-Movement 1.8.33

Fabric mod for Minecraft 26.3. Install it with Fabric API. Goes with the server's MinecraftZombies 1.14.19 and
MZMovementPlugin 0.4.15.

Cleaner hits and falls: no more vanilla grunts and landing thuds doubling up our own sounds.

## New since 1.8.32

- **One clean grunt per hit.** Hitting a zombie used to double the grunt: the server's hurt packet played on top of
  the hit sound we play ourselves. The vanilla hurt grunt is gone; the grunt now plays locally, once per hit, with
  the server's own once-per-hit hurt sound.
- **No landing thud under falls.** The vanilla thud that played under every fall is gone, so a fall is heard only
  through our own fall sounds — and the server's landing sound now actually plays when you land.

# MZ-Movement 1.8.32

Fabric mod for Minecraft 26.3. Install it with Fabric API. Goes with the server's MinecraftZombies 1.14.18 and
MZMovementPlugin 0.4.9.

Sand on the screen in a sandstorm.

## New since 1.8.31

- **Sand on the screen.** In one of the Ambience plugin's sandstorm areas a warm sand haze blows in from the edges,
  sand is driven sideways by the wind in long streaks, and the odd gust sweeps a brighter band across; the colours go warm and
  the corners dim. It scales with the area's density like the other area effects and fades with them. The plugin sends
  the sand's density on its own message (the areas message is full), so it works with Ambience 1.10.2 and newer.
  `/tacticaledbg screenfx sand` previews it.

# MZ-Movement 1.8.31

Fabric mod for Minecraft 26.3. Install it with Fabric API. Goes with the server's MinecraftZombies 1.14.18 and
MZMovementPlugin 0.4.9.

A zombies HUD of its own in a game, chat as floating cards, every gun its own inspect, more zombie looks and ways to
move, and flames on the screen while you burn.

## New since 1.8.23

- **A zombies HUD of its own.** In a game the vanilla hotbar, XP bar, effects, air bubbles, chat and sidebar are
  hidden, and a HUD in the dark-and-red style of the round tally and player panel takes their place:
  - your weapon at the bottom in the middle: its name (shimmering blue-violet when Pack-a-Punched), the clip in big
    numbers and the reserve small beside it, the clip as a row of rounds that empty shot by shot, a bar while
    reloading, and the weapons you carry with a marker that slides to the one in your hand
  - RELOAD, LOW AMMO or NO AMMO under the crosshair
  - your perks as coloured tiles above the round tally, each popping in with its name and showing the perk's bottle
  - the zombies left beside the round tally, and the teleporter link countdown in the top-left corner
- **Chat as floating cards.** In a game every message gets its own dark card with a red edge, bobbing gently on its
  own. New messages swing in from the left with a white-hot edge and push the older ones up, which then drift up and
  fade away. Open the chat and the history cascades in and scrolls with the wheel; the card under the mouse grows,
  moves towards it and lifts while the others dim, and the cards lean a little towards the mouse. Hover text and
  clickable links still work. The typing line is a dark band with a red edge, and the HUD in the bottom-left corner
  fades out under the open chat.
- **The HUD moves with you.** It trails behind the view when you turn and springs back, and bobs as you walk (off
  with View Bobbing). A hit shakes the whole HUD, harder for a bigger hit.
- **Interference when you're low.** Low on health or downed, the HUD breaks up like a bad signal: thin bands slide
  sideways with a wave rolling down the screen, jitter with static and now and then tear, more the lower your
  health.
- **The mouse wheel picks weapons only.** In a game, scrolling steps through the weapons you carry and skips empty
  slots and perks.
- **Aiming sounds.** Bringing a gun up to aim plays the server sound pack's aim-in sound, lowering it the aim-out
  sound (mz:aim_in / mz:aim_out), heard only by you, once each time. Switching items stays silent. Without those
  sounds on the server it falls back to the gear rustle from the guns pack, never both.
- **Every gun its own inspect.** Each gun has its own inspect with its own handling sounds: checking the magazine,
  working the bolt, thrust-stroke, cylinder or break action, pulling the charging handle, spinning a pistol or flipping the
  Ray Gun.
- **Reloads take the whole magazine.** The S12's magazine comes out with its floorplate, and the M1 Garand's clip
  and the B23R, Five-seven and Kap-40 magazines now come out at all. Top-fed magazines (PDW-57, Garand) lift off over
  the top instead of through the gun, and the DSR 50 changes its magazine and works the bolt instead of feeding
  rounds one by one.
- **Seven new zombie looks (5 → 12):** a lab coat, a worker, a civilian, a dress, a gas mask, a charred one and a
  farmer, each with its own skin tone (pale, yellowed, livid or charred), bloodier and more torn, with the flesh gone
  in patches. Any look can come with any walk.
- **More ways for zombies to move:**
  - **Walks (8 → 11):** dragging a dead leg on its toe, a hunched, crouching lurch, and reeling with arms flung out
    wide.
  - **Sprints (8 → 11):** nearly on all fours with both arms clawing together, arms flailing over its head, and a
    shoulder-first charge with one arm folded across its chest.
  - The special zombies' models have the new walks and sprints too.
- **Flames when you burn.** On fire, a hot glow breathes in from the screen's edges with flickering flames. In lava
  it's fuller, with an orange cast and a second layer of flames. It stays while you keep burning and fades out once
  you stop. Burns no longer flash the blood on the edges.
- `/tacticaledbg round <n>` previews the round tally, and `/gundbg reload`, `inspect` and `freeze` show a gun's
  animations in singleplayer.

# MZ-Movement 1.8.23

Fabric mod for Minecraft 26.3. Install it with Fabric API. Goes with the server's MinecraftZombies 1.14.11 and
MZMovementPlugin 0.4.8.

Sprint to get up from a crouch or prone, and crawling diagonally is no longer a shortcut.

## New since 1.8.21

- **Sprint to get up.** Pressing sprint while crouched or prone stands you up, and if you keep holding it you start
  sprinting once you're back on your feet. If there's no room to stand, it says so, the same as jump.
- **Crawling diagonally is no faster.** Prone, crawling forward and sideways at once moved about 1.4 times as fast as
  crawling straight (Minecraft stretches slow movement out towards the corners of a square). Now you crawl at the same
  speed in every direction, prone and downed alike.

# MZ-Movement 1.8.21

Fabric mod for Minecraft 26.3. Install it with Fabric API. Goes with the server's MinecraftZombies 1.14.10 and
MZMovementPlugin 0.4.6.

A Black Ops zombies style player panel that shows how hurt you are, more ways for zombies to move, and the bus no longer
pushes you into the ground.

## New since 1.8.18
- **More ways for zombies to move.** Each zombie picks one of more styles:
  - **Walks (4 → 8):** a broken neck with the head on its shoulder, the classic arms-out shamble, a stiff dragged
    leg that hitches every step, and a twitchy jerking walk.
  - **Sprints (4 → 8):** a berserk run with windmilling arms, a low bent-double run, a lunge with both arms thrust
    out, and a reeling sprint lurching side to side.
  - **Idles (3 → 5):** a broken-neck sway with arms reaching, and a slumped, chattering one whose head snaps up.
  - **Crawlers (3 → 5 each, slow and fast):** hauling with both arms, scrabbling, one arm working frantically, and
    big two-armed heaves.
- **Denizens** have two new crawls and two new runs: slinking low, frog-like bounding, a splayed-out skitter, and
  leaping along on both arms.
- **Special zombies.** The giant and the screamer each have four walk styles instead of two. The giant adds
  upright with raised fists, and hunched like a gorilla. The screamer adds creeping with its claws by its face, and
  a broken neck with one claw trailing. The soldier gets the new ordinary styles plus its own drilled march, a
  crouched advance, a charge with an arm over its face, and a rush.
- **Fixed: the bus pushing you into the ground.** Walking along the bus's side (most often towards its front), a
  step up a kerb or slab, or a jump, while brushing against it moved you across at your old height, into the block.
  The bus now never moves you lower than the blocks allow.
- **You look as hurt as you are.** The more health you've lost, the more blood creeps in from the screen's edges:
  a patchy rim at first, then deeper in with clots and dark veins. Under about half health it throbs with a
  heartbeat that gets faster as your health runs out. Each hit flashes the edges and tints the screen red for a
  moment, more for a bigger hit.
- **A bloodied, living portrait.** Your portrait in the player panel gets bloodier in three stages, its frame turns
  red, and the blood moves: each hit bursts fresh, bright splats onto it, and runs of blood trickle down from them,
  slow down and stop, then darken as they dry. Low on health, new runs start with the heartbeat. With each hit the
  panel shakes, your head is knocked back and flashes red. The more hurt you are, the lower your figure slumps and
  the harder it breathes. Downed, it hangs its head. As you heal, the blood dries off.
- `/tacticaledbg hud` shows the panel with made-up points and teammates, to try it in singleplayer
  (`/damage @s 4`).
- **A player panel in the bottom-right corner, Black Ops zombies style.** A live 3D portrait of you (head and
  shoulders, your own skin and cosmetics, slowly swaying) in a dark red frame, your points in big numbers with a green
  "+10" or red "-950" floating off them as they change, and a red health bar under them that eases down with a pale
  trail when you're hit, flashes and pulses when low. Your teammates sit above it, one row each: their face, name and
  points (red and blinking while downed, greyed out while dead). Shown only in a game (the server's tacticalmovement:hud
  message); while it's up the vanilla hearts, hunger and armour are hidden. Hidden with F1 and in the game-over cutscene.

# MZ-Movement 1.8.18

Fabric mod for Minecraft 26.3. Install it with Fabric API. Goes with the server's MinecraftZombies 1.14.5.

## New since 1.8.12

- **Zombies climb in over a barrier's fence.** With the boards torn off, a zombie climbs over the fence side on, one of
  three ways (barrier_climb_1..3, the server's acts 16, 18 and 19): a hand on the rail, leaning away from the window, a
  leg swung up and over sideways; ducking under the window's top as its weight goes over; the other leg carried round
  over the rail as it turns to face in; then on at the players. One leads with the right leg, one with the left, one is
  quicker and wilder. A sprinter dives over instead, hands planted on the rail, knees tucked, landing running
  (barrier_vault, act 17). Checked against the fence's rails and the window's top: nothing passes through them.
- **Each gun's own handling sounds.** Reloads, the bolt or thrust-stroke between shots, inspecting and picking a gun up play that
  gun's own sounds from the guns pack (mzguns:handling.<gun>.<sound>), the shared ones when the pack has none for it.
  A gun picked up is made ready the way it's worked: a bolt closed, a thrust-stroke racked, a break-action or cylinder shut.

# MZ-Movement 1.8.12

Fabric mod for Minecraft 26.3. Install it with Fabric API. Goes with the server's MinecraftZombies 1.13.3.

## Fixed since 1.8.11

- **The Pack-a-Punched Ray Gun leaves red scorch marks.** Its bolt was red, but the burn it left on walls and floors
  was the plain Ray Gun's green; now it's red, with a red-hot glow in its cracks.

# MZ-Movement 1.8.11

Fabric mod for Minecraft 26.3. Install it with Fabric API. Goes with the server's MinecraftZombies 1.13.2 (and
MZMovementPlugin 0.4.5).

## New since 1.8.6

- **Bouncing the bus.** On the MinecraftZombies bus you stand and walk about while it drives: in at its doors and up its
  steps, along the aisle, up the ladder at the back onto its roof. It carries you with it, your view turning as it
  turns; its walls, seats and roof are solid; when it drives into you, you're pushed out of its way; and you keep its
  speed when you jump or step off. (Without the mod, players bounce in its seats.)
- **Zombies breaking into the bus.** A zombie at one of the bus's boarded windows hangs on by one hand on the sill, its
  feet braced on the side, and tears the planks off one by one with the other, reaching up to each plank where it is,
  yanking it away and flinging it aside as it comes off. With the boards gone it hauls itself up and dives in head
  first, landing on the floor inside. In the bus it walks (or stands) as it really does, not as the bus carrying it
  would make it look.
- **Zombies up onto the bus's roof.** At a player up on the bus's roof, a zombie beside it crouches, springs up,
  catches the roof's edge, hauls itself over and stands up there, then shuffles after them.
- **Pack-a-Punch knuckles.** While your gun is in the Pack-a-Punch machine, your empty hands come up, lace their
  fingers and push out, the knuckles cracking with each jab, then shake out and drop away. Other players see your arms
  do it too.

## Fixed

- **Thrown off the bus by crouch-jumping.** Crouched, a jump lands you on a seat; standing up there put your head into
  the roof (Minecraft only looks at blocks for room to stand), and the bus then pushed you out of its roof the shortest
  way: sideways, through its wall and off it. Now there's no room to stand up under the bus's roof (you stay crouched, as
  under a slab, also getting up from prone or a tactical crouch), and the bus never pushes you sideways out from under
  its roof or through one of its walls.
- **Stuck while sneaking on the bus.** Minecraft saw no blocks under the bus's floor and took every step for one off an
  edge, so sneaking stopped you dead; on the bus it doesn't.

# MZ-Movement 1.8.6

Fabric mod for Minecraft 26.3. Install it with Fabric API. Goes with the server's MinecraftZombies 1.9.8 and Cosmetics
1.2.0; the area effects and denizens need the Ambience plugin 1.8.0.

## New since 1.7.2

- **Denizens.** The new fog creatures have their own model: a small, big-headed crawler that scuttles on all fours,
  leaps, and bounces on a player's head. Other players see it on that player's head as they move; the player it is on
  sees claws raking across their screen, flaring with each scratch. A dead one collapses with its own death animation.
- **Burning zombies.** Zombies set alight by the Nuke thrash in the flames (crawlers writhe on the ground) and char
  black as they burn; the bodies they leave stay charred.
- **Smoke through windows.** Smoke now covers what you see through glass too, and in thick smoke the sun, moon, stars
  and sunset glow no longer shine through it. (With a shader pack on, the smoke works as before.)

# MZ-Movement 1.7.2

Fabric mod for Minecraft 26.3. Install it with Fabric API. Goes with the server's MinecraftZombies 1.8.4 and Cosmetics
1.2.0; the area effects need the Ambience plugin 1.7.0.

## Fixed

- **Smoke no longer flickers.** The smoke's brightness follows how light it is around you, and it used to judge that
  from a few spots on the screen, so it jumped as you looked around or moved. It now goes by the whole picture and
  changes smoothly.

# MZ-Movement 1.7.1

Fabric mod for Minecraft 26.3. Install it with Fabric API. Goes with the server's MinecraftZombies 1.8.4 and Cosmetics
1.2.0; the area effects need the Ambience plugin 1.7.0.

## New

- **Light haze.** Ambience areas can now go below density 1, down to 0.1: a faint haze you can see about 200 blocks
  through, thickening smoothly to the old density 1 (41 blocks). The snow, heat, water, dust and mist effects fade out
  the same way.

# MZ-Movement 1.7.0

Fabric mod for Minecraft 26.3. Install it with Fabric API. Goes with the server's MinecraftZombies 1.8.4 and Cosmetics
1.2.0; the area effects need the Ambience plugin 1.6.0.

## New

- **Finer smoke and area effects.** Ambience areas can now have densities like 5.5 or 6.3 instead of only whole numbers,
  and the mod shows each step: the smoke has a view distance for every 0.1 of density, and the snow, heat, water, dust
  and mist effects come in finer strengths. Walking into or out of smoke is also smoother.

# MZ-Movement 1.6.0

Fabric mod for Minecraft 26.3. Install it with Fabric API. Goes with the server's MinecraftZombies 1.8.4 and Cosmetics
1.2.0; the area effects need the Ambience plugin 1.3.0.

## New

- **Smoke fog.** In the Ambience plugin's new fog areas, thick smoke closes in around you, as from a fire nearby: you see
  about 16 blocks at the default density (41 at density 1, 5 at density 10), and the sky is gone. Dark billows roll
  across the whole screen, a dim glow comes up from below, and embers drift up. It looks the same with or without a
  shader pack, and it stays on even with `/tacticaledbg screenfx off`. Preview it with `/tacticaledbg screenfx fog`.

# MZ-Movement 1.5.2

Fabric mod for Minecraft 26.3. Install it with Fabric API. Goes with the server's MinecraftZombies 1.8.2 and Cosmetics
1.2.0; the area effects need the Ambience plugin 1.2.0.

## Fixed

- **Moving cosmetics move in the dressing room.** The shirt, trousers, boots and cloak of a moving set, such as the
  round 100 Void set, beat and creep on your character there, as they do in the world.

# MZ-Movement 1.5.1

Fabric mod for Minecraft 26.3. Install it with Fabric API. Goes with the server's MinecraftZombies 1.8.2 and Cosmetics
1.1.0; the area effects need the Ambience plugin 1.2.0.

## New since 1.4.0

- **Cosmetics that fit.** The server's shirts, trousers and boots bend at your elbows and knees and stay close to the
  body in every pose, and cloaks hang from your back.
- **Dressing room.** `/cosmetics` opens a screen with your whole character, ready in a tactical stance with a pistol:
  pick something to try it on, then buy it, wear it or take it off.
- **Zoom and turn.** Scroll over your character to zoom towards what you are choosing (head, body, legs or feet), and
  drag to turn it or, zoomed in, to look up and down it. It starts turning by itself again after 5 seconds.

# MZ-Movement 1.4.0

Fabric mod for Minecraft 26.3. Install it with Fabric API. Goes with the server's MinecraftZombies 1.8.0; the area
effects need the Ambience plugin 1.2.0.

## New

- **Hit what you see.** Shots and knife swings land on the zombie as it is drawn on your screen, arms and legs included.
- **Wounds where you hit.** Bullet holes and slashes appear on the exact arm, leg or part of the face that was hit.
- **Marks on blocks.** Bullet holes and knife cuts on stone, wood, metal, glass, earth, cloth and snow, and the Ray
  Gun's scorch.

## Changed

- **Ducking zombies crouch.** Getting through a low window, they stay on their feet, knees bent and hunched over,
  instead of flattening out like crawlers.
- **Area effects cover less of the screen.** Snow, fire, water, dust and mist keep to a narrow band round the edges and
  corners. The screamer's effects are unchanged.

# MZ-Movement 1.3.12

Fabric mod for Minecraft 26.3. Install it with Fabric API. Goes with the server's MinecraftZombies 1.7.1; the area
effects need the Ambience plugin 1.2.0.

It plays the same as 1.3.11: these notes add the special zombies, which that version's left out.

## New since 1.3.7

- **Special zombies:** soldiers, screamers and giants have their own looks, and the screamer its own scream and spit
  animations.
- **Ducking zombies:** a zombie getting through a low window crouches and scuttles through on its feet and knuckles.
- **Screen effects:** bile splattered over your screen when a screamer spits on you, and the view rattling when one
  screams near you. Standing in a snow, fire, water, dust or mist area frosts, heats, wets, hazes or fogs the screen.
  The effects sit around the outer parts of the screen and leave the middle clear.
  `/tacticaledbg screenfx off` turns them off.

# MZ-Movement 1.3.11

Fabric mod for Minecraft 26.3. Install it with Fabric API. Goes with the server's MinecraftZombies 1.7.1; the area
effects need the Ambience plugin 1.2.0.

## New

- **Special zombies:** soldiers, screamers and giants have their own looks, and the screamer its own scream and spit
  animations.
- **Ducking zombies:** a zombie getting through a low window crouches and scuttles through on its feet and knuckles.
- **Screen effects:** bile splattered over your screen when a screamer spits on you, and the view rattling when one
  screams near you. Standing in a snow, fire, water, dust or mist area frosts, heats, wets, hazes or fogs the screen.
  The effects sit around the outer parts of the screen and leave the middle clear.
  `/tacticaledbg screenfx off` turns them off.

# MZ-Movement 1.3.7

Fabric mod for Minecraft 26.3. Install it with Fabric API. Needs the server's MinecraftZombies 1.6.2.

## New

- **Aiming sounds:** bringing a gun up to aim plays a short rustle of gear (`mzguns:handling.ads_in`), and lowering it
  another (`ads_out`). Only you hear your own. The sounds come from the server's guns pack.
- **Scopes:** aiming the Barrett, DSR-50, SVU or SMR ends looking through its scope: a clear lens with a reticle and a
  soft edge, the rest of the screen a see-through dark, zoomed further in. The gun and arms are hidden while you look
  through it, and so is the crosshair.

- **Hip fire:** the mod tells the server when you aim down the sights (`tacticalmovement:aim`). With MinecraftZombies
  1.6.2 shots from the hip spread out and aimed ones go where you look.

## Changed

- **Round end:** the tally blinks for five seconds instead of three, and the last blink fades away instead of vanishing.

## Fixed

- **Reload sounds stay with you.** Your own reload and handling sounds play in your hands. They were placed in the world
  at your body and swung from one ear to the other as you turned while reloading.
- **Tall guns sit lower from the hip.** A gun's top is held no higher than a usual rifle's, so the scoped rifles (and other
  tall ones) no longer fill the side of the screen.

# MZ-Movement 1.3.6

Fabric mod for Minecraft 26.3. Install it with Fabric API. Needs the server's MinecraftZombies 1.6.0.

## Changed

- **Power-up icons** sit in a row in the middle, just above the stamina bar, instead of the bottom-right corner.

# MZ-Movement 1.3.5

Fabric mod for Minecraft 26.3. Install it with Fabric API. Needs the server's MinecraftZombies 1.6.0.

## New

- **Power-up icons:** Insta-Kill, Double Points and Fire Sale show as icons in the bottom-right corner while they run,
  with a bar under each that empties. They blink as they run out, faster in the last two seconds.

# MZ-Movement 1.3.4

Fabric mod for Minecraft 26.3. Install it with Fabric API. Needs the server's MinecraftZombies 1.4.8.

## Fixed

- **Mirror reflections move like you.** Mannequins (and so the server's mirror reflections) now go prone, tactical
  crouch and dive with you, and get the same sword stance, gun pose and sprint/sneak arm motion as players.

# MZ-Movement 1.3.3

Fabric mod for Minecraft 26.3. Install it with Fabric API. Needs the server's MinecraftZombies 1.4.8.

## Fixed

- **Mirrors and mannequins no longer crash the game.** Player-shaped entities that aren't players (vanilla
  mannequins, and the reflections in the server's mirrors) are now drawn normally instead of crashing the client.

# MZ-Movement 1.3.2

Fabric mod for Minecraft 26.3. Install it with Fabric API. Needs the server's MinecraftZombies 1.4.8.

## New

- **Shocked zombies:** zombies hit by the Wunderwaffe convulse in one of three shock animations, with little arcs of
  lightning crawling over them, before they drop.
- **Ray Gun bolts:** the Ray Gun fires a glowing green bolt with rings round it (red once Pack-a-Punched), which bursts
  into an expanding ring where it lands.

# MZ-Movement 1.3.1

Fabric mod for Minecraft 26.3. Install it with Fabric API. Needs the server's MinecraftZombies 1.4.7.

## New

- **Wunderwaffe DG-2** (and its Pack-a-Punched DG-3 JZ): its lightning is drawn as a flickering, forking bolt that
  jumps from zombie to zombie, and a reload swaps the three glowing bulbs on its side. It's held a little lower from the
  hip so it doesn't block your view.

# MZ-Movement 1.3.0

Fabric mod for Minecraft 26.3. Install it with Fabric API. Needs the server's MinecraftZombies 1.4.6.

## Guns

- **Held in both hands**, in first and third person, with animations for each kind of gun. Pistols are one-handed.
- **Kick** on every shot, and firing while sprinting brings the gun back up.
- **Reloads move the gun itself:** magazines come out and go back in, double-barrels break open, bolts and thrust-strokes are
  worked, revolver cylinders swing out.
- **Aim down the sights** with sneak or right click, standing, crouched or prone.
- **Inspect** your gun with I. A new gun from the wall or the box is looked over when you pick it up.
- **Bullet tracers**, and reload and handling sounds in time with the animations.
- **Full auto:** hold the attack button to keep firing automatic guns.

## Perks

- Drinking a perk plays out in full: the bottle comes up, is opened, drunk and thrown away.

## Fixed

- Zombies killed in a window no longer freeze at the start of their death.

# MZ-Movement 1.2.3

Fabric mod for Minecraft 26.3. Install it with Fabric API.

## Fixed

- Weather on zombies now shows in the arenas (it only worked in the overworld itself, and the arenas are worlds of
  their own), and under barrier-block roofs.

# MZ-Movement 1.2.2

Fabric mod for Minecraft 26.3. Install it with Fabric API.

## New

- **Weather on zombies:** snow settles on zombies out in the snow, rain soaks them (and water), and desert or badlands
  dust clings to them. It builds up over a few seconds outside and wears off once they're out of it; corpses keep it.

# MZ-Movement 1.2.1

Fabric mod for Minecraft 26.3. Install it with Fabric API.

## New

- **Five zombie looks** (uniform, greatcoat, officer, torn, bandaged), each with matching gore and ragdoll joints.
- **A real open mouth** with teeth, and blood that runs down from wounds.
- **Ragdolls** no longer pass through themselves, and corpses hang their jaw open.

## Fixed

- Ragdolls spinning in place: bodies now settle and lie still (tested over 300 random falls, none spun).
- Hold-F repair stopping when you move.

# MZ-Movement 1.2.0

Fabric mod for Minecraft 26.3. Install it with Fabric API.

## New

- **Renamed to MZ-Movement** (it was "Tactical Movement"): the mod list, the key binds category
  (Options > Controls > Key Binds > MZ-Movement) and the jar, now `mz-movement-<version>.jar`.
- **New icon** in the server's theme: glowing eyes in the purple static.

## Updating by hand

Delete the old `tactical-movement-*.jar` from your `mods` folder before adding the new jar: two copies of the
mod stop the game from starting. The Prism instance and the Windows installer from theblockyzombies.net
remove it for you, and a freshly imported modpack or CurseForge profile starts clean.

# MZ-Movement 1.1.0

Fabric mod for Minecraft 26.3. Install it with Fabric API.

## New

- **One zombie model for everyone:** a jointed Blockbench zombie with idle, walk, sprint, attack,
  rise and death animations, in several styles. Players without the mod see the same model through
  the server.
- **Five zombie looks:** long-dead 1940s soldiers (rifleman, greatcoat, officer, torn, bandaged),
  also worn by the zombies in the death cutscenes.
- **Crawlers:** zombies whose legs get blown off fall and keep crawling and attacking.
- **Gore:** hits tear off chunks of skin and meat; corpses keep their wounds and stumps.
- **Throw Grenade key (G).**

## Fixes

- The crosshair ignores [BlockBlocker](https://github.com/TTG24/BlockBlocker)'s invisible wall colliders.

## Default keys

C prone, X crouch (toggle), R reload, G throw grenade, V inspect sword. Change them under
Options > Controls > Key Binds > Tactical Movement.
