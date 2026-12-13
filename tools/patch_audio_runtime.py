from pathlib import Path

ROOT = Path("app/src/main/java/com/mage/isaacnative")

def once(text, old, new, label):
    if old not in text:
        raise SystemExit("Audio integration anchor missing: " + label)
    return text.replace(old, new, 1)

p = ROOT / "MenuView.java"
s = p.read_text()
s = once(s, """        String status();
    }""", """        String status();
        void playUiSound(String event);
        void setAudioVolumes(int music, int sfx);
    }""", "MenuView.Host callbacks")
s = once(s, """            outgoing = stack.peekLast();
            stack.addLast(s);""", """            host.playUiSound("ui_confirm");
            outgoing = stack.peekLast();
            stack.addLast(s);""", "screen confirm")
s = once(s, """            if (stack.size() > 1) {
                outgoing = stack.peekLast();""", """            if (stack.size() > 1) {
                host.playUiSound("ui_back");
                outgoing = stack.peekLast();""", "screen back")
s = once(s, """        @Override void touch(float x, float y) {
            if (cont.hit(x, y)) { if (current != null) host.startRun(settings.lastSlot, false); }
            else if (newRun.hit(x, y)) host.startRun(settings.lastSlot, true);""", """        @Override void touch(float x, float y) {
            if (cont.hit(x, y)) { if (current != null) { host.playUiSound("ui_confirm"); host.startRun(settings.lastSlot, false); } }
            else if (newRun.hit(x, y)) { host.playUiSound("ui_confirm"); host.startRun(settings.lastSlot, true); }""", "title confirm")
s = once(s, """            else if (online.hit(x, y)) {
                notice = "ONLINE IS NOT AVAILABLE IN THIS BUILD";""", """            else if (online.hit(x, y)) {
                host.playUiSound("ui_select");
                notice = "ONLINE IS NOT AVAILABLE IN THIS BUILD";""", "online select")
s = once(s, """            else if (challenges.hit(x, y)) {
                notice = "CHALLENGES ARE NOT AVAILABLE YET";""", """            else if (challenges.hit(x, y)) {
                host.playUiSound("ui_select");
                notice = "CHALLENGES ARE NOT AVAILABLE YET";""", "challenge select")
s = once(s, """                    if (newRun) {
                        if (slots[i] != null && overConfirm != i) { overConfirm = i; return; }
                        host.startRun(i, true);
                    } else if (slots[i] != null) {
                        host.startRun(i, false);
                    }""", """                    if (newRun) {
                        if (slots[i] != null && overConfirm != i) { overConfirm = i; host.playUiSound("ui_select"); return; }
                        host.playUiSound("ui_confirm");
                        host.startRun(i, true);
                    } else if (slots[i] != null) {
                        host.playUiSound("ui_confirm");
                        host.startRun(i, false);
                    }""", "slot confirm")
legacy_volume_anchor = """                if (r.minus.hit(x, y)) { r.chg.c(-1); save.saveSettings(settings); delSure = eraseSure = false; return; }
                if (r.plus.hit(x, y)) { r.chg.c(1); save.saveSettings(settings); delSure = eraseSure = false; return; }"""
if legacy_volume_anchor in s:
    s = once(s, legacy_volume_anchor, """                if (r.minus.hit(x, y)) { r.chg.c(-1); save.saveSettings(settings); host.setAudioVolumes(settings.musicVol, settings.sfxVol); host.playUiSound("ui_select"); delSure = eraseSure = false; return; }
                if (r.plus.hit(x, y)) { r.chg.c(1); save.saveSettings(settings); host.setAudioVolumes(settings.musicVol, settings.sfxVol); host.playUiSound("ui_select"); delSure = eraseSure = false; return; }""", "legacy live volume changes")
elif "private void changeVolume(boolean music, int delta)" in s and "host.setAudioVolumes(settings.musicVol, settings.sfxVol);" in s:
    # The original-asset options screen already applies audio volume changes directly.
    pass
else:
    raise SystemExit("Audio integration anchor missing: no recognized live volume handler")
p.write_text(s)

p = ROOT / "MainActivity.java"
s = p.read_text()
s = once(s, """    private GameView game;
    private ImportGateView importGate;""", """    private GameView game;
    private GameAudio audio;
    private ImportGateView importGate;""", "app audio field")
