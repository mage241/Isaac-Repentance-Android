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
 * Game files live ONLY in the app's private storage. Players import resources extracted from their own copy.
 * Imports are staged and validated before replacing the previous working resource set.
 */
public final class AssetStore implements Loader {
    public interface Progress { void onProgress(int files, String current); }

    private static final long MAX_UNCOMPRESSED_BYTES = 1024L * 1024L * 1024L;
    private static final int MAX_FILES = 100000;

    private final File gfxRoot;
    private final Map<String, Bitmap> bitmaps = new HashMap<>();

    public AssetStore(Context c) { gfxRoot = gfxRoot(c); }

    static File resRoot(Context c) { return new File(c.getFilesDir(), "res"); }
    static File gfxRoot(Context c) { return new File(resRoot(c), "gfx"); }
    public static boolean isReady(Context c) { return new File(resRoot(c), "ready.txt").exists(); }

    public static void clear(Context c) {
        deleteRec(resRoot(c));
    }

    private static void deleteRec(File f) {
        if (f == null || !f.exists()) return;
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
            bitmaps.put(p, b);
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
            return Anm2.parse(in, base);
        }
    }

    // ---- importing -----------------------------------------------------------------

    /**
     * Extracts resources/gfx/** and resources/font/** into a temporary directory.
     * The old installation is replaced only after the new archive has been fully read
     * and validated, so a corrupt or unrelated ZIP cannot destroy a working import.
     */
    public static int importZip(Context c, Uri uri, Progress cb) throws IOException {
        if (uri == null) throw new IOException("No ZIP file was selected.");

        File root = resRoot(c);
        File stage = new File(c.getFilesDir(), "res-import-staging");
        File backup = new File(c.getFilesDir(), "res-import-backup");
        deleteRec(stage);
        deleteRec(backup);
        if (!stage.mkdirs() && !stage.isDirectory()) {
            throw new IOException("Could not create temporary import folder.");
        }

        int count = 0;
        int gfxCount = 0;
        long totalBytes = 0;
        String stageCanon = stage.getCanonicalPath() + File.separator;

        try {
            InputStream opened = c.getContentResolver().openInputStream(uri);
            if (opened == null) throw new IOException("Android could not open the selected ZIP.");
            try (InputStream raw = opened;
                 ZipInputStream zin = new ZipInputStream(new BufferedInputStream(raw, 1 << 16))) {
                byte[] buf = new byte[1 << 16];
                ZipEntry e;
                while ((e = zin.getNextEntry()) != null) {
                    if (e.isDirectory()) continue;
                    if (++count > MAX_FILES) throw new IOException("ZIP contains too many files.");

                    String name = e.getName().replace('\\\\', '/').toLowerCase(Locale.ROOT);
                    if (!name.startsWith("resources/")) continue;
                    String rel = name.substring("resources/".length());
                    boolean isGfx = rel.startsWith("gfx/");
                    boolean isFont = rel.startsWith("font/");
                    if (!isGfx && !isFont) continue;

                    File out = new File(stage, rel);
                    String canon = out.getCanonicalPath();
                    if (!canon.startsWith(stageCanon)) {
                        throw new IOException("Unsafe path in ZIP: " + e.getName());
                    }
                    File parent = out.getParentFile();
                    if (parent != null && !parent.mkdirs() && !parent.isDirectory()) {
                        throw new IOException("Could not create folder for " + rel);
                    }

                    try (OutputStream os = new FileOutputStream(out)) {
                        int n;
                        while ((n = zin.read(buf)) != -1) {
                            if (n == 0) continue;
                            totalBytes += n;
                            if (totalBytes > MAX_UNCOMPRESSED_BYTES) {
                                throw new IOException("Extracted resources exceed the 1 GiB safety limit.");
                            }
                            os.write(buf, 0, n);
                        }
                    }
                    if (isGfx) gfxCount++;
                    if (cb != null && ((gfxCount + count) % 50 == 0)) cb.onProgress(gfxCount, rel);
                }
            }

            if (gfxCount == 0) {
                throw new IOException("No resources/gfx files found. Select the ZIP containing the extracted resources/ folder.");
            }

            try (OutputStream os = new FileOutputStream(new File(stage, "ready.txt"))) {
                os.write(("files=" + gfxCount + "\\n").getBytes("UTF-8"));
            }

            // Same-filesystem renames keep the previous import recoverable until the new one is in place.
            boolean hadOld = root.exists();
            if (hadOld && !root.renameTo(backup)) {
                throw new IOException("Could not preserve the previous imported resources.");
            }
            if (!stage.renameTo(root)) {
                if (hadOld) backup.renameTo(root);
                throw new IOException("Could not activate the new resources. Your previous import was preserved.");
            }
            deleteRec(backup);
            return gfxCount;
        } catch (IOException | RuntimeException ex) {
            deleteRec(stage);
            if (!root.exists() && backup.exists()) backup.renameTo(root);
            throw ex;
        }
    }
}
