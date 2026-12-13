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
    r'if\s*\(\s*AssetStore\.isReady\(this\)\s*\)\s*showMenu\(\)\s*;\s*else\s*showImportGate\(\)\s*;',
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


# Add the two audio pickers and route all three archive types through one safe
# activity-result handler. The uploaded source archive is an older save-aware
# version, so patch its original resource-only handler here.
m = m.replace(
    '    private static final int REQ_ZIP = 1;\n',
    '    private static final int REQ_ZIP = 1;\n'
    '    private static final int REQ_SFX_ZIP = 2;\n'
    '    private static final int REQ_MUSIC_ZIP = 3;\n', 1)

if 'requestSfxImport()' not in m:
    m = m.replace(
        '    @Override public String status() { return status; }\n',
        '    @Override public String status() { return status; }\n'
        '    @Override public int sfxCount() { return AssetStore.importedAudioCount(this, "sfx"); }\n'
        '    @Override public int musicCount() { return AssetStore.importedAudioCount(this, "music"); }\n', 1)

old_picker = '''    @Override public void requestImport() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        startActivityForResult(i, REQ_ZIP);
    }'''
new_picker = '''    @Override public void requestImport() { requestZip(REQ_ZIP); }
    @Override public void requestSfxImport() { requestZip(REQ_SFX_ZIP); }
    @Override public void requestMusicImport() { requestZip(REQ_MUSIC_ZIP); }

    private void requestZip(int requestCode) {
        if (importing) return;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        startActivityForResult(i, requestCode);
    }'''
if old_picker in m:
    m = m.replace(old_picker, new_picker, 1)
elif 'private void requestZip(int requestCode)' not in m:
    raise SystemExit('Resource ZIP picker method not found')

start = m.find('    @Override\n    protected void onActivityResult(int req, int res, Intent data) {')
end = m.find('\n    @Override\n    protected void onPause()', start)
if start < 0 or end < 0:
    raise SystemExit('Activity result handler boundaries not found')
handler = '''    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if ((req != REQ_ZIP && req != REQ_SFX_ZIP && req != REQ_MUSIC_ZIP)
                || res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        final boolean audioPack = req == REQ_SFX_ZIP || req == REQ_MUSIC_ZIP;
        final String kind = req == REQ_SFX_ZIP ? "sfx" : "music";
        importing = true;
        status = audioPack ? ("IMPORTING " + kind.toUpperCase(Locale.ROOT) + "...") : "IMPORTING...";
        if (importGate != null) importGate.invalidate();
        new Thread(() -> {
            try {
                int n;
                if (audioPack) {
                    n = AssetStore.importAudioZip(this, uri, kind, (files, cur) -> {
                        status = "IMPORTING " + kind.toUpperCase(Locale.ROOT) + " " + files + " FILES";
                        runOnUiThread(() -> { if (importGate != null) importGate.invalidate(); });
                    });
                } else {
                    n = AssetStore.importZip(this, uri, (files, cur) -> {
                        status = "IMPORTING " + files + " FILES";
                        runOnUiThread(() -> { if (importGate != null) importGate.invalidate(); });
                    });
                }
                importing = false;
                status = audioPack
                    ? ("IMPORTED " + n + " " + kind.toUpperCase(Locale.ROOT) + " FILES")
                    : ("IMPORTED " + n + " RESOURCE FILES");
                runOnUiThread(() -> {
                    if (importGate != null) importGate.invalidate();
                    if (allPacksReady()) showMenu();
                });
            } catch (Throwable t) {
                Log.e(TAG, "import failed", t);
                importing = false;
                status = "IMPORT FAILED - " + shortError(t);
                runOnUiThread(() -> { if (importGate != null) importGate.invalidate(); });
            }
        }).start();
    }
'''
m = m[:start] + handler + m[end:]

# Remove the legacy resource-only importer from Options: all three ZIPs
# are selected only from the black first-launch gate.
menu = Path('app/src/main/java/com/mage/isaacnative/MenuView.java')
v = menu.read_text()
v = v.replace('        private final Btn imp = new Btn("IMPORT FILES", 16, 168, 144, 24);\n', '')
v = v.replace('            UiKit.button(g, imp, 2, UiKit.INK);\n', '')
v = v.replace('            UiKit.textC(g, "AUDIO IS NOT IMPLEMENTED YET - VOLUMES ARE SAVED FOR LATER", 240, 256, 1, UiKit.DIM);\n', '')
v = v.replace('            if (imp.hit(x, y)) { delSure = eraseSure = false; host.requestImport(); return; }\n', '')
menu.write_text(v)

gate.write_text(g)
main.write_text(m)
print('First-launch screen now contains exactly three ZIP import buttons and waits for all packs.')