s = once(s, """        settings = save.loadSettings();     // options may have changed
        progress = save.loadProgress(settings.lastSlot);
        menu = new MenuView(this, this, save, settings, progress);""", """        settings = save.loadSettings();     // options may have changed
        progress = save.loadProgress(settings.lastSlot);
        ensureAudio();
        audio.setVolumes(settings.musicVol, settings.sfxVol);
        audio.setPaused(false);
        audio.playMenuMusic();
        menu = new MenuView(this, this, save, settings, progress);""", "menu music")
s = once(s, """    @Override public String status() { return status; }
    @Override public int sfxCount()""", """    @Override public String status() { return status; }
    @Override public void playUiSound(String event) { if (audio != null) audio.play(event); }
    @Override public void setAudioVolumes(int music, int sfx) { if (audio != null) audio.setVolumes(music, sfx); }
    @Override public int sfxCount()""", "audio host callbacks")
s = once(s, """    @Override public void deleteFiles() {
        AssetStore.clear(this);
        status = "FILES DELETED";
    }""", """    @Override public void deleteFiles() {
        AssetStore.clear(this);
        if (audio != null) { audio.release(); audio = null; }
        status = "FILES DELETED";
    }""", "audio release on file deletion")
s = once(s, """    @Override public void startRun(int slotIndex, boolean fresh) {
        runOnUiThread(() -> {
            try {
                AssetStore store = new AssetStore(this);""", """    private void ensureAudio() {
        if (audio == null || audio.isReleased()) audio = new GameAudio(this);
    }

    @Override public void startRun(int slotIndex, boolean fresh) {
        runOnUiThread(() -> {
            try {
                ensureAudio();
                audio.setVolumes(settings.musicVol, settings.sfxVol);
                audio.setPaused(false);
                AssetStore store = new AssetStore(this);""", "shared game audio")
s = once(s, """                game = new GameView(this, g, store, save, settings, progress, slot, this::showMenu);""", """                game = new GameView(this, g, store, save, settings, progress, slot, audio, this::showMenu);""", "shared GameView instance")
s = once(s, """    protected void onPause() {
        if (inGame && game != null) game.onAppBackgrounded();
        super.onPause();
    }""", """    protected void onPause() {
        if (inGame && game != null) game.onAppBackgrounded();
        if (audio != null) audio.setPaused(true);
        super.onPause();
    }""", "pause audio on background")
s = once(s, """    protected void onResume() {
        super.onResume();
        if (inGame && game != null) game.onAppForegrounded();
    }""", """    protected void onResume() {
        super.onResume();
        if (inGame && game != null) {
            game.onAppForegrounded();
            if (audio != null) audio.setPaused(game.isPaused());
        } else if (audio != null) {
            audio.setPaused(false);
            if (menu != null) audio.playMenuMusic();
        }
    }

    @Override protected void onDestroy() {
        if (audio != null) { audio.release(); audio = null; }
        super.onDestroy();
    }""", "resume and release audio")
p.write_text(s)

p = ROOT / "GameView.java"
s = p.read_text()
s = once(s, """    public GameView(Context c, Game game, AssetStore store, SaveManager save, SaveManager.Settings settings,
                    SaveManager.Progress progress, SaveManager.Slot slot, Runnable onQuit) {""", """    public GameView(Context c, Game game, AssetStore store, SaveManager save, SaveManager.Settings settings,
                    SaveManager.Progress progress, SaveManager.Slot slot, GameAudio sharedAudio, Runnable onQuit) {""", "shared audio constructor")
s = once(s, """        this.gfx = new AndroidGfx(store);
        this.audio = new GameAudio(c);""", """        this.gfx = new AndroidGfx(store);
        this.audio = sharedAudio == null ? new GameAudio(c) : sharedAudio;""", "shared audio assignment")
s = once(s, """    public void togglePause() {
        paused = !paused;
        if (paused) { movePtr = aimPtr = btnPtr1 = btnPtr2 = -1; moveX = moveY = aimX = aimY = 0; }
    }""", """    public void togglePause() {
        paused = !paused;
        if (audio != null) { audio.setPaused(paused); audio.play("ui_select"); }
        if (paused) { movePtr = aimPtr = btnPtr1 = btnPtr2 = -1; moveX = moveY = aimX = aimY = 0; }
    }

    public boolean isPaused() { return paused; }""", "pause audio")
