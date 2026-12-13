from pathlib import Path

p = Path("app/src/main/java/com/mage/isaacnative/GameView.java")
s = p.read_text()

def replace_once(old, new, label):
    global s
    if old not in s:
        raise SystemExit("GameView patch anchor not found: " + label)
    s = s.replace(old, new, 1)

replace_once(
    "import android.graphics.Canvas;\n",
    "import android.graphics.Canvas;\nimport android.graphics.Bitmap;\nimport android.graphics.Matrix;\n",
    "graphics imports"
)
replace_once(
    "    private final AndroidGfx gfx;\n",
    """    private final AndroidGfx gfx;
    private GameAudio audio;
    private Bitmap sceneBitmap, lastSceneBitmap, transitionBitmap;
    private Canvas sceneCanvas, lastSceneCanvas;
    private final Matrix oldSceneMatrix = new Matrix();
    private final Matrix newSceneMatrix = new Matrix();
    private int observedRoomX = Integer.MIN_VALUE, observedRoomY = Integer.MIN_VALUE;
    private int transitionDx, transitionDy, transitionFrames;
""",
    "render state"
)
replace_once(
    "        this.gfx = new AndroidGfx(store);\n",
    "        this.gfx = new AndroidGfx(store);\n        this.audio = new GameAudio(c);\n",
    "audio constructor"
)
replace_once(
    """    @Override public void surfaceCreated(SurfaceHolder h) {
        running = true;
        thread = new Thread(this, "game-loop");
        thread.start();
    }
""",
    """    @Override public void surfaceCreated(SurfaceHolder h) {
        if (audio == null || audio.isReleased()) audio = new GameAudio(getContext());
        audio.updateMusic(game.floorNo, game.bossActive());
        running = true;
        thread = new Thread(this, "game-loop");
        thread.start();
    }
""",
    "surfaceCreated"
)
replace_once(
    """    @Override public void surfaceDestroyed(SurfaceHolder h) {
        running = false;
        try { if (thread != null) thread.join(1000); } catch (InterruptedException ignored) {}
        if (!quitDone) { quitDone = true; checkpoint(); }   // app backgrounded or closed
    }
""",
    """    @Override public void surfaceDestroyed(SurfaceHolder h) {
        running = false;
        try { if (thread != null) thread.join(1000); } catch (InterruptedException ignored) {}
        if (audio != null) audio.release();
        if (sceneBitmap != null) { sceneBitmap.recycle(); sceneBitmap = null; sceneCanvas = null; }
        if (lastSceneBitmap != null) { lastSceneBitmap.recycle(); lastSceneBitmap = null; lastSceneCanvas = null; }
        if (transitionBitmap != null) { transitionBitmap.recycle(); transitionBitmap = null; }
        if (!quitDone) { quitDone = true; checkpoint(); }   // app backgrounded or closed
    }
""",
    "surfaceDestroyed"
)
replace_once(
    """                        game.update();
                        afterUpdate();
""",
    """                        game.update();
                        afterUpdate();
                        detectRoomTransition();
                        for (String event : game.drainAudioEvents()) audio.play(event);
                        audio.updateMusic(game.floorNo, game.bossActive());
""",
    "simulation audio and room transition"
)
replace_once(
    """        c.save();
        c.translate(ox, oy);
        c.scale(s, s);
        gfx.canvas = c;
        game.render(gfx);
        c.restore();
""",
    """        if (sceneBitmap == null) {
            sceneBitmap = Bitmap.createBitmap(Game.ROOM_W, Game.ROOM_H, Bitmap.Config.ARGB_8888);
            sceneCanvas = new Canvas(sceneBitmap);
            lastSceneBitmap = Bitmap.createBitmap(Game.ROOM_W, Game.ROOM_H, Bitmap.Config.ARGB_8888);
            lastSceneCanvas = new Canvas(lastSceneBitmap);
        }
        sceneCanvas.drawColor(Color.BLACK);
        gfx.canvas = sceneCanvas;
        game.render(gfx);

        c.save();
        if (transitionBitmap != null && transitionFrames > 0) {
            float p = 1f - transitionFrames / 24f;
            float dx = transitionDx * Game.ROOM_W * p;
            float dy = transitionDy * Game.ROOM_H * p;
            oldSceneMatrix.reset();
            oldSceneMatrix.setScale(s, s);
            oldSceneMatrix.postTranslate(ox - dx * s, oy - dy * s);
            c.drawBitmap(transitionBitmap, oldSceneMatrix, null);
            newSceneMatrix.reset();
            newSceneMatrix.setScale(s, s);
            newSceneMatrix.postTranslate(ox + transitionDx * Game.ROOM_W * (1f - p) * s,
                    oy + transitionDy * Game.ROOM_H * (1f - p) * s);
            c.drawBitmap(sceneBitmap, newSceneMatrix, null);
            transitionFrames--;
            if (transitionFrames <= 0) {
                transitionBitmap.recycle();
                transitionBitmap = null;
            }
        } else {
            c.drawBitmap(sceneBitmap, ox, oy, null);
        }
        c.restore();
        lastSceneCanvas.drawBitmap(sceneBitmap, 0, 0, null);
""",
    "scene renderer"
)

