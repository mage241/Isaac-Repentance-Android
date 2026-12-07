package com.mage.isaacnative;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import com.mage.isaacnative.core.Anm2;
import com.mage.isaacnative.core.Loader;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Game files live ONLY in the app's private storage (filesDir/res/...), imported by the user from their own
 * extracted-resources zip. All paths are lowercased on import because the .anm2 files reference sheets with
 * inconsistent capitalisation (Windows is case-insensitive, Android is not).
 */
public final class AssetStore implements Loader {
    public interface Progress { void onProgress(int files, String current); }

    private final File gfxRoot;
    private final Map<String, Bitmap> bitmaps = new HashMap<>();

    public AssetStore(Context c) { gfxRoot = gfxRoot(c); }

    static File resRoot(Context c) { return new File(c.getFilesDir(), "res"); }
    static File gfxRoot(Context c) { return new File(resRoot(c), "gfx"); }
    public static boolean isReady(Context c) { return new File(resRoot(c), "ready.txt").exists(); }

    public static void clear(Context c) { deleteRec(resRoot(c)); }

    private static void deleteRec(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteRec(k);
        f.delete();
    }

    // ---- reading -----------------------------------------------------------------

    public Bitmap bitmap(String path) {
        String p = Anm2.normPath(path);
        Bitmap b = bitmaps.get(p);
        if (b == null && !bitmaps.containsKey(p)) {
            File f = new File(gfxRoot, p);
            if (f.exists()) {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inScaled = false;
                o.inPreferredConfig = Bitmap.Config.ARGB_8888;
                b = BitmapFactory.decodeFile(f.getPath(), o);
            }
            bitmaps.put(p, b); // cache misses too (null) so we do not hit the disk every frame
        }
        return b;
    }

    @Override
    public Anm2 anm2(String name) throws Exception {
        String p = Anm2.normPath(name);
        int slash = p.lastIndexOf('/');
        String base = slash < 0 ? "" : p.substring(0, slash);
        File f = new File(gfxRoot, p);
        try (InputStream in = new BufferedInputStream(new FileInputStream(f))) {
            return Anm2.parse(in, base);   // sheet paths inside an anm2 are relative to the anm2's own folder
        }
    }

    // ---- importing -----------------------------------------------------------------

    /** Extracts resources/gfx/** and resources/font/** from the zip into private storage. Never touches anything else. */
    public static int importZip(Context c, Uri uri, Progress cb) throws IOException {
        File root = resRoot(c);
        deleteRec(root);
        root.mkdirs();
        String rootCanon = root.getCanonicalPath() + File.separator;
        int count = 0;
        try (InputStream raw = c.getContentResolver().openInputStream(uri);
             ZipInputStream zin = new ZipInputStream(new BufferedInputStream(raw, 1 << 16))) {
            byte[] buf = new byte[1 << 16];
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                if (e.isDirectory()) continue;
                String name = e.getName().replace('\\', '/').toLowerCase(Locale.ROOT);
                if (!name.startsWith("resources/")) continue;          // skips resources-dlc3.xx/ language packs
                String rel = name.substring("resources/".length());
                if (!(rel.startsWith("gfx/") || rel.startsWith("font/"))) continue;
                File out = new File(root, rel);
                String canon = out.getCanonicalPath();
                if (!canon.startsWith(rootCanon)) continue;             // zip-slip guard
                File parent = out.getParentFile();
                if (parent != null) parent.mkdirs();
                try (OutputStream os = new FileOutputStream(out)) {
                    int n;
                    while ((n = zin.read(buf)) > 0) os.write(buf, 0, n);
                }
                count++;
                if (cb != null && (count % 50 == 0)) cb.onProgress(count, rel);
            }
        }
        if (count == 0) throw new IOException("No resources/gfx files found in this zip.");
        try (OutputStream os = new FileOutputStream(new File(root, "ready.txt"))) {
            os.write(("files=" + count + "\n").getBytes());
        }
        return count;
    }
}