s = once(s, """            backgrounded = true;
            paused = true;
            checkpointRequested = true;""", """            backgrounded = true;
            paused = true;
            if (audio != null) audio.setPaused(true);
            checkpointRequested = true;""", "background pause")
s = once(s, """            backgrounded = false;
            paused = wasPausedBeforeBackground;
        }""", """            backgrounded = false;
            paused = wasPausedBeforeBackground;
            if (audio != null) audio.setPaused(paused);
        }""", "foreground resume")
s = once(s, """                if (resumeBtn.contains(x, y)) paused = false;
                else if (quitBtn.contains(x, y)) quitRequested = true;""", """                if (resumeBtn.contains(x, y)) { paused = false; if (audio != null) { audio.setPaused(false); audio.play("ui_confirm"); } }
                else if (quitBtn.contains(x, y)) { if (audio != null) audio.play("ui_confirm"); quitRequested = true; }""", "pause overlay buttons")
s = once(s, """                if (game.dead) { game.tapPressed = true; break; }""", """                if (game.dead) { if (audio != null) audio.play("ui_confirm"); game.tapPressed = true; break; }""", "death retry")
s = once(s, """        if (audio != null) audio.release();
        if (sceneBitmap != null)""", """        // MainActivity owns the shared audio manager; view changes must not cut music.
        if (sceneBitmap != null)""", "shared manager lifecycle")
s = once(s, """                        for (String event : game.drainAudioEvents()) audio.play(event);
                        audio.updateMusic(game.floorNo, game.bossActive());""", """                        for (String event : game.drainAudioEvents()) audio.play(event);
                        if (game.dead) audio.playDeathMusic();
                        else audio.updateMusic(game.floorNo, game.bossActive());""", "death and floor music")
s = once(s, "import com.mage.isaacnative.core.Game;\n",
         "import com.mage.isaacnative.core.Game;\nimport com.mage.isaacnative.core.Anm2;\nimport com.mage.isaacnative.core.Anm2Instance;\n",
         "original pause menu animation imports")
s = once(s, "    private final AndroidGfx gfx;\n",
         """    private final AndroidGfx gfx;
    private final AssetStore assets;
    private Anm2Instance pauseArt, pauseCursor;
    private Anm2Instance optionsBackground, optionsPaperTop, optionsPaperMiddle, optionsPaperBottom;
    private Anm2Instance optionsMusicRow, optionsSfxRow;
    private boolean pauseOverlayVisible, pauseOpening, pauseClosing, pauseQuitAfterClose, pauseOptions;
    private boolean pauseAssetsLoaded, pauseOptionsAssetsLoaded;
    private int pauseSelection;
    private long pauseAnimLastNs = System.nanoTime();
    private float pauseMenuScale = 1f, pauseMenuOx, pauseMenuOy;
""", "original pause menu state")
s = once(s, "    private final RectF pauseBtn = new RectF(), resumeBtn = new RectF(), quitBtn = new RectF();",
         "    private final RectF pauseBtn = new RectF(), mapBtn = new RectF(), resumeBtn = new RectF(), optionsBtn = new RectF(), quitBtn = new RectF();",
         "pause menu hit targets")
s = once(s, "        this.gfx = new AndroidGfx(store);\n        this.audio = sharedAudio == null ? new GameAudio(c) : sharedAudio;",
         "        this.gfx = new AndroidGfx(store);\n        this.assets = store;\n        this.audio = sharedAudio == null ? new GameAudio(c) : sharedAudio;",
         "pause asset store")
