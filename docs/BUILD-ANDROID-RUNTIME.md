# Build an Android runtime ZIP

The Android app does **not** contain the game or build the WebAssembly port on-device. Build a shipping distribution on your PC from your own legally obtained game copy, then package that distribution for import into the app.

## 1. Build the upstream distribution

In your local clone of [the-browsing-of-isaac](https://github.com/mage241/the-browsing-of-isaac), follow its `docs/DEVELOPING.md` requirements and full build pipeline. The final shipping steps are:

```sh
python scripts/recomp/assets/bundle.py build <your-game-folder> .scratch/game-bundle --strict
python scripts/recomp/lift/build_boot.py --web --fast --jobs 3
python scripts/recomp/assets/ship.py build
python scripts/recomp/assets/ship.py check .scratch/game-dist
```

The earlier preparation, Ghidra export, census, and lift steps in the upstream guide are prerequisites; these four commands alone do not create a game build from scratch.

## 2. Package the distribution

From this Android repository, run PowerShell:

```powershell
.\tools\package-runtime.ps1 -DistPath "C:\path\to\the-browsing-of-isaac\.scratch\game-dist"
```

By default this writes `isaac-android-runtime.zip` next to the `.scratch` folder. You can choose another destination:

```powershell
.\tools\package-runtime.ps1 -DistPath "C:\path\to\game-dist" -OutputPath "C:\Builds\isaac-android-runtime.zip"
```

The script checks the Android entry files, `dist.json`, the `instance/` directory, and every path in `instance_index.json`. It stores the distribution contents at the ZIP root, which is the layout expected by the Android importer.

## 3. Import on Android

Transfer the ZIP to your phone, open Isaac Android, choose **IMPORT BUILT GAME RUNTIME (.ZIP)**, and select it. The importer checks the required files before enabling **PLAY REPENTANCE+**.

## Important limitations

- This packages an existing PC-built WebAssembly distribution; it does not perform the large Ghidra/recompilation build.
- A successful ZIP import proves only that the expected files are present. It does not prove that Android WebView supports every required feature or that the game boots.
- The ZIP contains proprietary game-derived data. Keep it private and do not commit it to GitHub or distribute it.
- Mod-folder integration is a separate unfinished task. This packaging step does not add full mod support to the Android launcher.
