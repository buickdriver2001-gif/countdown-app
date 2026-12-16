# Wanderstar upgrade work

Development branch: `wanderstar/upgrade-pass`

## Current upgrade pass

- Version target: 1.000.058.
- Added local wildlife predator/prey behavior. Wolf- and dragon-model species pursue nearby non-predators; nearby prey flee. The behavior is limited to creatures already streamed around the player, so it does not add a background simulation cost or change world seeds.
- Existing save text format is unchanged. The wildlife behavior is transient runtime state and is not written to saves.
- Moved release signing inputs out of the Gradle build file and into local Gradle properties or environment variables.
- The downloadable branch build is currently a separate Playtest APK (`.playtest` application ID). It can be installed beside the existing game and cannot overwrite its data.
- Emulator play checks are manual-only; builds do not automatically start virtual-phone play sessions.

## Signing and existing installs

The original app's signing identity is required to publish an APK that installs as an update over an existing Wanderstar installation and retains its private app data. The repository's previous signing material was committed publicly. Do not publish a replacement signed with the Android debug key as though it were an in-place update.

For a compatible release, configure these GitHub Actions secrets (and keep the matching keystore in a protected location):
- `WANDERSTAR_STORE_FILE`
- `WANDERSTAR_STORE_PASSWORD`
- `WANDERSTAR_KEY_ALIAS`
- `WANDERSTAR_KEY_PASSWORD`

The Gradle build accepts the same names as local Gradle properties or environment variables. Do not rotate the signing key without first planning a user save export/import path; changing the signing identity prevents Android from installing over the existing app.

## Full upgrade sequence

1. Stability, save compatibility, and Android performance.
2. Planetary terrain, biomes, atmosphere, and water variety.
3. Wildlife ecosystems and additional CC0 creature assets.
4. Procedural planetary points of interest and exploration rewards.
5. Space traffic, civilian encounters, and fleet events.
6. Station NPCs, missions, and economy.
7. Persistent base construction.
8. Visual/audio polish and final device testing.

## Preservation requirements

- Keep the existing deterministic galaxy and planet seeds.
- Keep the existing save parser backward-compatible; add versioned migration only when new persistent data is introduced.
- Preserve ships, inventory, credits, discoveries, universe progress, terrain edits, settings, and controls.
- Keep the game offline-capable and compatible with the current Android minimum SDK (26).
- Use CC0 assets only and record asset credits.
- Do not merge this branch into `main` until build and requested manual device checks pass.