s = once(s, "        this.audio = sharedAudio == null ? new GameAudio(c) : sharedAudio;\n",
         """        this.audio = sharedAudio == null ? new GameAudio(c) : sharedAudio;
        try {
            Anm2 pauseAnm = assets.anm2("ui/pausescreen.anm2");
            pauseArt = new Anm2Instance(pauseAnm);
            pauseArt.play("Idle", true);
            pauseCursor = new Anm2Instance(pauseAnm);
            pauseCursor.play("Cursor", true);

            Anm2 optionsAnm = assets.anm2("ui/main menu/optionsmenu.anm2");
            optionsBackground = new Anm2Instance(optionsAnm);
            optionsBackground.play("Background", true);
            optionsPaperTop = new Anm2Instance(optionsAnm);
            optionsPaperTop.play("PaperTop", true);
            optionsPaperMiddle = new Anm2Instance(optionsAnm);
            optionsPaperMiddle.play("PaperMiddle", true);
            optionsPaperBottom = new Anm2Instance(optionsAnm);
            optionsPaperBottom.play("PaperBottom", true);
            optionsMusicRow = new Anm2Instance(optionsAnm);
            optionsMusicRow.play("Music", true);
            optionsSfxRow = new Anm2Instance(optionsAnm);
            optionsSfxRow.play("SFX", true);
            pauseAssetsLoaded = pauseArt.has("Appear") && pauseArt.has("Dissapear") && pauseCursor.has("Cursor");
            pauseOptionsAssetsLoaded = optionsBackground.has("Background")
                && optionsPaperTop.has("PaperTop") && optionsPaperMiddle.has("PaperMiddle")
                && optionsPaperBottom.has("PaperBottom")
                && optionsMusicRow.has("Music") && optionsSfxRow.has("SFX");
        } catch (Exception ignored) {
            pauseAssetsLoaded = false;
            pauseOptionsAssetsLoaded = false;
        }
""", "load original pause and options animations")
s = once(s, """    public void togglePause() {
        paused = !paused;
        if (audio != null) { audio.setPaused(paused); audio.play("ui_select"); }
        if (paused) { movePtr = aimPtr = btnPtr1 = btnPtr2 = -1; moveX = moveY = aimX = aimY = 0; }
    }""",
"""    public void togglePause() {
        if (!paused) {
            paused = true;
            game.mapExpanded = false;
            pauseOverlayVisible = true;
            pauseOptions = false;
            pauseOpening = true;
            pauseClosing = false;
            pauseQuitAfterClose = false;
            pauseSelection = 0;
            if (pauseArt != null) pauseArt.play("Appear", false);
            if (pauseCursor != null) pauseCursor.setFrame(0);
            pauseAnimLastNs = System.nanoTime();
            if (audio != null) { audio.setPaused(true); audio.play("ui_select"); }
            movePtr = aimPtr = btnPtr1 = btnPtr2 = -1;
            moveX = moveY = aimX = aimY = 0;
        } else if (pauseOverlayVisible && !pauseClosing) {
            closePause(false);
        }
    }

    private void closePause(boolean quit) {
        if (pauseClosing) return;
        pauseOptions = false;
        pauseOpening = false;
        pauseQuitAfterClose = quit;
        if (pauseAssetsLoaded && pauseArt != null) {
            pauseArt.play("Dissapear", false);
            pauseClosing = true;
            pauseOverlayVisible = true;
            pauseAnimLastNs = System.nanoTime();
        } else {
            pauseClosing = false;
            pauseOverlayVisible = false;
            paused = false;
            if (audio != null) audio.setPaused(false);
            if (quit) quitRequested = true;
        }
    }

    private void changePauseVolume(boolean music, int delta) {
        if (music) settings.musicVol = Math.max(0, Math.min(10, settings.musicVol + delta));
        else settings.sfxVol = Math.max(0, Math.min(10, settings.sfxVol + delta));
        save.saveSettings(settings);
        if (audio != null) {
            audio.setVolumes(settings.musicVol, settings.sfxVol);
            audio.play("ui_select");
        }
    }

    private float updatePauseAnimations() {
        long now = System.nanoTime();
        float frames = pauseAnimLastNs == 0 ? 0f : Math.max(0f, Math.min(3f, (now - pauseAnimLastNs) / 33333333f));
        pauseAnimLastNs = now;
        if (pauseOptions) {
            if (optionsBackground != null) optionsBackground.update(frames);
        } else if (pauseOverlayVisible && pauseArt != null) {
            pauseArt.update(frames);
            if (pauseOpening && pauseArt.finished) {
                pauseArt.play("Idle", true);
                pauseOpening = false;
            } else if (pauseClosing && pauseArt.finished) {
                pauseClosing = false;
                pauseOverlayVisible = false;
                paused = false;
                if (audio != null) audio.setPaused(false);
                if (pauseQuitAfterClose) quitRequested = true;
            }
        }
        return frames;
    }""", "animated pause open and close")
