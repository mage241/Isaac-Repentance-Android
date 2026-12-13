package com.mage.isaacnative;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Build;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import com.mage.isaacnative.core.Game;
import java.io.PrintWriter;
import java.io.StringWriter;

/** Fixed 30 Hz simulation, drawn on a SurfaceView. Left half of the screen = move stick, right half = shoot stick. */
public final class GameView extends SurfaceView implements SurfaceHolder.Callback, Runnable {
    private final Game game;
    private final AndroidGfx gfx;
    private GameAudio audio;
    private final float density;
    private final float stickRadius;
    private final boolean french;

    private Thread thread;
    private volatile boolean running;
    private volatile String error;
    private Bitmap sceneBitmap, lastSceneBitmap, transitionBitmap;
    private Canvas sceneCanvas, lastSceneCanvas;
    private int observedRoomX = Integer.MIN_VALUE, observedRoomY = Integer.MIN_VALUE;
    private int transitionDx, transitionDy, transitionFrames;

    // touch state (written on UI thread, read on game thread)
    private volatile int movePtr = -1, aimPtr = -1, btnPtr1 = -1, btnPtr2 = -1;
    private volatile float moveOx, moveOy, moveX, moveY, aimOx, aimOy, aimX, aimY;

    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint knobPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public GameView(Context c, Game game, AssetStore store) {
        super(c);
        this.game = game;
        this.gfx = new AndroidGfx(store);
        this.audio = new GameAudio(c);
        density = c.getResources().getDisplayMetrics().density;
        french = "fr".equals(AssetStore.getLanguage(c));
        stickRadius = 55f * density;
        getHolder().addCallback(this);
        setKeepScreenOn(true);

        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeWidth(3f * density);
        ringPaint.setColor(Color.argb(110, 255, 255, 255));
        knobPaint.setStyle(Paint.Style.FILL);
        knobPaint.setColor(Color.argb(130, 255, 255, 255));
        textPaint.setColor(Color.WHITE);
        textPaint.setTextSize(13f * density);
    }

    @Override public void surfaceCreated(SurfaceHolder h) {
        if (audio == null || audio.isReleased()) audio = new GameAudio(getContext());
        audio.updateMusic(game.floorNo, game.bossActive());
        running = true;
        thread = new Thread(this, "game-loop");
        thread.start();
    }
    @Override public void surfaceChanged(SurfaceHolder h, int f, int w, int hh) {}
    @Override public void surfaceDestroyed(SurfaceHolder h) {
        running = false;
        try { if (thread != null) thread.join(1000); } catch (InterruptedException ignored) {}
        if (audio != null) audio.release();
        if (sceneBitmap != null) { sceneBitmap.recycle(); sceneBitmap = null; sceneCanvas = null; }
        if (lastSceneBitmap != null) { lastSceneBitmap.recycle(); lastSceneBitmap = null; lastSceneCanvas = null; }
        if (transitionBitmap != null) { transitionBitmap.recycle(); transitionBitmap = null; }
    }

    public void togglePause() { game.togglePause(); }

