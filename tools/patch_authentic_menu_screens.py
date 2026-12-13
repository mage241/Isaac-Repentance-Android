from pathlib import Path

p = Path("app/src/main/java/com/mage/isaacnative/MenuView.java")
s = p.read_text()

def replace_once(old, new, label):
    global s
    if old not in s:
        raise SystemExit("Menu screen patch anchor not found: " + label)
    s = s.replace(old, new, 1)

replace_once(
    "import android.graphics.Color;\n",
    "import android.graphics.Color;\nimport android.graphics.Paint;\n",
    "paint import"
)

replace_once(
    "    private static final long MENU_TRANSITION_NS = 240_000_000L;\n",
    """    private static final long MENU_TRANSITION_NS = 240_000_000L;
    private final Paint touchPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private volatile float feedbackX, feedbackY;
    private volatile long feedbackUntil;
""",
    "touch feedback state"
)

replace_once(
    "        c.restore();\n    }\n\n    private void drawScreen",
    """        long now = System.currentTimeMillis();
        if (now < feedbackUntil) {
            float remaining = (feedbackUntil - now) / 180f;
            touchPaint.setStyle(Paint.Style.STROKE);
            touchPaint.setStrokeWidth(1.6f);
            touchPaint.setColor(Color.argb((int)(150 * Math.min(1f, remaining)), 255, 244, 205));
            c.drawCircle(feedbackX, feedbackY, 7f + (1f - remaining) * 5f, touchPaint);
            touchPaint.setStyle(Paint.Style.FILL);
        }
        c.restore();
    }

    private void drawScreen""",
    "touch feedback rendering"
)

replace_once(
    """    @Override public boolean onTouchEvent(MotionEvent e) {
        if (outgoing != null) return true;
        if (e.getActionMasked() == MotionEvent.ACTION_UP) {
            final float x = (e.getX() - ox) / scale, y = (e.getY() - oy) / scale;
            pending.add(() -> { Screen s = stack.peekLast(); if (s != null) s.touch(x, y); });
        }
        return true;
    }""",
    """    @Override public boolean onTouchEvent(MotionEvent e) {
        if (outgoing != null) return true;
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            feedbackX = (e.getX() - ox) / scale;
            feedbackY = (e.getY() - oy) / scale;
            feedbackUntil = System.currentTimeMillis() + 180;
        } else if (action == MotionEvent.ACTION_UP) {
            final float x = (e.getX() - ox) / scale, y = (e.getY() - oy) / scale;
            pending.add(() -> { Screen s = stack.peekLast(); if (s != null) s.touch(x, y); });
        }
        return true;
    }""",
    "touch event handling"
)

replace_once(
    """        private final Btn stats = new Btn("STATS", 160, 150, 180, 28);
        private final Btn opts = new Btn("OPTIONS", 160, 177, 180, 28);
        private final Anm2Instance menuArt;""",
    """        private final Btn online = new Btn("ONLINE", 160, 86, 180, 28);
        private final Btn challenges = new Btn("CHALLENGES", 160, 114, 180, 28);
        private final Btn stats = new Btn("STATS", 160, 150, 180, 28);
        private final Btn opts = new Btn("OPTIONS", 160, 177, 180, 28);
        private final Anm2Instance menuArt;
        private String notice = "";
        private long noticeUntil;""",
    "main menu hitboxes"
)

replace_once(
    """            if (menuArt != null) menuArt.draw(g, 0, 0, 1f);
            else UiKit.background(g);
            cont.enabled = current != null;
        }
        @Override void touch(float x, float y) {
            if (cont.hit(x, y)) { if (current != null) host.startRun(settings.lastSlot, false); }
            else if (newRun.hit(x, y)) host.startRun(settings.lastSlot, true);
            else if (stats.hit(x, y)) push(new StatsScreen());
            else if (opts.hit(x, y)) push(new OptionsScreen());
        }""",
    """            if (menuArt != null) menuArt.draw(g, 0, 0, 1f);
            else UiKit.background(g);
            cont.enabled = current != null;
            if (System.currentTimeMillis() < noticeUntil)
                UiKit.textC(g, notice, 240, 244, 1.35f, UiKit.ACCENT);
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
        }""",
    "main menu interaction"
)

old_stats = """    final class StatsScreen extends Screen {
        private final Btn back = new Btn("BACK", 180, 232, 120, 28);
        @Override void draw(Gfx g, float t) {
            UiKit.background(g);
            UiKit.panel(g, 75, 34, 330, 186);
            UiKit.textC(g, "SLOT " + (settings.lastSlot + 1) + " - STATS", 240, 12, 3, UiKit.INK);
            SaveManager.Progress p = progress;
            String[] k = {"RUNS STARTED", "DEATHS", "BEST FLOOR", "KILLS", "ROOMS CLEARED", "PLAY TIME", "ITEMS FOUND", "BESTIARY"};
            String[] v = {"" + p.runs, "" + p.deaths, "" + p.bestFloor, "" + p.kills,
                "" + p.rooms, UiKit.mmss(p.playSec), p.discoveredItems.length + "/13", p.bestiary.length + "/5"};
            for (int i = 0; i < k.length; i++) {
                float y = 48 + i * 20;
                UiKit.text(g, k[i], 95, y, 1.7f, UiKit.INK);
                UiKit.textR(g, v[i], 385, y, 1.7f, UiKit.INK);
            }
            UiKit.button(g, back, 2, UiKit.INK);
        }
        @Override void touch(float x, float y) { if (back.hit(x, y)) pop(); }
    }"""
new_stats = """    final class StatsScreen extends Screen {
        // Hit target only: the visible control is drawn as a small hand-inked arrow.
        private final Btn back = new Btn("BACK", 180, 224, 120, 34);
        @Override void draw(Gfx g, float t) {
            UiKit.background(g);
            // The original menu animation already supplies the notebook sheet. Do not
            // paint a second translucent panel over it.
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
            // Native pixel-doodle back arrow: no grey button rectangle.
            g.fillRect(216, 238, 25, 2, UiKit.INK);
            g.fillRect(216, 238, 2, 2, UiKit.INK);
            g.fillRect(216, 236, 2, 2, UiKit.INK);
            g.fillRect(216, 240, 2, 2, UiKit.INK);
            g.fillRect(218, 234, 2, 2, UiKit.INK);
            g.fillRect(218, 242, 2, 2, UiKit.INK);
            UiKit.text(g, "BACK", 248, 236, 1.5f, UiKit.INK);
        }
        @Override void touch(float x, float y) { if (back.hit(x, y)) pop(); }
    }"""
replace_once(old_stats, new_stats, "stats screen")
p.write_text(s)
print("Patched stats notebook layout, touch feedback, and explicit online/challenge availability.")
