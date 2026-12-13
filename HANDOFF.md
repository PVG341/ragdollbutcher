# Ragdoll Butcher — Session Handoff Guide (NeoForge 1.21.1)

## 1. Environment & Paths
- **Active Project:** `d:\Download\mods\chill pack\RagdollButcher` (`mod_id: ragdollbutcher`, version `0.1.0`)
- **Read-Only Reference (DO NOT MODIFY):** `d:\Download\mods\chill pack\Ragdollified-main` (Forge 1.20.1 `1.2.0` source)
- **Toolchain:** Minecraft `1.21.1`, NeoForge `21.1.268` (`ModDevGradle 2.0.150`), Parchment `2024.11.17`, Java `21`, Gradle `8.10.2`
- **Build Command:**
  ```powershell
  Set-Location "d:\Download\mods\chill pack\RagdollButcher"
  .\gradlew.bat compileJava build --no-daemon --warning-mode all
  ```
  *(Note: When running Gradle from an AI agent sandbox, use `BypassSandbox: true` because Gradle wrapper accesses `C:\Users\HP\.gradle\wrapper\dists\...\gradle-8.10.2-bin.zip.lck`.)*
- **Build Output:** `d:\Download\mods\chill pack\RagdollButcher\build\libs\ragdollbutcher-0.1.0.jar`

---

## 2. Current Implementation Status (`M0` – `M9 Phase 2`)
- **M0–M4 (+ M4 Polish):** Core corpse entity (`CorpseEntity`), `LivingDropsEvent` (`LOWEST`) loot vs meat separation, relative Ragdollified part-pose save/restore across chunk/world reloads & portals, tight-reach `CorpseLootMenu`/`CorpseLootScreen`, field dressing + blood/sound FX + `CorpseHudOverlay`, auto-connecting `ModularButcherTableBlock` (`1x1`–`5x5+`) & `MeatHookBlock`, `2.0x` station multiplier with fixed minimum `+2` meat / `+1` hide + `Tallow`/`Bone` byproducts, and Hybrid Carcass Renderer (`QuadrupedCarcassModel`, `SmallCarcassModel`, 9 `64x64` textures, 3 carving stages).
- **M5:** Mouse-first `Shift+Click` (drag) & `Shift+Hold` (`12` ticks shoulder carry) + unbound `ModKeyBindings`, smooth paired-limb `DragEnd` dragging, `TowRopeItem` (`RenderType.leash()`), weight slowness (`AttributeModifier`), zero-conflict `CarriedCorpseLayer` on `PlayerModel.body`, exact corpse placement on tables/hooks.
- **M6:** Soft-compat for `AstikorCarts Redux` (`CorpseState.CART`, portal travel), `Farmer's Delight` (`ham`, `tallow` fuels, cutting board recipes), and `Jade` (`RagdollButcherJadePlugin`, `hideStaticHudWhenJadePresent`).
- **M7:** Custom `16x16` pixel-art item/block textures & models, `ButcherKnifeItem` (attributes + iron ingot repair), block loot tables, mineable tags (`axe`/`pickaxe`), `#c:tools/knives`, Survival crafting recipes, 12 vanilla `ButcherProfile` JSONs, `en_us`/`vi_vn` localizations.
- **M8:**
  - **KubeJS (`2101.7.2-build.368`):** `RagdollButcherKubeJSPlugin` (registered in `src/main/resources/kubejs.plugins.txt`), `KubeJSCompatBridge`, `RagdollButcherEvents` (`profiles`, `corpseSpawn`, `butcherStep`, `butcherComplete`, `ButcherProfileBuilder`, `disableCorpse`). Zero-allocation `hasListeners()` fast path; zero `dev/latvian` constant-pool leaks.
  - **2-Block Pit Hoist:** `RagdollifiedClientBridge.updateActiveDrag` escalates vertical lift and transitions after `10` pit ticks (`verticalDeficit > 0.65`) to whole-body `Map<RagdollPart, Vec3>` kinematic hoist before returning to `DragEnd`; `CorpseClientTargeting` extends Tow Rope reach `+2.5`.
  - **Duplicate/Ghost Ragdoll Fixes:** Server stops source ragdoll via `RagdollifiedBridge.stopRagdoll(...)` on station/cart/carry transitions; `DATA_MOB_TYPE` uses `""` sentinel before sync; `SOURCE_ADOPT_GRACE_TICKS = 20`; dual-ID deduplication (`sourceId` vs `corpseId`); async `remove()` drain guard before drop respawn; `RETIRED_RAGDOLL_IDS` 100-tick delayed-packet sweep.
  - **Empty Corpse Fast Despawn:** `emptyCorpseLifetimeTicks` (`300` ticks = `15s`) clamped via `CorpseEntity.clampEmptyFastDespawn()`.
- **M9 Phase 1 (Lightweight Hands-On Delight / Diegesis & Cinematic Interactions Compat):**
  - `CompatLoader` detects `diegesis` and `cinematic_interactions` (alongside `astikorcarts`, `farmersdelight`, `handson_delight`, `jade`, `kubejs`).
  - Added item tags: `data/farmersdelight/tags/item/tools/knives.json` (`butcher_knife`), `data/handson_delight/tags/item/dissolves.json` & `not_on_grill.json` (`tallow`).
  - Added `DiegesisCompatBridge` / `DiegesisClientHooks` and `CinematicInteractionsCompat` to detect active external station cameras/screens (`isExternalStationViewActive()`) and pause `CorpseClientInputHandler` & `CorpseHudOverlay`.
  - Added Diegesis scene layout `assets/ragdollbutcher/diegesis/scenes/butcher_table.json`.