    // ---- touch -----------------------------------------------------------------

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        int idx = e.getActionIndex();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                int id = e.getPointerId(idx);
                float x = e.getX(idx), y = e.getY(idx);
                if (game.paused) { game.togglePause(); break; }
                if (game.dead) { game.tapPressed = true; break; }
                if (inButton(x, y, bombX(), btnY())) { game.bombPressed = true; btnPtr1 = id; break; }
                if (inButton(x, y, itemX(), btnY())) { game.itemPressed = true; btnPtr2 = id; break; }
                if (x < getWidth() / 2f) {
                    if (movePtr == -1) { movePtr = id; moveOx = x; moveOy = y; moveX = 0; moveY = 0; }
                } else {
                    if (aimPtr == -1) { aimPtr = id; aimOx = x; aimOy = y; aimX = 0; aimY = 0; }
                }
                break;
            }
            case MotionEvent.ACTION_MOVE:
                for (int i = 0; i < e.getPointerCount(); i++) {
                    int id = e.getPointerId(i);
                    if (id == movePtr) {
                        moveX = clamp((e.getX(i) - moveOx) / stickRadius);
                        moveY = clamp((e.getY(i) - moveOy) / stickRadius);
                    } else if (id == aimPtr) {
                        aimX = clamp((e.getX(i) - aimOx) / stickRadius);
                        aimY = clamp((e.getY(i) - aimOy) / stickRadius);
                    }
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_CANCEL: {
                int id = e.getPointerId(idx);
                if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP) {
                    movePtr = -1; aimPtr = -1; moveX = moveY = aimX = aimY = 0;
                } else if (id == btnPtr1) { btnPtr1 = -1; }
                else if (id == btnPtr2) { btnPtr2 = -1; }
                else if (id == movePtr) { movePtr = -1; moveX = moveY = 0; }
                else if (id == aimPtr) { aimPtr = -1; aimX = aimY = 0; }
                break;
            }
        }
        return true;
    }

    private float btnR() { return 34f * density; }
    private float bombX() { return getWidth() * 0.60f; }
    private float itemX() { return getWidth() * 0.72f; }
    private float btnY() { return getHeight() * 0.80f; }
    private boolean inButton(float x, float y, float cx, float cy) {
        float r = btnR() * 1.2f;
        return (x - cx) * (x - cx) + (y - cy) * (y - cy) < r * r;
    }

    private static float clamp(float v) { return v < -1 ? -1 : (v > 1 ? 1 : v); }

    // ---- loop ------------------------------------------------------------------

    @Override
    public void run() {
        final double tick = 1e9 / 30.0;
        long last = System.nanoTime();
        double acc = 0;
        try {
            while (running) {
                long now = System.nanoTime();
                acc += now - last;
                last = now;
                int steps = 0;
                while (acc >= tick && steps < 5) {
                    game.moveX = moveX; game.moveY = moveY;
                    game.aimX = aimX; game.aimY = aimY;
                    game.update();
                    detectRoomTransition();
                    for (String event : game.drainAudioEvents()) audio.play(event);
                    audio.updateMusic(game.floorNo, game.bossActive());
                    acc -= tick;
                    steps++;
                }
                if (steps == 5) acc = 0; // fell behind: do not spiral

                SurfaceHolder holder = getHolder();
                Canvas c = lock(holder);
                if (c == null) { Thread.sleep(10); continue; }
                try { drawFrame(c); } finally { holder.unlockCanvasAndPost(c); }
                Thread.sleep(8);
            }
        } catch (Throwable t) {
            StringWriter sw = new StringWriter();
            t.printStackTrace(new PrintWriter(sw));
            error = sw.toString();
            showError();
        }
    }

    // always lock the same way: mixing hardware and software canvases on one surface can fail
    private static Canvas lock(SurfaceHolder holder) {
        return Build.VERSION.SDK_INT >= 26 ? holder.lockHardwareCanvas() : holder.lockCanvas();
    }

    private void showError() {
        // keep painting the error text so the person can read/screenshot it without logcat
        while (running) {
            SurfaceHolder holder = getHolder();
            Canvas c = lock(holder);
            if (c != null) {
                try {
                    c.drawColor(Color.BLACK);
                    textPaint.setTextSize(10f * density);
                    float y = 20f * density;
                    for (String line : error.split("\n")) {
                        c.drawText(line.length() > 140 ? line.substring(0, 140) : line, 10 * density, y, textPaint);
                        y += 12f * density;
                        if (y > getHeight()) break;
                    }
                } finally { holder.unlockCanvasAndPost(c); }
            }
            try { Thread.sleep(500); } catch (InterruptedException ignored) { return; }
        }
    }

    private void detectRoomTransition() {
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
        observedRoomX = nx; observedRoomY = ny;
    }

    private void drawFrame(Canvas c) {
        c.drawColor(Color.BLACK);
        if (sceneBitmap == null) {
            sceneBitmap = Bitmap.createBitmap(Game.ROOM_W, Game.ROOM_H, Bitmap.Config.ARGB_8888);
            sceneCanvas = new Canvas(sceneBitmap);
            lastSceneBitmap = Bitmap.createBitmap(Game.ROOM_W, Game.ROOM_H, Bitmap.Config.ARGB_8888);
            lastSceneCanvas = new Canvas(lastSceneBitmap);
        }
        sceneCanvas.drawColor(Color.BLACK);
        gfx.canvas = sceneCanvas;
        game.render(gfx);

        int w = getWidth(), h = getHeight();
        // Fill the landscape display while preserving the original room aspect ratio.
        // On wide phones this crops the unused top/bottom border (outside the playable
        // floor) instead of shrinking the room into a small centered rectangle.
        float s = Math.max(w / (float) Game.ROOM_W, h / (float) Game.ROOM_H);
        float ox = (w - Game.ROOM_W * s) / 2f, oy = (h - Game.ROOM_H * s) / 2f;
        c.save();
        c.clipRect(0, 0, w, h);
        if (transitionBitmap != null && transitionFrames > 0) {
            float p = 1f - transitionFrames / 24f;
            float dx = transitionDx * Game.ROOM_W * p;
            float dy = transitionDy * Game.ROOM_H * p;
            Matrix oldMatrix = new Matrix();
            oldMatrix.setScale(s, s);
            oldMatrix.postTranslate(ox - dx * s, oy - dy * s);
            c.drawBitmap(transitionBitmap, oldMatrix, null);
            Matrix newMatrix = new Matrix();
            newMatrix.setScale(s, s);
            newMatrix.postTranslate(ox + transitionDx * Game.ROOM_W * (1f - p) * s,
                    oy + transitionDy * Game.ROOM_H * (1f - p) * s);
            c.drawBitmap(sceneBitmap, newMatrix, null);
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

        drawButton(c, bombX(), btnY(), french ? "BOMBE" : "BOMB");
        drawButton(c, itemX(), btnY(), french ? "OBJET" : "ITEM");
        drawStick(c, movePtr != -1, moveOx, moveOy, moveX, moveY, w * 0.14f, h * 0.72f);
        drawStick(c, aimPtr != -1, aimOx, aimOy, aimX, aimY, w * 0.86f, h * 0.72f);
    }

    private void drawButton(Canvas c, float cx, float cy, String label) {
        c.drawCircle(cx, cy, btnR(), ringPaint);
        textPaint.setTextSize(11f * density);
        float tw = textPaint.measureText(label);
        c.drawText(label, cx - tw / 2f, cy + 4f * density, textPaint);
    }

    private void drawStick(Canvas c, boolean active, float ox, float oy, float dx, float dy, float homeX, float homeY) {
        float cx = active ? ox : homeX, cy = active ? oy : homeY;
        c.drawCircle(cx, cy, stickRadius, ringPaint);
        c.drawCircle(cx + dx * stickRadius, cy + dy * stickRadius, stickRadius * 0.4f, knobPaint);
    }
}