render_anchor = "    private void drawFrame(Canvas c) {\n"
if render_anchor not in s:
    raise SystemExit("GameView drawFrame method not found")
transition_method = """    private void detectRoomTransition() {
        if (game.cur == null) return;
        int nx = game.cur.gx, ny = game.cur.gy;
        if (observedRoomX != Integer.MIN_VALUE && (nx != observedRoomX || ny != observedRoomY)) {
            if (lastSceneBitmap != null) {
                if (transitionBitmap != null) transitionBitmap.recycle();
                transitionBitmap = lastSceneBitmap.copy(Bitmap.Config.ARGB_8888, false);
                transitionDx = Integer.compare(nx, observedRoomX);
                transitionDy = Integer.compare(ny, observedRoomY);
                transitionFrames = 24;
            }
        }
        observedRoomX = nx;
        observedRoomY = ny;
    }

"""
s = s.replace(render_anchor, transition_method + render_anchor, 1)

if "audio.updateMusic(game.floorNo, game.bossActive())" not in s:
    raise SystemExit("Audio integration verification failed")
if "transitionFrames = 24;" not in s or "detectRoomTransition();" not in s:
    raise SystemExit("Room camera slide verification failed")
# Fit the complete room inside the landscape viewport. Using max() crops the
# room vertically on wide phones and makes Isaac/the room appear excessively zoomed.
# min() preserves the complete 468x312 playfield; the unused side area remains black.
s = s.replace(
    "float s = Math.max(w / (float) Game.ROOM_W, h / (float) Game.ROOM_H);",
    "float s = Math.min(w / (float) Game.ROOM_W, h / (float) Game.ROOM_H);",
    1
)
if "float s = Math.min(w / (float) Game.ROOM_W, h / (float) Game.ROOM_H);" not in s:
    raise SystemExit("Full-room fit scaling verification failed")
old_plain = "            c.drawBitmap(sceneBitmap, ox, oy, null);"
new_plain = """            RectF fullScene = new RectF(ox, oy, ox + Game.ROOM_W * s, oy + Game.ROOM_H * s);
            c.drawBitmap(sceneBitmap, null, fullScene, null);"""
if old_plain not in s:
    raise SystemExit("Native-size scene draw anchor not found")
s = s.replace(old_plain, new_plain, 1)
if "import android.graphics.RectF;\n" not in s:
    s = s.replace("import android.graphics.Matrix;\n", "import android.graphics.Matrix;\nimport android.graphics.RectF;\n", 1)

p.write_text(s)
print("Integrated XML-catalog audio playback and 24-frame room camera slides into save-aware GameView.")