- **M9 Phase 2 / 2.5 (Diegesis / Hands-On Delight 3D Carving Animation — Table + Ground Corpse):**
  - Added `compileOnly "maven.modrinth:pyljrXOa:${diegesis_version}"` (`Diegesis 1.0.0-beta.26+1.21.1-neoforge`) in `gradle.properties` & `build.gradle`.
  - Added `enableDiegesisButchering` & `enableDiegesisGroundButchering` (`RagdollButcherConfig`), `CorpseEntity#canBeCarvedWith` / `resolveBloodColor` / `carveFromStation` / `carveFromDiegesis`, `suppressEmptyClamp` fast-despawn guard, and `ButcherTableBlockEntity#findMountedCorpse` / `findNearestOccupiedTile`.
  - Added `ButcherTableStation` + `ButcherTableStationLogic` (server-authoritative `ACTION_CUT`, `EFFECT_CUT`, 5-tick finish auto-close) and lazy-loaded `GroundCorpseStation` + `GroundCorpseStationLogic` (Diegesis `1.0.0-beta.26+` Entity Station with `.leaveWhenHurt()`, automatically skipped via `supportsEntityStations()` when `beta.24` is installed).
  - Updated `butcher_table.json` & added `ground_corpse.json` (`player.self: "hidden"`, `[0, 0, 0]` base node offsets so `moveTo` aligns accurately) plus `ButcherTableBehavior` (floating 3D knife tracking cursor & snapping to glowing dashed `MeshShape` cut marks, chop plunge + `DiegesisParticles.DROPLET` blood splash).
  - Fixed `CorpseClientInputHandler` entity-click routing (`tryOpenButcherTableClient` / `tryOpenGroundCorpseClient`) and restored first-person hand swing for fallback carving (`beta.24` ground / Meat Hook).
  - Updated `DiegesisCompatBridge`, `DiegesisClientHooks`, `RagdollButcher#onCommonSetup`, and `ClientSetup#onClientSetup` while preserving strict classloader isolation & `beta.24` binary compatibility.

---

## 3. Package & Resource Map (`src/main/java/com/ragdollbutcher/`)
- `entity/`: `CorpseEntity`, `CorpseMovementManager`, `CorpseState`
- `block/` & `block/entity/`: `ModularButcherTableBlock`, `MeatHookBlock`, `ButcherTableCluster`, `CorpseStationHelper`, BEs
- `integration/ragdollified/`: `RagdollifiedBridge` (server/common boundary against `ragdollified:k5ZIe6El` `1.1.1-RELEASE`)
- `client/`: `RagdollifiedClientBridge`, `CorpseClientInputHandler`, `CorpseClientTargeting`, `ModKeyBindings`, `hud/CorpseHudOverlay`, `render/*`, `screen/CorpseLootScreen`
- `compat/`: `CompatLoader`, `astikorcarts/*`, `jade/*`, `kubejs/*`, `diegesis/*`, `cinematic/*`
- `data/`, `config/`, `event/`, `item/`, `menu/`, `network/`, `registry/`

---

## 4. Next Steps for M9 Phase 3 (Next Session)
1. **In-Game Testing of M8 + M9 Phase 1–2:**
   - Test placing corpses onto `ModularButcherTableBlock` (`1x1`, `2x1`, `3x3`, `5x5`), reloading worlds, carrying/dropping, and underwater kills to verify ghost ragdolls are gone.
   - Test right-clicking a mounted corpse on a Modular Butcher Table with a knife when `diegesis` / `handson_delight` is installed: verify Diegesis camera focus, dashed cut marks, knife/hand slash animation, `2x` station drops + blood droplets, and 5-tick auto-exit on completion (while sneaking mounts/dismounts and empty hand opens loot GUI).
   - Test dragging/towing corpses out of 2-block pits, `15s` empty-corpse despawn, KubeJS `server_scripts`, Hands-On Delight Cutting Board with `Butcher Knife` + `Tallow`, and non-overlapping HUD/inputs when using Diegesis/Cinematic Interactions blocks.
2. **Deep Cinematic Interactions Integration (Animations & Add-on API):**
   - Source repo: `https://github.com/neoldev/CinematicInteractions` (specifically `examples/addon-template` for NeoForge 1.21.1). `CinematicInteractions` is on CurseForge (`modId = "cinematic_interactions"`).
   - Drop its NeoForge `1.21.1` JAR into `libs/` (`compileOnly fileTree(dir: 'libs', include: ['*.jar'])`), check exact package/registration classes with `javap`, and wire `CorpseLootScreen` / `ModularButcherTableBlock` + optional carving hand/camera sequences.

---

## 5. Critical Invariants (Do Not Break)
- **Classloader Isolation:** Never import optional-mod classes (`dev.latvian.*`, `com.pockyl.diegesis.*`, `snownee.jade.*`, `cinematic_interactions`) inside core classes (`CorpseEntity`, `CorpseDeathHandler`, `ButcherProfileManager`, `CompatLoader`, `CorpseClientInputHandler`, `CorpseHudOverlay`). Verify with `javap -v`.
- **Fresh Player Animations Safe:** Never add player animation mixins; `CarriedCorpseLayer` attaches strictly to `PlayerModel.body`.
- **Ragdollified 1.21.1 API (`1.1.1-RELEASE`):** No `park`/`unpark`/`applyRestingPose`/`worldPose` yet on 1.21.1; static states (`TABLE`, `HOOK`, `CART`, `CARRIED`) remove the physics body and render statically for 0% solver cost.
- **KubeJS Plugin Discovery:** KubeJS `2101` discovers plugins via JAR-root `kubejs.plugins.txt` (`implements KubeJSPlugin`), NOT `META-INF/services`.
