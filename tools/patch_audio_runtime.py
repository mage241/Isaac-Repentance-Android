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
p.write_text(s)

p = ROOT / "SaveManager.java"
s = p.read_text()
s = once(s, "public int musicVol = 5, sfxVol = 5;     // 0..10, audio is not implemented yet",
         "public int musicVol = 5, sfxVol = 5;     // 0..10; applied live by GameAudio", "settings comment")
p.write_text(s)
print("Integrated shared menu/game audio, UI SFX, live volume controls and lifecycle handling.")
