# Isaac Native

Native Android (Java, no WebView, no WASM) roguelike engine that loads the graphics from YOUR OWN extracted copy of
The Binding of Isaac: Repentance. Personal testing only. No game files are included: you import your zip
(the one containing `resources/gfx`) and it is copied into the app's private storage.

## What is in it
- Floors of 7-10 connected rooms (random layout), minimap, doors that lock while enemies are alive
- Enemies: Fly, Gaper, Pooter, Clotty; boss: Monstro (jumps, shockwave, spit); 3+ floors with scaling (Basement, Cellar, Caves...)
- Rocks (destroyed by bombs), bombs, keys (the gold treasure-room door needs one: you start with 1), coins, hearts
- Treasure room + boss reward pedestals with 13 items (stat ups, triple shot, HP ups, Yum Heart active item)
- Death screen, tap to retry
- No sound/music (not available in the extraction)

## Save files\n- Three independent save slots, each with persistent profile data and a resumable in-progress run.\n- Runs are saved when the app is paused or the player returns to the title screen; Continue restores the saved room, floor, player, enemies, pickups, and run state.\n- Save files use this port's own format in app-private storage and are not compatible with the original PC game's `.dat` files.\n\n## Controls (landscape)
- Left half of the screen: move stick. Right half: shoot stick (4 directions, like the original)
- BOMB and ITEM buttons in the lower middle. Tap anywhere after dying to restart.

## Build
GitHub: push this folder, Actions -> "Build debug APK" -> download artifact `isaac-native-debug-apk`.
Local: Android Studio, or `gradle :app:assembleDebug` (JDK 17 + Android SDK 34).

## Headless test (what produced the screenshots)
    javac -d out $(find app/src/main/java/com/mage/isaacnative/core -name '*.java') desktop-test/DesktopTest.java
    java -cp out DesktopTest <extracted resources/gfx> <screenshot folder> <seed> <ticks> god
A bot plays the real game core; "god" makes it invulnerable so it can test every room, door, item and boss.

## Notes
- `character_001_isaac.png` in the extraction (256x1024) does not match the anm2; `character_001b_isaac.png` is used (see `Game.PLAYER_SHEET`).
- The Android layer (Activity, SurfaceView, zip import, touch) has only been type-checked, never run on a device. Errors are shown on screen.
