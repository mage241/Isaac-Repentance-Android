from pathlib import Path

p = Path("app/src/main/java/com/mage/isaacnative/MenuView.java")
s = p.read_text()

def once(old, new, label):
    global s
    if old not in s:
        raise SystemExit("Menu patch anchor missing: " + label)
    s = s.replace(old, new, 1)

# Crisp touch feedback: a short-lived ink-colored ring at the finger-down position.
once("import android.graphics.Color;\n",
     "import android.graphics.Color;\nimport android.graphics.Paint;\n", "Paint import")
once("    private final AssetStore assets;\n",
     "    private final AssetStore assets;\n"
     "    private final Paint touchPaint = new Paint(Paint.ANTI_ALIAS_FLAG);\n"
     "    private volatile float feedbackX, feedbackY;\n"
     "    private volatile long feedbackUntil;\n", "feedback fields")

draw_screen = s.index("    private void drawScreen(")
restore = s.rfind("        c.restore();", 0, draw_screen)
if restore < 0:
    raise SystemExit("drawAll restore anchor missing")
feedback = """        long now = System.currentTimeMillis();
        if (now < feedbackUntil) {
            float remaining = Math.min(1f, (feedbackUntil - now) / 180f);
            touchPaint.setStyle(Paint.Style.STROKE);
            touchPaint.setStrokeWidth(1.6f);
            touchPaint.setColor(Color.argb((int)(150 * remaining), 255, 244, 205));
            c.drawCircle(feedbackX, feedbackY, 7f + (1f - remaining) * 5f, touchPaint);
            touchPaint.setStyle(Paint.Style.FILL);
        }
"""
s = s[:restore] + feedback + s[restore:]

touch_start = s.index("    @Override public boolean onTouchEvent(MotionEvent e) {")
touch_end = s.index("    // ---- screens", touch_start)
touch_method = """    @Override public boolean onTouchEvent(MotionEvent e) {
        if (outgoing != null) return true;
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            feedbackX = (e.getX() - ox) / scale;
            feedbackY = (e.getY() - oy) / scale;
            feedbackUntil = System.currentTimeMillis() + 180;
        } else if (action == MotionEvent.ACTION_UP) {
            final float x = (e.getX() - ox) / scale, y = (e.getY() - oy) / scale;
            pending.add(() -> { Screen screen = stack.peekLast(); if (screen != null) screen.touch(x, y); });
        }
        return true;
    }

"""
s = s[:touch_start] + touch_method + s[touch_end:]

# Add hit targets for the original Online and Challenges rows. They remain honestly
# unavailable in this offline prototype rather than pretending to launch services.
once('''        private final Btn stats = new Btn("STATS", 160, 150, 180, 28);
        private final Btn opts = new Btn("OPTIONS", 160, 177, 180, 28);
        private final Anm2Instance menuArt;''',
'''        private final Btn online = new Btn("ONLINE", 160, 86, 180, 28);
        private final Btn challenges = new Btn("CHALLENGES", 160, 114, 180, 28);
        private final Btn stats = new Btn("STATS", 160, 150, 180, 28);
        private final Btn opts = new Btn("OPTIONS", 160, 177, 180, 28);
        private final Anm2Instance menuArt;
        private String notice = "";
        private long noticeUntil;''', "main menu hitboxes")

once('''            if (menuArt != null) menuArt.draw(g, 0, 0, 1f);
            else UiKit.background(g);
            cont.enabled = current != null;
        }
        @Override void touch(float x, float y) {
            if (cont.hit(x, y)) { if (current != null) host.startRun(settings.lastSlot, false); }
            else if (newRun.hit(x, y)) host.startRun(settings.lastSlot, true);
            else if (stats.hit(x, y)) push(new StatsScreen());
            else if (opts.hit(x, y)) push(new OptionsScreen());
        }''',
'''            if (menuArt != null) menuArt.draw(g, 0, 0, 1f);
            else UiKit.background(g);
            cont.enabled = current != null;
            if (System.currentTimeMillis() < noticeUntil)
                UiKit.textC(g, notice, 240, 244, 1.25f, UiKit.ACCENT);
        }
        @Override void touch(float x, float y) {
            if (cont.hit(x, y)) { if (current != null) host.startRun(settings.lastSlot, false); }
            else if (newRun.hit(x, y)) host.startRun(settings.lastSlot, true);
            else if (online.hit(x, y)) {
                notice = "ONLINE IS NOT AVAILABLE IN THIS BUILD";
                noticeUntil = System.currentTimeMillis() + 1800;
            }
            else if (challenges.hit(x, y)) {
                notice = "CHALLENGES ARE NOT AVAILABLE YET";
                noticeUntil = System.currentTimeMillis() + 1800;
            }
            else if (stats.hit(x, y)) push(new StatsScreen());
            else if (opts.hit(x, y)) push(new OptionsScreen());
        }''', "main menu actions")

start = s.index("    final class StatsScreen extends Screen {")
end = s.rfind("\n}", start)
if start < 0 or end < 0:
    raise SystemExit("Stats screen block missing")