s = once(s, """            backgrounded = true;
            paused = true;
            if (audio != null) audio.setPaused(true);
            checkpointRequested = true;""",
"""            backgrounded = true;
            paused = true;
            game.mapExpanded = false;
            pauseOverlayVisible = true;
            pauseOptions = false;
            pauseOpening = false;
            pauseClosing = false;
            if (pauseArt != null) pauseArt.play("Idle", true);
            if (audio != null) audio.setPaused(true);
            checkpointRequested = true;""", "pause screen on app background")
s = once(s, """            backgrounded = false;
            paused = wasPausedBeforeBackground;
            if (audio != null) audio.setPaused(paused);""",
"""            backgrounded = false;
            if (wasPausedBeforeBackground) {
                paused = true;
                pauseOverlayVisible = true;
                pauseOptions = false;
                pauseClosing = false;
                if (pauseArt != null) pauseArt.play("Idle", true);
                if (audio != null) audio.setPaused(true);
            } else {
                closePause(false);
            }""", "pause screen on app foreground")
s = once(s, """    private void layoutPause() {
        int w = getWidth(), h = getHeight();
        float m = 10f * density, sz = 44f * density;
        pauseBtn.set(w - m - sz, m, w - m, m + sz);
        float bw = 240f * density, bh = 52f * density;
        resumeBtn.set((w - bw) / 2f, h / 2f - 62f * density, (w + bw) / 2f, h / 2f - 62f * density + bh);
        quitBtn.set((w - bw) / 2f, h / 2f + 10f * density, (w + bw) / 2f, h / 2f + 10f * density + bh);
    }""",
"""    private void layoutPause() {
        int w = getWidth(), h = getHeight();
        float gameScale = Math.min(w / (float) Game.ROOM_W, h / (float) Game.ROOM_H);
        if (gameScale <= 0f) gameScale = 1f;
        float gameOx = (w - Game.ROOM_W * gameScale) / 2f;
        float gameOy = (h - Game.ROOM_H * gameScale) / 2f;
        // Keep the Android pause control clear of the original minimap.
        pauseBtn.set(gameOx + (Game.ROOM_W - 118f) * gameScale, gameOy + 10f * gameScale,
                     gameOx + (Game.ROOM_W - 74f) * gameScale, gameOy + 54f * gameScale);
        mapBtn.set(gameOx + (Game.ROOM_W - 74f) * gameScale, gameOy + 8f * gameScale,
                   gameOx + Game.ROOM_W * gameScale, gameOy + 86f * gameScale);
        pauseMenuScale = Math.min(w / 480f, h / 270f);
        if (pauseMenuScale <= 0f) pauseMenuScale = 1f;
        pauseMenuOx = (w - 480f * pauseMenuScale) / 2f;
        pauseMenuOy = (h - 270f * pauseMenuScale) / 2f;
        resumeBtn.set(pauseMenuOx + 180f * pauseMenuScale, pauseMenuOy + 157f * pauseMenuScale,
                      pauseMenuOx + 334f * pauseMenuScale, pauseMenuOy + 188f * pauseMenuScale);
        optionsBtn.set(pauseMenuOx + 180f * pauseMenuScale, pauseMenuOy + 188f * pauseMenuScale,
                       pauseMenuOx + 334f * pauseMenuScale, pauseMenuOy + 216f * pauseMenuScale);
        quitBtn.set(pauseMenuOx + 180f * pauseMenuScale, pauseMenuOy + 216f * pauseMenuScale,
                    pauseMenuOx + 334f * pauseMenuScale, pauseMenuOy + 246f * pauseMenuScale);
    }""", "pause menu virtual layout")
