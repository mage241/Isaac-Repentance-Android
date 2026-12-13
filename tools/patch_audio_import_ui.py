from pathlib import Path

main = Path('app/src/main/java/com/mage/isaacnative/MainActivity.java')
menu = Path('app/src/main/java/com/mage/isaacnative/MenuView.java')
m = main.read_text()
u = menu.read_text()

def replace_once(src, old, new, label):
    if old not in src:
        raise SystemExit('Audio UI patch anchor not found: ' + label)
    return src.replace(old, new, 1)

m = replace_once(m,
    '    private static final int REQ_ZIP = 1;\\n',
    '    private static final int REQ_ZIP = 1;\\n    private static final int REQ_SFX_ZIP = 2;\\n    private static final int REQ_MUSIC_ZIP = 3;\\n',
    'request codes')
m = replace_once(m,
    '    @Override public String status() { return status; }\\n',
    '    @Override public String status() { return status; }\\n'
    '    @Override public int sfxCount() { return AssetStore.importedAudioCount(this, "sfx"); }\\n'
    '    @Override public int musicCount() { return AssetStore.importedAudioCount(this, "music"); }\\n',
    'audio counts')
m = replace_once(m,
    '    @Override public void requestImport() {\\n'
    '        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);\\n'
    '        i.addCategory(Intent.CATEGORY_OPENABLE);\\n'
    '        i.setType("*/*");\\n'
    '        startActivityForResult(i, REQ_ZIP);\\n'
    '    }\\n',
    '    @Override public void requestImport() { requestZip(REQ_ZIP); }\\n'
    '    @Override public void requestSfxImport() { requestZip(REQ_SFX_ZIP); }\\n'
    '    @Override public void requestMusicImport() { requestZip(REQ_MUSIC_ZIP); }\\n'
    '\\n'
    '    private void requestZip(int requestCode) {\\n'
    '        if (importing) return;\\n'
    '        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);\\n'
    '        i.addCategory(Intent.CATEGORY_OPENABLE);\\n'
    '        i.setType("*/*");\\n'
    '        startActivityForResult(i, requestCode);\\n'
    '    }\\n',
    'ZIP picker methods')
start = m.index('    @Override\\n    protected void onActivityResult(int req, int res, Intent data) {')
end = m.index('\\n    @Override\\n    protected void onPause()', start)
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
                    n = AssetStore.importAudioZip(this, uri, kind, (files, cur) ->
                        status = "IMPORTING " + kind.toUpperCase(Locale.ROOT) + " " + files + " FILES");
                } else {
                    n = AssetStore.importZip(this, uri, (files, cur) -> {
                        status = "IMPORTING " + files + " FILES";
                        runOnUiThread(() -> { if (importGate != null) importGate.invalidate(); });
                    });
                }
                importing = false;
                status = audioPack
                    ? ("IMPORTED " + n + " " + kind.toUpperCase(Locale.ROOT) + " FILES")
                    : ("IMPORTED " + n + " FILES");
                if (!audioPack) runOnUiThread(this::showMenu);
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

u = replace_once(u,
    '        void requestImport();\\n        void deleteFiles();\\n',
    '        void requestImport();\\n'
    '        void requestSfxImport();\\n'
    '        void requestMusicImport();\\n'
    '        int sfxCount();\\n'
    '        int musicCount();\\n'
    '        void deleteFiles();\\n',
    'menu host audio methods')
u = replace_once(u,
    '        private final Btn imp = new Btn("IMPORT FILES", 16, 168, 144, 24);\\n'
    '        private final Btn del = new Btn("DELETE FILES", 168, 168, 144, 24);\\n'
    '        private final Btn erase = new Btn("ERASE DATA", 320, 168, 144, 24);\\n'
    '        private final Btn back = new Btn("BACK", 180, 204, 120, 28);\\n',
    '        private final Btn imp = new Btn("IMPORT FILES", 16, 160, 144, 24);\\n'
    '        private final Btn del = new Btn("DELETE FILES", 168, 160, 144, 24);\\n'
    '        private final Btn erase = new Btn("ERASE DATA", 320, 160, 144, 24);\\n'
    '        private final Btn sfx = new Btn("SFX ZIP", 16, 188, 144, 24);\\n'
    '        private final Btn music = new Btn("MUSIC ZIP", 168, 188, 144, 24);\\n'
    '        private final Btn back = new Btn("BACK", 180, 218, 120, 28);\\n',
    'options import buttons')
u = replace_once(u,
    '            UiKit.button(g, imp, 2, UiKit.INK);\\n'
    '            UiKit.button(g, new Btn(delSure ? "SURE!" : "DELETE FILES", del.x, del.y, del.w, del.h), 2, delSure ? UiKit.ACCENT : UiKit.INK);\\n'
    '            UiKit.button(g, new Btn(eraseSure ? "SURE!" : "ERASE DATA", erase.x, erase.y, erase.w, erase.h), 2, eraseSure ? UiKit.ACCENT : UiKit.INK);\\n'
    '            UiKit.button(g, back, 2, UiKit.INK);\\n'
    '            String st = host.status();\\n'
    '            if (st != null && !st.isEmpty()) UiKit.textC(g, st, 240, 238, 1.5f, UiKit.INK);\\n'
    '            UiKit.textC(g, "AUDIO IS NOT IMPLEMENTED YET - VOLUMES ARE SAVED FOR LATER", 240, 256, 1, UiKit.DIM);',
    '            UiKit.button(g, imp, 2, UiKit.INK);\\n'
    '            UiKit.button(g, new Btn(delSure ? "SURE!" : "DELETE FILES", del.x, del.y, del.w, del.h), 2, delSure ? UiKit.ACCENT : UiKit.INK);\\n'
    '            UiKit.button(g, new Btn(eraseSure ? "SURE!" : "ERASE DATA", erase.x, erase.y, erase.w, erase.h), 2, eraseSure ? UiKit.ACCENT : UiKit.INK);\\n'
    '            UiKit.button(g, new Btn("SFX ZIP (" + host.sfxCount() + ")", sfx.x, sfx.y, sfx.w, sfx.h), 2, UiKit.INK);\\n'
    '            UiKit.button(g, new Btn("MUSIC ZIP (" + host.musicCount() + ")", music.x, music.y, music.w, music.h), 2, UiKit.INK);\\n'
    '            UiKit.button(g, back, 2, UiKit.INK);\\n'
    '            String st = host.status();\\n'
    '            if (st != null && !st.isEmpty()) UiKit.textC(g, st, 240, 257, 1.25f, UiKit.INK);',
    'options audio buttons render')
u = replace_once(u,
    '            if (imp.hit(x, y)) { delSure = eraseSure = false; host.requestImport(); return; }\\n',
    '            if (imp.hit(x, y)) { delSure = eraseSure = false; host.requestImport(); return; }\\n'
    '            if (sfx.hit(x, y)) { delSure = eraseSure = false; host.requestSfxImport(); return; }\\n'
    '            if (music.hit(x, y)) { delSure = eraseSure = false; host.requestMusicImport(); return; }\\n',
    'options audio button actions')

main.write_text(m)
menu.write_text(u)
assert 'requestSfxImport' in m and 'requestMusicImport' in m
assert 'AssetStore.importAudioZip(this, uri, kind' in m
assert 'SFX ZIP (' in u and 'MUSIC ZIP (' in u
assert 'AUDIO IS NOT IMPLEMENTED YET' not in u
print('Audio ZIP controls and import handlers patched.')
