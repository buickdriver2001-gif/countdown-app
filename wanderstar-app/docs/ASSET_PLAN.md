# Wanderstar: real models and sounds (plan)

Rule: only CC0 (public domain) assets. Record every one in `app/src/main/assets/*/CREDITS.txt`.
Rule: finish each part end to end (convert, load, swap, render-check, GameTest ALL GOOD) before shipping.

## Where to get them (checked 2026-12-10)
- opengameart.org: reachable. Quaternius packs are mirrored here (quaternius.com's own downloads are Google Drive links, which are blocked).
- kenney.nl: refuses downloads. Use Kenney's packs mirrored on OpenGameArt.
- Downloads go in `/tmp/assets/dl` (models) and `/tmp/assets/snd` (sounds). URLs: `https://opengameart.org/sites/default/files/<file>`.

## Model packs and what they're for
Formats in these OGA mirrors: OBJ+MTL (static) and FBX/Blend (animated). No glTF, except the animation library.

| Pack (file) | Use in game |
|---|---|
| `ultimate_spaceships_-_may_2021.zip` (11 ships, OBJ + per-colour PNG textures) | Player ship designs (5), pirate designs (2-3), traffic later. Textured: bake each triangle's colour from the texture at its UV centroid into vertex colours. |
| `ultimate_modular_sci-fi_-_feb_2021.zip` (91 OBJ pieces) | The station's hangar (done, 0.20.0); crashed-ship/outpost points of interest later. |
| `spacekit_2.0.zip` (Kenney, CC0) | The station's exterior (done, 0.20.0); astronauts, rovers, rocks later. |
| `animated_mech_pack_-_march_2021.zip`, `Animated Robot - Oct 2018.zip` | Sentinels (later). |
| `Animal Pack Vol.2`, `Farm Animals`, `Animated Fish Pack`, `Animated Monster Pack`, `cute_animated_monsters_-_aug_2020.zip` | Creatures. OBJ is static. Animation is FBX only. |
| `universal_animation_librarystandard.zip` (Godot .glb: humanoid + many clips) | Astronaut / other player (multiplayer) / third-person. |
| Still to fetch: `sci-fi_essentials_kit_models.zip` (88 MB), `modular_scifi_megakitstandard.zip`, `stylized_nature_megakitstandard.zip` (104 MB), `survival_pack_-_sept_2020.zip`, `ultimate_nature_pack_by_quaternius_1.zip`, `SpacePack.zip` | Props, trees/plants/rocks, multi-tool. |

Planets and terrain stay procedural, like No Man's Sky.

## Pipeline
1. `tools/convert.py` (to write, Python + PIL, no installs): OBJ+MTL(+texture) to the game's vertex format (pos, normal, linear colour, metal/rough/glow). Material-name rules: names with glass/window go glossy, light/emissive/engine go glowing. Output little-endian `.wsm` files in `app/src/main/assets/models/`, scaled and centred, nose +z, up +y, x = port.
2. Animated creatures: write a binary-FBX reader in the converter (zlib arrays, Geometry, Deformer/Cluster skin weights, AnimationStack/CurveNode). Bake 4 clips (idle, walk, run, death) to per-frame bone matrices at 15 fps. Or keep the current procedural limb animation, applied to model parts split by bone weight.
3. `ShipModel`: load `.wsm` through the existing `upload()`. Keep the procedural models as fallbacks if an asset fails to load.
4. Per-model data the game needs: exhaust nozzles, gear height, cannon muzzles, fuel port (`FuelCab.PORT`), collision radius. Store these in a sidecar JSON next to each model.
5. Check every swap with `tools/shot.sh` views (ship, fight, station, fauna, cab) and run GameTest.

## Sounds
Done in 0.15.0: recorded one-off sounds through SoundPool (`assets/sfx`, with credits). Still left:
- recorded loops for engine, wind, jetpack and pulse (Kenney `spaceEngine*`, `engineCircular`), with volume and pitch following thrust
- an alarm
- UI open/close sounds
- weather loops (sfx_100_v2 `loop_ambient`, `loop_water`)

## After models
- End goal: the Far Shore, 4.7 quintillion light years away.
  - Rift Shards: one from each galaxy's black hole the first time you go through it, or one per battleship you destroy. 5 needed.
  - Rift Drive: fitted at a station.
  - 5 rift jumps, each needing a full tank, with stops in "the Between" (dark void, refuel by fuel cab).
  - Arrive at the Far Shore galaxy (new id beyond Universe.COUNT; block ordinary courses to and from it). Ending screen with stats, then free play.
- Multiplayer: dropped by the user (2026-12-11).

## Open requests from the user (2026-12-10 and 11): status
Done:
- 0.16.0: pirates much tougher; pulse effect dies away in every mode; scans only mark your ship when close; crystals glow after a scan; bolts and missiles leave from the cannons; a bit more fuel use; the sun fades in leaving a storm; HEIGHT only in the air (nearest world and distance otherwise).
- 0.15.1: the centre reticle only in fights. 0.17.0: textured 3D ship models. 0.18.0: super pulse (more than 1 ly, more fuel), colourful warps, imperial units. 0.18.x: battleship model, its turrets destroyable.
- 0.19.0: out of fuel the ship coasts (no steering or boost); pirates not "lost" while closing in; autopilot steers round planets; menu pictures of the new ships; space dust clouds in 45% of systems.
- 0.20.0: the station's own 3D model (Kenney Space Kit pieces), and a hangar interior when docked (Quaternius Modular Sci-Fi pieces): the screen fades as you go in, the ship parks on the pad, the camera drifts round it, and the station's screen comes up over it (see-through, on a card). Fades out again on undocking.
- 0.21.0: explosions rebuilt from soft sprites (puff.vert/puff.frag, drawn back to front): a blinding flash, boiling fireballs that cool from white through orange to dull red, a shock ring, sparks, burning debris trailing smoke, and smoke that spreads and lingers. Bigger blasts last longer (Combat.blastLife).
- 0.21.1: the gas giant's "hard dark circle" and vanishing body: its pass set the near plane from the straight-line distance, but depth runs along the view, so off to the side the near plane cut the sphere's nearest part away. Near planes now allow for the screen's corners (Renderer.safeNear) for the giant, its rings, the star, the station, the battleship and planets seen from outside their air. Ringlets finer than a pixel fade to their average (no shimmer far off).
- 0.22.0: a CAM button (top right, while flying): the chase camera, or free look, where the view stays wherever you drag it (remembered between games). Also fixed: after undocking (and after arriving from a cruise or a warp) the camera could stay facing backwards until you steered.
- 0.23.0: dying, GTA-style in our own words: shot down, time sinks to a fifth of its speed, the colour drains to grey with the edges closing in, the camera draws back and circles the wreck, "SHIP DESTROYED" comes up on a dark band with what you lost; then dark, and you come round in the station's hangar. Blacking out on foot: the view slumps to the ground, "BLACKED OUT"; you come round by your ship. Test-build commands "shotdown" and "faint".
- 0.24.0: truly volumetric clouds (cloudvol.frag): marched through a shell (a fifth of the air thick) in a half-size picture, stopping at the ground (its depth copied with Gl.blitDepth); the cloud map gives where, the height gives rounded bases and billowing tops, 3D noise wears the edges; light marched toward the sun for self-shadow, silver edges, powder. Steps by quality (Ultra 30, Sharp 22, Balanced 14; Smooth keeps the flat clouds, as do reflections and the view from far off, faded across).
- 0.25.0: recorded engine, jetpack and pulse-drive loops (Kenney Sci-Fi Sounds, made seamless by tools/make_loops.py, mixed in Sound's own thread so pitch and volume follow the throttle; the made-up voices stay as a fallback). Real plant and rock models (Quaternius Ultimate Nature Pack, tools/convert_flora.py): trees, pines, bushes, rocks, cacti, tinted per world, with simplified far versions of the same shapes.
- 0.25.1: volumetric clouds from every height and on every setting (Smooth 10 steps). The flat map only takes over where the whole cloud layer is thinner than a pixel on screen (a far world), where they look the same and the volumetric ones would only sparkle; fine detail fades with distance too.
- 0.26.0: real animated animals instead of the built blobs (tools/fbxread.py, tools/convert_creatures.py: skinned meshes and moves baked to bone matrices; skin.vert; Gl.uniform4fv). Four-legged species are cows, horses, zebras, wolves, dogs or cats (walking, running when they bolt, idling when they stop, blended); two-legged "striders" horses, zebras, dogs or cats; hoppers sheep, pigs or llamas (leaping); flyers bats or dragons. Each species tints its animal with its own colours; the built shapes stay as a fallback.
- 0.27.0: the Far Shore and more universes. Eight universes (Universe.UNIVERSES), each 1.7e17 ly beyond the last (Universe.GAP_LY), with its own name (Universe.TITLES), galaxy positions, galaxy seeds and names; the first is unchanged (same seeds, so old saves are the same place). In each but the last, one galaxy 18 to 45 million ly from galaxy 0 has the Rift at its heart (Universe.rift): a violet black hole ("The Rift" on the maps and its marker), with a warning when you get near. Falling through it crosses into the next universe's first galaxy (one way, as in No Man's Sky: the last universe's progress stays behind; ship, credits, cargo and suit come along) with a card for the new universe. The eighth is the Far Shore, 1.2 quintillion ly from home, with an ending card ("Keep exploring"). Saves keep a "universe" line (older saves load in the first). The UNIVERSE map shows the universe's name, "universe N of 8", the Rift (always marked) and the distance and Rifts left to the Far Shore. Light years read up to quintillions (Units.ly). Test-build command "rift" (straight to the Rift's system). The map and sky caches are keyed per universe (Galaxy.key, the sky by system seed).
- 0.28.0: variety and HD combat. Four station designs from Kenney Space Kit pieces (ring, spoke, twin ring, wheel: tools/compose_kit.py --stations; ShipModel.STATION_FILES, picked per system by ShipModel.stationKind). Five pirate designs (Quaternius Ultimate Spaceships: Insurgent, Executioner, Challenger, Zenith, Bob), each pirate in one of six paints (Combat.PIRATE_PAINTS; ship.frag's uPaint keeps a model's light and shade in a new colour). The battleship's turrets are Kenney's turret_double and turret_single (a base standing on the hull, a head that turns and lifts its guns at you; a destroyed one leaves its base), its reactor a glowing Kenney glass dome set in the stern; each battleship has its own name ("the Iron Maw"), paint (Combat.BS_PAINTS), turret mix and fighters to match, kept while it hunts you (Combat.bsLook, saved as "bslook"). Lasers are energy beams (fx.frag: a negative strength draws a white-hot core, its colour and a soft halo) with a hot glow at the head; flashes at pirates' and turrets' guns; hits flash the turrets and reactor (ship.frag's uFlash). Missiles are a 3D model (Kenney rocket pieces), with a flickering flame, a glow at the nozzle and a billowing smoke trail (soft sprites) that lingers after them (Combat.smokes).
- 0.29.0: every natural thing a made model: grass (Quaternius Grass, simplified for its numbers), toxic worlds' giant mushrooms (Aredon's CC0 "LowPoly Mushroom", OpenGameArt), exotic worlds' "spire" trees as glowing alien palms (Quaternius PalmTree_2), mineral deposits as Kenney crystal rocks coloured per mineral (three shapes), asteroids as Kenney rocks (three shapes). The handheld mining tool is Quaternius's Sci-Fi Essentials Kit pistol (textured, its emissive parts glowing; tools/convert_tool.py). The built shapes stay only as fallbacks.
- 0.30.0: the fuel cab is Kenney's cargo craft (craft_cargoB) in cab yellow, its side hulls the tanks, headlamps and engines lit (compose_kit.py --nature writes cab.wsm; FuelCab.NOZZLE and ENGINES moved to fit it).
- 0.31.0: more plants (Quaternius Ultimate Nature Pack): birches on lush worlds (with far versions), palms on ocean worlds, snowy pines on frozen worlds (with far versions), dead trees on toxic and desert worlds, flowers and berry bushes among the shrubs (FloraModel.BIRCH..BERRIES; farOf/isFar/hasFar/isShrub replace the per-kind checks).
- 0.32.0: the Comet, a racer for sale (150,000 cr, holds 45): Kenney's craft_speederD in white and racing blue; its pulse drive reaches 100,215 mph (Design.pulse 2.8 of PULSE_SPEED 16,000 m/s). The pulse drive now drops out before worlds and stars far enough ahead to slow down in time at any speed (Game.pulseAhead). Every ship's engines (and pirates') have a hot glow filling each nozzle (a glow sprite), seen from any side.
- 0.32.1: fixes 0.32.0 closing at start (the ships menu had five pictures for six ships; it now has the Comet's, and a ship without a picture is listed without one; the test checks every ship has its picture). The engine glow sits just inside each nozzle and fills it, so it no longer shows as a blob from the front. The Comet's paint is satin rather than mirror-bright.
Still to do:
1. More CC0 models if wanted: more animals (Quaternius has more animated packs; tools/convert_creatures.py takes any of them).

## Roadmap after models (in order the user asked)
1. The Far Shore end goal: done in 0.27.0.
2. More universes: done in 0.27.0 (one way through each Rift, as above, rather than a map level above the universes).
3. The 4th dimension: dropped by the user (2026-12-11).
4. Multiplayer: dropped by the user (2026-12-11).

## Local tools
`tools/` holds copies of the desktop test kit: `kc.sh` (compile core), `shot.sh` + `replay.py` (render views), `GameTest.kt` and others. Restore them to `/tmp/ws` and `/tmp/ws/tools` if `/tmp` was wiped.