stats = """    final class StatsScreen extends Screen {
        // Hit target only; the visible control is a hand-inked arrow.
        private final Btn back = new Btn("BACK", 180, 224, 120, 34);
        @Override void draw(Gfx g, float t) {
            UiKit.background(g);
            // The game menu animation already supplies the notebook sheet.
            // Avoid painting a second translucent panel over the original paper.
            UiKit.textC(g, "SLOT " + (settings.lastSlot + 1) + " - STATS", 240, 17, 2.5f, UiKit.INK);
            SaveManager.Progress p = progress;
            String[] k = {"RUNS STARTED", "DEATHS", "BEST FLOOR", "KILLS", "ROOMS CLEARED", "PLAY TIME", "ITEMS FOUND", "BESTIARY"};
            String[] v = {"" + p.runs, "" + p.deaths, "" + p.bestFloor, "" + p.kills,
                "" + p.rooms, UiKit.mmss(p.playSec), p.discoveredItems.length + "/13", p.bestiary.length + "/5"};
            for (int i = 0; i < k.length; i++) {
                float y = 49 + i * 18.5f;
                UiKit.text(g, k[i], 98, y, 1.45f, UiKit.INK);
                UiKit.textR(g, v[i], 382, y, 1.45f, UiKit.INK);
            }
            // Small pixel-art arrow and label; no generic rectangular button.
            g.fillRect(216, 238, 25, 2, UiKit.INK);
            g.fillRect(216, 236, 2, 2, UiKit.INK);
            g.fillRect(216, 240, 2, 2, UiKit.INK);
            g.fillRect(218, 234, 2, 2, UiKit.INK);
            g.fillRect(218, 242, 2, 2, UiKit.INK);
            UiKit.text(g, "BACK", 248, 236, 1.5f, UiKit.INK);
        }
        @Override void touch(float x, float y) { if (back.hit(x, y)) pop(); }
    }"""
s = s[:start] + stats + s[end:]

# Replace the generic options panel with the game's own animated option rows.
# Only expose settings that this Android build actually implements: Music and SFX.
opt_start = s.index("    final class OptionsScreen extends Screen {")
stats_start = s.index("    final class StatsScreen extends Screen {", opt_start)
options = """    final class OptionsScreen extends Screen {
        private Anm2Instance background, paperTop, paperMiddle, paperBottom;
        private Anm2Instance musicRow, sfxRow;
        private boolean assetsLoaded;

        OptionsScreen() {
            try {
                Anm2 menu = assets.anm2("ui/main menu/optionsmenu.anm2");
                background = new Anm2Instance(menu);
                background.play("Background", true);
                paperTop = new Anm2Instance(menu);
                paperTop.play("PaperTop", true);
                paperMiddle = new Anm2Instance(menu);
                paperMiddle.play("PaperMiddle", true);
                paperBottom = new Anm2Instance(menu);
                paperBottom.play("PaperBottom", true);
                musicRow = new Anm2Instance(menu);
                musicRow.play("Music", true);
                sfxRow = new Anm2Instance(menu);
                sfxRow.play("SFX", true);
                assetsLoaded = background.has("Background") && musicRow.has("Music") && sfxRow.has("SFX");
            } catch (Exception ignored) {
                assetsLoaded = false;
            }
        }

        private int clamp(int value) { return Math.max(0, Math.min(10, value)); }

        @Override void draw(Gfx g, float t) {
            if (!assetsLoaded) {
                g.fillRect(0, 0, UiKit.VW, UiKit.VH, Color.BLACK);
                return;
            }
            background.update(0.5f);
            background.draw(g, 0, 0, 1f);

            // The original paper is built from the game's three supplied ANM2 pieces.
            paperTop.draw(g, 240, 20, 1f);
            paperMiddle.draw(g, 240, 120, 1f);
            paperBottom.draw(g, 240, 172, 1f);

            // Each row animation contains its own handwritten label, slider and cursor.
            // Frame 0..10 is the actual volume value; no replacement labels or boxes.
            musicRow.setFrame(clamp(settings.musicVol));
            musicRow.draw(g, 240, 88, 1f);
            sfxRow.setFrame(clamp(settings.sfxVol));
            sfxRow.draw(g, 240, 120, 1f);
        }

        private void changeVolume(boolean music, int delta) {
            if (music) settings.musicVol = clamp(settings.musicVol + delta);
            else settings.sfxVol = clamp(settings.sfxVol + delta);
            save.saveSettings(settings);
            host.setAudioVolumes(settings.musicVol, settings.sfxVol);
            host.playUiSound("ui_select");
        }

        @Override void touch(float x, float y) {
            // Tap either side of the native slider to decrease/increase its value.
            if (y >= 78 && y <= 105 && x >= 184 && x <= 322) {
                changeVolume(true, x < 275 ? -1 : 1);
            } else if (y >= 110 && y <= 137 && x >= 184 && x <= 322) {
                changeVolume(false, x < 275 ? -1 : 1);
            } else if (y >= 218) {
                save.saveSettings(settings);
                pop();
            }
        }
    }

    p.write_text(s)
    if "ui/main menu/optionsmenu.anm2" not in s or "musicRow.setFrame" not in s or "UiKit.panel(g, 28, 26, 424, 128)" in s:
        raise SystemExit("Native options animation verification failed")
    print("Options now renders original Repentance option animations and only implemented Music/SFX rows.")
