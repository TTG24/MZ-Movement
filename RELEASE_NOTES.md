# MZ-Movement 1.8.18

Fabric mod for Minecraft 26.3. Install it with Fabric API. Goes with the server's MinecraftZombies 1.14.5.

## Changed since 1.8.17

- **Zombies climb over a barrier's fence side on, three ways.** No more bending over it: a zombie turns side on with
  a hand on the rail, leans away from the window and swings its near leg up and over sideways, straddles the rail,
  ducks under the window's top as its weight goes over, then leans the other way and carries its other leg round over
  the rail as it turns to face in, and comes on. barrier_climb_1 leads with the right leg, 2 with the left, 3 is
  quicker and wilder (a hop up, a deeper lean, the free arm clawing, the head lolling, a stumble as it lands). The
  server picks one each time (acts 16, 18, 19).

# MZ-Movement 1.8.17

Fabric mod for Minecraft 26.3. Install it with Fabric API. Goes with the server's MinecraftZombies 1.14.4.

## Changed since 1.8.16

- **Climbing in hand over hand.** barrier_climb: the right hand on the rail and the right leg over, stepping down
  inside; then the left hand on it in its place and the left leg round; then away. It leans into the window only as
  far as the block-high gap over the fence needs (about 60 degrees all told, before nearly 90), shoulders forward and
  the head down, no longer hunched over with its head tipped back.

# MZ-Movement 1.8.16

Fabric mod for Minecraft 26.3. Install it with Fabric API. Goes with the server's MinecraftZombies 1.14.3.

## Changed since 1.8.15

- **Zombies step in over a barrier's fence.** barrier_climb: hands on the rail, holding itself up on its arms, one leg
  swung over and stepping down inside, the other brought round after it, then away at the players, leaning into a run.
  Still clear of the fence's rails and the window's top.

# MZ-Movement 1.8.15

Fabric mod for Minecraft 26.3. Install it with Fabric API. Goes with the server's MinecraftZombies 1.14.2.

## Fixed since 1.8.14

- **Zombies climbing in over a barrier no longer pass through the fence.** barrier_climb was redone: hauled up on the
  arms until the hips are over the top rail, the first leg goes over folded and high, the trailing one is held up behind,
  and the second leg comes round out to the side, over the rail, not through it.

# MZ-Movement 1.8.14

Fabric mod for Minecraft 26.3. Install it with Fabric API. Goes with the server's MinecraftZombies 1.14.1.

## New since 1.8.13

- **Each gun's own handling sounds.** Reloads, the bolt or pump between shots, inspecting and picking a gun up play that
  gun's own sounds from the guns pack (mzguns:handling.<gun>.<sound>), the shared ones when the pack has none for it.
  A gun picked up is made ready the way it's worked: a bolt closed, a pump racked, a break-action or cylinder shut.

# MZ-Movement 1.8.13

Fabric mod for Minecraft 26.3. Install it with Fabric API. Goes with the server's MinecraftZombies 1.14.0.

## New since 1.8.12

- **Zombies climbing in over a barrier's fence.** With the boards torn off, a zombie climbs over the fence: hands on the
  rail, a leg over, astride it hunched under the window's top, the other leg over, standing up inside (barrier_climb,
  the server's act 16). A sprinter dives over it instead, hands planted on the rail, knees tucked, landing running
  (barrier_vault, act 17). Both are in every zombie model (and the server's, for players without the mod).

# MZ-Movement 1.8.12

Fabric mod for Minecraft 26.3. Install it with Fabric API. Goes with the server's MinecraftZombies 1.13.3.

## Fixed since 1.8.11

- **The Pack-a-Punched Ray Gun leaves red scorch marks.** Its bolt was red, but the burn it left on walls and floors
  was the plain Ray Gun's green; now it's red, with a red-hot glow in its cracks.

# MZ-Movement 1.8.11

Fabric mod for Minecraft 26.3. Install it with Fabric API. Goes with the server's MinecraftZombies 1.13.2 (and
MZMovementPlugin 0.4.5).

## New since 1.8.6

- **Riding the bus.** On the MinecraftZombies bus you stand and walk about while it drives: in at its doors and up its
  steps, along the aisle, up the ladder at the back onto its roof. It carries you with it, your view turning as it
  turns; its walls, seats and roof are solid; when it drives into you, you're pushed out of its way; and you keep its
  speed when you jump or step off. (Without the mod, players ride in its seats.)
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
  leaps, and rides on a player's head. Other players see it on that player's head as they move; the player it is on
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
- **Reloads move the gun itself:** magazines come out and go back in, double-barrels break open, bolts and pumps are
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
