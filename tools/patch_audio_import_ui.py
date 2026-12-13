from pathlib import Path

gate = Path('app/src/main/java/com/mage241/isaacnative/ImportGateView.java')
main = Path('app/src/main/java/com/mage241/isaacnative/MainActivity.java')
g = gate.read_text()
m = main.read_text()

# The first-launch gate owns all three archive imports. Keep the game Options
# screen free of import controls.
g = """package com.mage241.isaacnative;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/** Black first-launch screen for importing the three separate original game archives. */
public final class ImportGateView extends View {
    public interface Host {
        void requestImport();
        void requestSfxImport();
        void requestMusicImport();
        int sfxCount();
        int musicCount();
        boolean isImporting();
        String importStatus();
    }

    private final Host host;
    private final Paint paint = new Paint();

    // All coordinates use the game's 480x270 virtual screen.
    private static final float LEFT = 92f, RIGHT = 388f, BUTTON_H = 34f;
    private static final float[] TOPS = { 91f, 135f, 179f };

    public ImportGateView(Context context, Host host) {
        super(context);
        this.host = host;
        setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        paint.setAntiAlias(false);
        paint.setSubpixelText(false);
        paint.setTypeface(Typeface.create("monospace", Typeface.BOLD));
        paint.setTextAlign(Paint.Align.CENTER);
    }

    private void text(Canvas c, String value, float x, float y, float size, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        paint.setTextSize(size);
        c.drawText(value, x, y, paint);
    }

    private void button(Canvas c, String label, int count, float top, float unit, float cx) {
        float l = cx + (LEFT - 240f) * unit;
        float r = cx + (RIGHT - 240f) * unit;
        float t = getHeight() * 0.5f + (top - 135f) * unit;
        float b = t + BUTTON_H * unit;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, unit));
        paint.setColor(Color.WHITE);
        c.drawRect(l, t, r, b, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);
        paint.setTextSize(10f * unit);
        String suffix = count >= 0 ? "  [" + count + "]" : "";
        c.drawText(label + suffix, cx, t + 22f * unit, paint);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawColor(Color.BLACK);
        float unit = Math.max(0.65f, Math.min(getWidth() / 480f, getHeight() / 270f));
        float cx = getWidth() * 0.5f;
        float centerY = getHeight() * 0.5f;

        text(canvas, "THE BINDING OF ISAAC: REPENTANCE+", cx, centerY - 103f * unit, 13f * unit, Color.WHITE);
        text(canvas, "IMPORT YOUR ORIGINAL GAME FILES", cx, centerY - 82f * unit, 8f * unit, 0xFFBBBBBB);

        boolean busy = host.isImporting();
        int sfx = host.sfxCount();
        int music = host.musicCount();
        button(canvas, "1. IMPORT RESSOURCES.ZIP", -1, TOPS[0], unit, cx);
        button(canvas, "2. IMPORT SFX.ZIP", sfx, TOPS[1], unit, cx);
        button(canvas, "3. IMPORT MUSIC.ZIP", music, TOPS[2], unit, cx);

        String status = host.importStatus();
        if (busy) {
            text(canvas, status == null || status.isEmpty() ? "IMPORTING..." : status,
                cx, centerY + 91f * unit, 7f * unit, 0xFFFFFF80);
        } else if (status != null && !status.isEmpty()) {
            text(canvas, status, cx, centerY + 91f * unit, 7f * unit, 0xFFFF7777);
        } else {
            text(canvas, "IMPORT EACH ZIP SEPARATELY", cx, centerY + 91f * unit, 7f * unit, 0xFF999999);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() != MotionEvent.ACTION_UP) return true;
        if (host.isImporting()) return true;
        float unit = Math.max(0.65f, Math.min(getWidth() / 480f, getHeight() / 270f));
        float cx = getWidth() * 0.5f;
        float left = cx + (LEFT - 240f) * unit;
        float right = cx + (RIGHT - 240f) * unit;
        float centerY = getHeight() * 0.5f;
        float x = event.getX();
        float y = event.getY();
        if (x < left || x > right) return true;
        for (int i = 0; i < TOPS.length; i++) {
            float top = centerY + (TOPS[i] - 135f) * unit;
            if (y >= top && y <= top + BUTTON_H * unit) {
                if (i == 0) host.requestImport();
                else if (i == 1) host.requestSfxImport();
                else host.requestMusicImport();
                invalidate();
                return true;
            }
        }
        return true;
    }
}
"""

# Only show the title/menu after all three independently imported packs exist.
old_ready = '        if (AssetStore.isReady(this)) showMenu(); else showImportGate();'
new_ready = '        if (allPacksReady()) showMenu(); else showImportGate();'
if old_ready not in m:
    raise SystemExit('Startup readiness anchor missing')
m = m.replace(old_ready, new_ready, 1)

anchor = '    private void showImportGate() {'
if anchor not in m:
    raise SystemExit('showImportGate anchor missing')
m = m.replace(anchor,
'''    private boolean allPacksReady() {
        return AssetStore.isReady(this)
            && AssetStore.importedAudioCount(this, "sfx") > 0
            && AssetStore.importedAudioCount(this, "music") > 0;
    }

''' + anchor, 1)

old_finish = '''                if (!audioPack) runOnUiThread(this::showMenu);'''
new_finish = '''                runOnUiThread(() -> {
                    if (allPacksReady()) showMenu();
                    else if (importGate != null) importGate.invalidate();
                });'''
if old_finish not in m:
    raise SystemExit('Import completion navigation anchor missing')
m = m.replace(old_finish, new_finish, 1)

gate.write_text(g)
main.write_text(m)
assert 'requestSfxImport();' in g and 'requestMusicImport();' in g
assert 'allPacksReady()' in m
print('Three-button first-launch import gate patched.')
