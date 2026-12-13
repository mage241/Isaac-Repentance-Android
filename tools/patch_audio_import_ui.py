from pathlib import Path
import re

gate = Path('app/src/main/java/com/mage/isaacnative/ImportGateView.java')
main = Path('app/src/main/java/com/mage/isaacnative/MainActivity.java')
g = gate.read_text()
m = main.read_text()

g = """package com.mage.isaacnative;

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
        boolean allPacksReady();
        void onAllPacksReady();
        String importStatus();
    }

    private final Host host;
    private final Paint paint = new Paint();
    private boolean notifiedReady;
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

    private void drawText(Canvas c, String value, float x, float y, float size, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        paint.setTextSize(size);
        c.drawText(value, x, y, paint);
    }

    private void drawButton(Canvas c, String label, int count, float top, float unit, float cx) {
        float l = cx + (LEFT - 240f) * unit;
        float r = cx + (RIGHT - 240f) * unit;
        float t = getHeight() * 0.5f + (top - 135f) * unit;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, unit));
        paint.setColor(Color.WHITE);
        c.drawRect(l, t, r, t + BUTTON_H * unit, paint);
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
        float cx = getWidth() * 0.5f, cy = getHeight() * 0.5f;
        drawText(canvas, "THE BINDING OF ISAAC: REPENTANCE+", cx, cy - 103f * unit, 13f * unit, Color.WHITE);
        drawText(canvas, "IMPORT YOUR ORIGINAL GAME FILES", cx, cy - 82f * unit, 8f * unit, 0xFFBBBBBB);
        drawButton(canvas, "1. IMPORT RESSOURCES.ZIP", -1, TOPS[0], unit, cx);
        drawButton(canvas, "2. IMPORT SFX.ZIP", host.sfxCount(), TOPS[1], unit, cx);
        drawButton(canvas, "3. IMPORT MUSIC.ZIP", host.musicCount(), TOPS[2], unit, cx);

        String status = host.importStatus();
        if (host.isImporting()) {
            drawText(canvas, status == null || status.isEmpty() ? "IMPORTING..." : status,
                cx, cy + 91f * unit, 7f * unit, 0xFFFFFF80);
        } else if (status != null && !status.isEmpty()) {
            drawText(canvas, status, cx, cy + 91f * unit, 7f * unit, 0xFFFF7777);
        } else {
            drawText(canvas, "IMPORT ALL THREE ZIP FILES TO CONTINUE", cx, cy + 91f * unit, 7f * unit, 0xFF999999);
        }

        if (!notifiedReady && !host.isImporting() && host.allPacksReady()) {
            notifiedReady = true;
            post(host::onAllPacksReady);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() != MotionEvent.ACTION_UP || host.isImporting()) return true;
        float unit = Math.max(0.65f, Math.min(getWidth() / 480f, getHeight() / 270f));
        float cx = getWidth() * 0.5f, cy = getHeight() * 0.5f;
        float x = event.getX(), y = event.getY();
        if (x < cx + (LEFT - 240f) * unit || x > cx + (RIGHT - 240f) * unit) return true;
        for (int i = 0; i < TOPS.length; i++) {
            float top = cy + (TOPS[i] - 135f) * unit;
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

# MainActivity implements the gate host. Add readiness methods and ensure
# importing any archive never bypasses the three-file gate.
if 'boolean allPacksReady();' not in g:
    raise SystemExit('Import gate interface readiness contract missing')

if 'public boolean allPacksReady()' not in m:
    anchor = '    private void showImportGate() {'
    if anchor not in m:
        raise SystemExit('MainActivity showImportGate anchor missing')
    m = m.replace(anchor, '''    @Override public boolean allPacksReady() {
        return AssetStore.isReady(this)
            && AssetStore.importedAudioCount(this, "sfx") > 0
            && AssetStore.importedAudioCount(this, "music") > 0;
    }

    @Override public void onAllPacksReady() {
        runOnUiThread(() -> { if (allPacksReady()) showMenu(); });
    }

''' + anchor, 1)

# Require all three packs at startup.
m2, n = re.subn(
    r'if\\s*\\(\\s*AssetStore\\.isReady\\(this\\)\\s*\\)\\s*showMenu\\(\\)\\s*;\\s*else\\s*showImportGate\\(\\)\\s*;',
    'if (allPacksReady()) showMenu(); else showImportGate();',
    m, count=1)
if n == 1:
    m = m2
elif 'if (allPacksReady()) showMenu(); else showImportGate();' not in m:
    raise SystemExit('Startup gate condition not found')

# Guard any existing navigation to the menu until all three archives are installed.
marker = '    private void showMenu() {'
if marker not in m:
    raise SystemExit('MainActivity showMenu method missing')
guard = '''    private void showMenu() {
        if (!allPacksReady()) {
            showImportGate();
            return;
        }'''
if guard not in m:
    m = m.replace(marker, guard, 1)

gate.write_text(g)
main.write_text(m)
print('First-launch screen now contains exactly three ZIP import buttons and waits for all packs.')
