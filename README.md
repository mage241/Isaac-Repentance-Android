# Isaac Native — experimental Android prototype

This repository currently contains a **custom Android roguelike prototype**, not a port of the original Binding of Isaac or Repentance+. The gameplay code is independently implemented; importing original game resources changes the art that the prototype can display, but does not add the original game's engine, room logic, enemies, item logic, or scripting API.

No copyrighted game files are bundled. Players must supply files extracted from their own legally obtained copy.

## Resource import

Choose a ZIP whose root contains:

- `resources/gfx/` — required base graphics and animation files
- `resources/` — other extracted base data (stored for future loaders)
- `resources.fr/` — optional French localization resources
- `mods/<mod-folder>/...` — optional mods included in the same archive

The importer stores the supported trees privately in the app, validates paths and size limits, stages the new import, and only replaces the previous import after successful validation. A legacy `res/gfx` import remains readable.

## Current mod support

- Import a separate mod ZIP containing a top-level mod folder, or include `mods/<mod-folder>/...` in the main resource ZIP.
- View discovered mods and enable or disable them in the menu.
- Enabled mods can override graphics and `.anm2` files through `resources/gfx/`, `resources.fr/gfx/`, or `gfx/` inside the mod folder.
- If multiple enabled mods replace the same file, the later alphabetical folder name takes priority.

**Not supported:** the original Isaac Lua mod API, Lua scripts, custom gameplay code, or full XML-driven additions/replacements. Other imported resource files are retained, but the current prototype does not yet interpret all of them.

## French support

The menu and touch-action labels have English/French toggles. When French is selected, available files under `resources.fr/gfx/` are preferred over the base graphics. Full translation of gameplay messages, item descriptions, and all game data is not implemented yet.

## Prototype gameplay currently present

- Procedurally generated connected rooms and a minimap
- Four basic enemy types and a Monstro-style boss prototype
- Tears, movement, bombs, keys, coins, hearts, rocks, treasure rewards, and a small hand-coded item pool
- Landscape touch controls

This is not yet a faithful Repentance+ game. The prototype does not currently implement the original game's full room/level data, complete character/item/enemy roster, save-slot system, audio, or Lua mod compatibility.

## Build

GitHub Actions can build a debug APK when manually dispatched. Automatic builds are paused on the `save-system-build` branch while source implementation is in progress. Local build requirements: JDK 17, Android SDK 34, and Gradle 8.7.

## Headless prototype test

```sh
javac -d out $(find app/src/main/java/com/mage/isaacnative/core -name '*.java') desktop-test/DesktopTest.java
java -cp out DesktopTest <extracted resources/gfx> <screenshot folder> <seed> <ticks> god
```
