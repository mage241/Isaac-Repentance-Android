# Isaac Native — experimental Android prototype

This repository currently contains a **custom Android roguelike prototype**, not a port of the original Binding of Isaac or Repentance+. The gameplay code is independently implemented; importing original game resources changes the art that the prototype can display, but does not add the original game's engine, room logic, enemies, item logic, or scripting API.

No copyrighted game files are bundled. Players must supply files extracted from their own legally obtained copy.

## Resource import

Choose a ZIP whose root contains:

- `resources/gfx/` — shared Rebirth/base graphics and animation files
- `resources-dlc3/gfx/` — Repentance DLC graphics and animations
- `resources-dlc4/gfx/` — Repentance+ graphics and animations (takes priority over DLC3 and base files)
- `resources/`, `resources-dlc3/`, `resources-dlc4/` — the corresponding extracted data trees
- `resources.fr/`, `resources-dlc3.fr/`, `resources-dlc4.fr/` — optional French resource overlays
- `mods/<mod-folder>/...` — optional mods included in the same archive

The importer stores these trees privately in the app, validates paths and size limits, stages the new import, and only replaces the previous import after successful validation. Graphics/data lookup now follows DLC4 → DLC3 → base precedence, with French overlays and mod overrides. A legacy `res/gfx` import remains readable. The uncompressed import safety ceiling is 3 GiB.

## Current mod support

- Import a separate mod ZIP containing a top-level mod folder, or include `mods/<mod-folder>/...` in the main resource ZIP.
- View discovered mods and enable or disable them in the menu.
- Enabled mods can override graphics and `.anm2` files through `resources/gfx/`, `resources.fr/gfx/`, or `gfx/` inside the mod folder.
- If multiple enabled mods replace the same file, the later alphabetical folder name takes priority.

**Not supported:** the original Isaac Lua mod API, Lua scripts, custom gameplay code, or full XML-driven additions/replacements. Other imported resource files are retained, but the current prototype does not yet interpret all of them.

## Custom character mods (experimental)

Enabled mods can provide a selectable character with a `character.xml` file at the root of the mod folder. The character animation must be stored under that mod's `resources/gfx/` directory and use the player animation names expected by this prototype.

Example mod layout:

```text
MyKnightMod/
  character.xml
  resources/
    gfx/
      characters/
        custom/
          knight.anm2
          knight.png
```

Example `character.xml`:

```xml
<character
    name="Knight"
    animation="characters/custom/knight.anm2"
    sheet="characters/custom/knight.png"
    maxHp="6"
    bombs="1"
    keys="1"
    coins="0"
    damage="3.5"
    speed="2.8"
    tearDelay="10"
    tearSpeed="6"
/>
```

After importing and enabling the mod, choose the character from the main menu. The `.anm2` must provide `WalkDown`, `WalkLeft`, `WalkUp`, `WalkRight`, `HeadDown`, `HeadLeft`, `HeadUp`, `HeadRight`, and `Death` animations compatible with this prototype's split body/head player renderer. Stats are bounded to safe ranges when loaded.

This is an initial data-driven custom-character format for this prototype. It does not yet support custom Lua behaviour, custom starting collectible pools, unlock conditions, trinkets, or the original Repentance character API. The sample above is a format example, not a finished character asset pack.

## French support

The menu and touch-action labels have English/French toggles. When French is selected, available files under `resources.fr/gfx/` are preferred over the base graphics. Full translation of gameplay messages, item descriptions, and all game data is not implemented yet.

## Prototype gameplay currently present

- Procedurally generated connected rooms and a minimap
- Four basic enemy types and a Monstro-style boss prototype
- Tears, movement, bombs, keys, coins, hearts, rocks, treasure rewards, and a small hand-coded item pool
- Landscape touch controls

Original `.stb` room pools are now selected across the main Basement, Caves, Depths, Womb, Cathedral, Sheol, Chest, Dark Room, Corpse and Home progression. This remains partial: the current renderer only accepts standard 15x9 default rooms and maps a small subset of original spawn entities. The ten main progression chapters now select their matching imported backdrop images; several later chapters reuse a nearby rock sheet where no dedicated sheet is currently wired. Floor topology, room geometry and boss logic are still prototype implementations. Audio playback is wired through the shared Android GameAudio service. The app reads player-imported resources/sounds.xml and resources/music.xml catalogs when available, loads extracted WAV/OGG/MP3 files from its private resources/sfx and resources/music folders, and routes title, stage, boss, death, UI, combat, pickup, door and explosion events. Music/SFX volume controls are connected live to the Options screen. The project repository does not bundle proprietary game audio; the player imports legally obtained extracted assets. FSB soundbanks are not decoded by the Android player and must be extracted to supported WAV/OGG files first. **Audio event/track matching is still experimental and must not be treated as verified against a player's Repentance+ catalog.**

## Build

GitHub Actions can build a debug APK when manually dispatched. Automatic builds are paused on the `save-system-build` branch while source implementation is in progress. Local build requirements: JDK 17, Android SDK 34, and Gradle 8.7.

## Headless prototype test

```sh
javac -d out $(find app/src/main/java/com/mage/isaacnative/core -name '*.java') desktop-test/DesktopTest.java
java -cp out DesktopTest <extracted resources/gfx> <screenshot folder> <seed> <ticks> god
```


### Collectible tear behaviours (December 2026)

The supported pedestal pool now includes additional effects for Spoon Bender, My Reflection, The Virus, Heart, Raw Liver, Skeleton Key, A Dollar, Boom, Dessert, Rotten Meat, Wooden Spoon, The Belt, Magneto and A Quarter, alongside the previously supported items:
- Spoon Bender (ID 3): player tears steer toward the nearest visible living enemy within a limited acquisition radius.
- My Reflection (ID 5): player tears curve back toward Isaac near the end of their normal flight and disappear when they return close to him.

These effects are applied only while the corresponding collectible is owned. They are native approximations using the prototype's tear simulation; they do not reproduce the original engine's exact tear flags, collision rules, or animation timing.

The simple stat/resource effects include permanent health increases, resource grants (keys, coins and bombs), speed increases, poison contact damage, and attraction of nearby pickups toward the player. These are native approximations and do not yet reproduce all original item interactions or item-pool rules.

### Enemy AI expansion (December 2026)

The stage-room spawn mapper now uses the original entity IDs and variants from the imported `entities2.xml`: Frowning Gaper (10.0), Gaper (10.1), Gusher (11.0), Pacer (11.1), Horf (12.0), Fly (13.0), Pooter (14.0), Clotty (15.0), Maggot (21.0), Charger (23.0) and Hopper (29.0). This corrects the former ID 11 -> Clotty mismatch (Clotty is ID 15).

New native behaviours use the matching imported ANM2 resources: Gusher pursues with directional walk animations; Horf periodically aims and fires; Hopper performs timed hops toward Isaac; Maggot crawls with directional movement animations; Charger winds up and dashes toward the player. These are first-pass approximations of the original behaviours, not frame-perfect reproductions. Other variants and enemy IDs that are not implemented are skipped rather than being rendered with an unrelated enemy sprite.