s = once(s, """        if (paused) {
            if (action == MotionEvent.ACTION_UP) {
                float x = e.getX(), y = e.getY();
                if (resumeBtn.contains(x, y)) { paused = false; if (audio != null) { audio.setPaused(false); audio.play("ui_confirm"); } }
                else if (quitBtn.contains(x, y)) { if (audio != null) audio.play("ui_confirm"); quitRequested = true; }
            }
            return true;
        }""",
"""        if (paused || pauseOverlayVisible) {
            if (pauseClosing) return true;
            if (action == MotionEvent.ACTION_UP) {
                float x = e.getX(), y = e.getY();
                float vx = (x - pauseMenuOx) / pauseMenuScale;
                float vy = (y - pauseMenuOy) / pauseMenuScale;
                if (pauseOptions) {
                    if (vx >= 184 && vx <= 322 && vy >= 78 && vy <= 105) {
                        changePauseVolume(true, vx < 275 ? -1 : 1);
                    } else if (vx >= 184 && vx <= 322 && vy >= 110 && vy <= 137) {
                        changePauseVolume(false, vx < 275 ? -1 : 1);
                    } else if (vy >= 218) {
                        pauseOptions = false;
                        pauseOpening = true;
                        if (pauseArt != null) pauseArt.play("Appear", false);
                        pauseAnimLastNs = System.nanoTime();
                        if (audio != null) audio.play("ui_back");
                    }
                } else if (resumeBtn.contains(x, y)) {
                    pauseSelection = 0;
                    closePause(false);
                } else if (optionsBtn.contains(x, y)) {
                    pauseSelection = 1;
                    pauseOptions = true;
                    if (audio != null) audio.play("ui_confirm");
                } else if (quitBtn.contains(x, y)) {
                    pauseSelection = 2;
                    closePause(true);
                }
            }
            return true;
        }
        if (game.mapExpanded) {
            if (action == MotionEvent.ACTION_UP) {
                boolean pauseTap = pauseBtn.contains(e.getX(), e.getY());
                game.mapExpanded = false;
                if (audio != null) audio.play("ui_back");
                if (pauseTap) togglePause();
            }
            return true;
        }
        if (action == MotionEvent.ACTION_UP && mapBtn.contains(e.getX(), e.getY())) {
            game.mapExpanded = true;
            if (audio != null) audio.play("ui_select");
            return true;
        }""", "pause and options touch actions")
