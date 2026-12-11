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
| `ultimate_modular_sci-fi_-_feb_2021.zip` (91 OBJ pieces) | Station interior (later), crashed-ship/outpost points of interest. |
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
- Multiplayer: 2 players with buddy commands (follow me, go here, do this). Ask the user first: same Wi-Fi only, or over the internet (needs a free service such as Firebase).

## Open requests from the user (2026-12-10, 22:41-22:49), work through ALL of them
1. Distant graphics glitches: the gas giant at the top right looked cut off (a hard circular dark cut through it), and planet rings glitch at a distance. Investigate the giant pass and the ring draw (depth, near/far planes, sorting).
2. Much better explosion graphics: fireball, sparks and debris, a shockwave ring, lingering smoke, and a light flash.
3. Pirates: much more health, and much more of a challenge.
4. No moving when out of fuel.
5. The blue reticle in the middle when flying: hidden outside fights since 0.15.1. Check the user is on 0.15.1 or later, and check nothing else draws a centre ring.
6. Pulsing to the station as the target: the pulse effect stayed on the whole time in the station menu. (pulseAmt only decays in fly(); fix it in every mode.)
7. Truly volumetric 3D clouds (raymarched), not textured layers.
8. (The REFUEL button when landed: the user found it and likes it. No change.)
9. Scanning always marks your ship, however far away, every scan.
10. Crystals only glow after you scan them.
11. Bolts and missiles must come out of the ship's actual cannons, not from behind the ship.
12. A CAMERA button: switch between the current chase camera and a free-look camera that doesn't recentre.
13. A bit more fuel use (not too much).
14. Leaving a stormy planet, the sun popped in suddenly. Fade it in smoothly.
15. A good death screen, GTA-style (an original "SHIP DESTROYED" / "YOU DIED" with slow motion and desaturation, then respawn).
16. The HEIGHT readout in space makes no sense. Show height only in the air. Out of the air, show the nearest world and its distance (or nothing in deep space).
Also: multiplayer first (online, Firebase); the user is setting up Firebase.

## Roadmap after models (in order the user asked)
1. The Far Shore end goal (above).
2. More universes. Today there's one universe of 256 galaxies. Add several universes, each with its own galaxies, look and name. The Far Shore is the far one, and the Rift Drive is how you cross between them. The map gets a level above "The universe" that shows the universes. Saves keep progress per universe, the way `elsewhere` does per galaxy.
3. The 4th dimension. The user's idea, not designed yet. Before building, confirm the interpretation with the user. Proposal: a hidden "fourth dimension" you shift into, with folded space where things are near that are far in 3D (shortcuts), shapes that turn inside out (tesseract-like stations and structures shown as rotating 4D projections), its own colours and sky, and a shift effect on screen.
4. Multiplayer for 2 players with buddy commands. Still need the user's answer: same Wi-Fi, or internet (with a free service such as Firebase).

## Local tools
`tools/` holds copies of the desktop test kit: `kc.sh` (compile core), `shot.sh` + `replay.py` (render views), `GameTest.kt` and others. Restore them to `/tmp/ws` and `/tmp/ws/tools` if `/tmp` was wiped.
