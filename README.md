# Jenga Mod — Fabric + NeoForge 1.21.1

Physics Jenga for Minecraft using **Sable** as the physics engine.
Each Jenga piece is a 1×3×9 stripped-log group assembled into its own Sable
sub-level, so every piece falls, tips, and collides independently.

This project builds **both loaders from one codebase** (Architectury Loom,
Yarn mappings on both sides):

| Folder | What's in it |
|---|---|
| `common/` | All gameplay code: build queue, drag, placement validation, fall detection, commands, config, screens, mixins, assets |
| `fabric/` | Fabric entry points (Fabric API events, gamerule, networking, keybind) + `fabric.mod.json` |
| `neoforge/` | NeoForge entry points (NeoForge events, gamerule, payloads, keybind) + `neoforge.mods.toml` |

Shared code never calls a loader API directly. It goes through
`platform/JengaPlatform` (config folder) and `client/JengaClientNetworking`
(client → server packets), which each loader fills in at startup.

---

## Build

```bash
./gradlew build          # Windows: gradlew.bat build
```

Output jars:

- `fabric/build/libs/jengamod-fabric-1.1.0.jar`
- `neoforge/build/libs/jengamod-neoforge-1.1.0.jar`

Use the jars **without** `-dev-shadow` or `-sources` in the name.

Test in game:

```bash
./gradlew :fabric:runClient
./gradlew :neoforge:runClient
```

Pushing to GitHub also builds both jars with `.github/workflows/build.yml`
(download them from the run's **Artifacts**).

---

## Requirements

| Dependency | Fabric | NeoForge |
|---|---|---|
| Java JDK | 21 | 21 |
| Loader | Fabric Loader ≥ 0.16 + Fabric API 0.116+ | NeoForge ≥ 21.1.219 |
| **Sable** | `sable-fabric-1.21.1` 1.2.2 | `sable-neoforge-1.21.1` 1.2.2 |

Sable must be in your `mods/` folder at runtime. The build pulls Sable from
`https://maven.ryanhcode.dev/releases` automatically. Sable's NeoForge jar
bundles Veil and Sable Companion, so nothing else is needed on NeoForge.

---

## Commands

| Command | Description |
|---|---|
| `/stack <N>` | Spawn an N-layer Jenga tower (1–999). |
| `/stack cancel` | Abort a build that's in progress. |
| `/stack status` | Check whether a build is running for you. |
| `/jenga …` | Turn-based Jenga games. |

### Grabbing a piece

Right-click a Jenga piece to grab it. While grabbed:

- Scroll the hotbar wheel to rotate the piece in 90° steps (yaw).
- Hold the Drag Distance Modifier key (default Left Ctrl) and scroll to change distance.
- Right-click again to release (or, with Lazy Drag off, let go of right-click).

### Gamerule

```
/gamerule jengaMaxLayers        ← query current value (default: 999)
/gamerule jengaMaxLayers 50     ← cap all /stack calls on this world to 50
```

### Settings

Options → **Jenga Config** opens the settings and block list. Saved to
`config/jengamod.json` on both loaders.

---

## Loader mapping (for maintenance)

| Shared method | Fabric | NeoForge |
|---|---|---|
| `JengaMod.onServerTickEnd` | `ServerTickEvents.END_SERVER_TICK` | `ServerTickEvent.Post` |
| `JengaMod.registerCommands` | `CommandRegistrationCallback` | `RegisterCommandsEvent` |
| `JengaDragHandler.onUseBlock` | `UseBlockCallback` | `PlayerInteractEvent.RightClickBlock` (cancel unless PASS) |
| `JengaDragHandler.onUseItem` | `UseItemCallback` | `PlayerInteractEvent.RightClickItem` (cancel unless PASS) |
| `JengaMod.onPlayerDisconnect` | `ServerPlayConnectionEvents.DISCONNECT` | `PlayerEvent.PlayerLoggedOutEvent` |
| packets `modifier_key`, `right_hold` | `PayloadTypeRegistry` + `ServerPlayNetworking` | `RegisterPayloadHandlersEvent` (optional, main thread) |
| `JengaModClient.onClientTickEnd` | `ClientTickEvents.END_CLIENT_TICK` | `ClientTickEvent.Post` |
| keybind | `KeyBindingHelper` | `RegisterKeyMappingsEvent` |
| `jengaMaxLayers` gamerule | `GameRuleRegistry` | `GameRules.register` |

---

## Reporting bugs & requests

Everything lives in this one repo. Bugs, crash logs, and feature requests go to the
[Issues tab](https://github.com/ToasterStudiosMods/Jenga-Mod/issues).

When reporting a bug, include:
- Minecraft version, loader (Fabric or NeoForge) and loader version
- Jenga Mod version
- Other mods installed (especially Valkyrien Skies / Sable and their versions)
- What you were doing, what you expected, and what actually happened
- The crash log if it crashed: paste it to https://mclo.gs and link it, don't dump the whole thing into the issue

"It crashed" with no log isn't actionable.

## License

ToasterStudios Mod License v1 (TSMLv1). See [LICENSE.md](LICENSE.md).
Official download: https://modrinth.com/mod/jenga-mod