s = once(s, """        if (paused) {
            panelPaint.setColor(Color.argb(180, 0, 0, 0));
            c.drawRect(0, 0, w, h, panelPaint);
            textPaint.setTextSize(22f * density);
            String title = "PAUSED";
            c.drawText(title, (w - textPaint.measureText(title)) / 2f, resumeBtn.top - 22f * density, textPaint);
            drawOverlayButton(c, resumeBtn, "RESUME");
            drawOverlayButton(c, quitBtn, game.dead ? "QUIT TO TITLE" : "SAVE AND QUIT");
        }""",
"""        if (pauseOverlayVisible) drawPauseOverlay(c);""", "replace generic pause panel")
helpers = """    private void drawPauseOverlay(Canvas c) {
        layoutPause();
        float s = pauseMenuScale, ox = pauseMenuOx, oy = pauseMenuOy;
        float frames = updatePauseAnimations();
        gfx.canvas = c;

        if (pauseOptions) {
            if (pauseOptionsAssetsLoaded && optionsBackground != null) {
                optionsBackground.draw(gfx, ox, oy, s);
                optionsPaperTop.draw(gfx, ox + 240f * s, oy + 20f * s, s);
                optionsPaperMiddle.draw(gfx, ox + 240f * s, oy + 120f * s, s);
                optionsPaperBottom.draw(gfx, ox + 240f * s, oy + 172f * s, s);
                optionsMusicRow.setFrame(Math.max(0, Math.min(10, settings.musicVol)));
                optionsMusicRow.draw(gfx, ox + 240f * s, oy + 88f * s, s);
                optionsSfxRow.setFrame(Math.max(0, Math.min(10, settings.sfxVol)));
                optionsSfxRow.draw(gfx, ox + 240f * s, oy + 120f * s, s);
                UiKit.image(gfx, "ui/main menu/statsmenu.png", 234, 24, 19, 21, ox + 214f * s, oy + 232f * s, s);
                UiKit.text(gfx, "BACK", ox + 238f * s, oy + 236f * s, 1.2f * s, UiKit.INK);
            }
            return;
        }

        if (pauseArt != null) {
            pauseArt.draw(gfx, ox + 240f * s, oy + 135f * s, s);
            if (pauseCursor != null) {
                pauseCursor.setFrame(Math.max(0, Math.min(2, pauseSelection)));
                pauseCursor.draw(gfx, ox + 240f * s, oy + 135f * s, s);
            }
            UiKit.text(gfx, "RESUME", ox + 192f * s, oy + 168f * s, 1.35f * s, UiKit.INK);
            UiKit.text(gfx, "OPTIONS", ox + 192f * s, oy + 197f * s, 1.35f * s, UiKit.INK);
            UiKit.text(gfx, "SAVE & QUIT", ox + 192f * s, oy + 220f * s, 1.15f * s, UiKit.INK);
        } else {
            c.drawColor(Color.argb(180, 0, 0, 0));
        }
    }

"""
s = once(s, """    private void drawOverlayButton(Canvas c, RectF r, String label) {
        panelPaint.setColor(Color.argb(60, 255, 255, 255));
        c.drawRoundRect(r, 8f * density, 8f * density, panelPaint);
        c.drawRoundRect(r, 8f * density, 8f * density, ringPaint);
        textPaint.setTextSize(16f * density);
        c.drawText(label, r.centerX() - textPaint.measureText(label) / 2f, r.centerY() + 6f * density, textPaint);
    }

""", helpers, "replace generic overlay buttons with ANM2 pause art")
s = once(s, """        drawButton(c, bombX(), btnY(), "BOMB");
        drawButton(c, itemX(), btnY(), "ITEM");
        drawStick(c, movePtr != -1, moveOx, moveOy, moveX, moveY, w * 0.14f, h * 0.72f);
        drawStick(c, aimPtr != -1, aimOx, aimOy, aimX, aimY, w * 0.86f, h * 0.72f);

        layoutPause();
        float bw = pauseBtn.width() * 0.16f;
        panelPaint.setColor(Color.argb(150, 255, 255, 255));
        c.drawRect(pauseBtn.centerX() - bw * 2f, pauseBtn.centerY() - pauseBtn.height() * 0.28f, pauseBtn.centerX() - bw * 0.6f, pauseBtn.centerY() + pauseBtn.height() * 0.28f, panelPaint);
        c.drawRect(pauseBtn.centerX() + bw * 0.6f, pauseBtn.centerY() - pauseBtn.height() * 0.28f, pauseBtn.centerX() + bw * 2f, pauseBtn.centerY() + pauseBtn.height() * 0.28f, panelPaint);

        if (settings.showFps) {
            fpsFrames++;
            long now = System.nanoTime();
            if (now - fpsStamp >= 1_000_000_000L) { fpsShown = fpsFrames; fpsFrames = 0; fpsStamp = now; }
            textPaint.setTextSize(11f * density);
            c.drawText(fpsShown + " FPS", 10f * density, 18f * density, textPaint);
        }""",
"""        if (!game.mapExpanded) {
            drawButton(c, bombX(), btnY(), "BOMB");
            drawButton(c, itemX(), btnY(), "ITEM");
            drawStick(c, movePtr != -1, moveOx, moveOy, moveX, moveY, w * 0.14f, h * 0.72f);
            drawStick(c, aimPtr != -1, aimOx, aimOy, aimX, aimY, w * 0.86f, h * 0.72f);

            layoutPause();
            float bw = pauseBtn.width() * 0.16f;
            panelPaint.setColor(Color.argb(150, 255, 255, 255));
            c.drawRect(pauseBtn.centerX() - bw * 2f, pauseBtn.centerY() - pauseBtn.height() * 0.28f, pauseBtn.centerX() - bw * 0.6f, pauseBtn.centerY() + pauseBtn.height() * 0.28f, panelPaint);
            c.drawRect(pauseBtn.centerX() + bw * 0.6f, pauseBtn.centerY() - pauseBtn.height() * 0.28f, pauseBtn.centerX() + bw * 2f, pauseBtn.centerY() + pauseBtn.height() * 0.28f, panelPaint);

            if (settings.showFps) {
                fpsFrames++;
                long now = System.nanoTime();
                if (now - fpsStamp >= 1_000_000_000L) { fpsShown = fpsFrames; fpsFrames = 0; fpsStamp = now; }
                textPaint.setTextSize(11f * density);
                c.drawText(fpsShown + " FPS", 10f * density, 18f * density, textPaint);
            }
        }""", "hide touch controls while map expanded")
if "ui/pausescreen.anm2" not in s or "optionsmenu.anm2" not in s or "drawOverlayButton" in s:
    raise SystemExit("Original pause menu integration verification failed")
p.write_text(s)


p = ROOT / "SaveManager.java"
s = p.read_text()
s = once(s, "public int musicVol = 5, sfxVol = 5;     // 0..10, audio is not implemented yet",
         "public int musicVol = 5, sfxVol = 5;     // 0..10; applied live by GameAudio", "settings comment")
p.write_text(s)
print("Integrated shared menu/game audio, UI SFX, live volume controls and lifecycle handling.")
