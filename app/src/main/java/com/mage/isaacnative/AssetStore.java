package com.mage.isaacnative;

import android.content.Context;
import android.content.SharedPreferences;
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
 * Private, player-supplied game resources. The importer keeps base resources,
 * optional resources.fr localization data, and optional mods in one atomic install.
 * No game data is bundled with the application.
 */
public final class AssetStore implements Loader {
    public interface Progress { void onProgress(int files, String current); }

    private static final long MAX_UNCOMPRESSED_BYTES = 1024L * 1024L * 1024L;
    private static final int MAX_FILES = 100000;
    private static final String PREFS = "isaac_settings";
    private static final String PREF_LANGUAGE = "language";

    private final Context appContext;
    private final File root;
    private final File gfxRoot;
    private final File frenchGfxRoot;
    private final Map<String, Bitmap> bitmaps = new HashMap<>();
    private final String language;

    public AssetStore(Context c) {
        appContext = c.getApplicationContext();
        root = resRoot(c);
        // Keep compatibility with the earlier working import format (res/gfx).
        File modern = new File(new File(root, "resources"), "gfx");
        gfxRoot = modern.isDirectory() ? modern : new File(root, "gfx");
        frenchGfxRoot = new File(new File(root, "resources.fr"), "gfx");
        language = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(PREF_LANGUAGE, "en");
    }

    static File resRoot(Context c) { return new File(c.getFilesDir(), "res"); }
    static File getModsDirectory(Context c) { return new File(resRoot(c), "mods"); }
    static String getLanguage(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(PREF_LANGUAGE, "en");
    }
    static File gfxRoot(Context c) { return new File(new File(resRoot(c), "resources"), "gfx"); }
    public static boolean isReady(Context c) { return new File(resRoot(c), "ready.txt").isFile(); }

    public static void setLanguage(Context c, String code) {
        String safe = "fr".equalsIgnoreCase(code) ? "fr" : "en";
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(PREF_LANGUAGE, safe).apply();
    }

    public static String getLanguage(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(PREF_LANGUAGE, "en");
    }

    public static File getResourceFile(Context c, String relativePath, boolean localized) {
        String p = safeRelative(relativePath);
        if (p == null) return null;
        File base = resRoot(c);
        if (localized && "fr".equals(getLanguage(c))) {
            File fr = new File(new File(base, "resources.fr"), p);
            if (fr.isFile()) return fr;
        }
        File standard = new File(new File(base, "resources"), p);
        if (standard.isFile()) return standard;
        // Compatibility with imports created by the earlier prototype.
        File legacy = new File(base, p);
        return legacy.isFile() ? legacy : null;
    }

    public static File getModsDirectory(Context c) {
        return new File(resRoot(c), "mods");
    }

    public static void clear(Context c) { deleteRec(resRoot(c)); }

    private static void deleteRec(File f) {
        if (f == null || !f.exists()) return;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteRec(k);
        f.delete();
    }

    private static String safeRelative(String raw) {
        if (raw == null) return null;
        String p = raw.replace('\\', '/');
        if (p.startsWith("/") || p.matches("^[a-zA-Z]:.*")) return null;
        String[] parts = p.split("/");
        for (String part : parts) if ("..".equals(part)) return null;
        return p;
    }

    private File findGfx(String path) {
        String p = Anm2.normPath(path);
        File modOverride = ModManager.findGfxOverride(appContext, p);
        if (modOverride != null) return modOverride;
        if ("fr".equals(language)) {
            File localized = new File(frenchGfxRoot, p);
            if (localized.isFile()) return localized;
        }
        File normal = new File(gfxRoot, p);
        return normal.isFile() ? normal : null;
    }

    // ---- resource loading ------------------------------------------------------------

    public Bitmap bitmap(String path) {
        String p = Anm2.normPath(path);
        if (bitmaps.containsKey(p)) return bitmaps.get(p);
        File f = findGfx(p);
        Bitmap b = null;
        if (f != null) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inScaled = false;
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            b = BitmapFactory.decodeFile(f.getPath(), o);
        }
        bitmaps.put(p, b);
        return b;
    }

    @Override
    public File resourceFile(String path) {
        if (path == null || path.isEmpty()) return null;
        String safe = path.replace((char) 92, '/');
        if (safe.startsWith("/") || safe.matches("^[a-zA-Z]:.*")) return null;
        for (String part : safe.split("/")) if ("..".equals(part)) return null;
        File base = new File(root, "resources");
        File file = new File(base, safe);
        try {
            String canonicalBase = base.getCanonicalPath() + File.separator;
            String canonicalFile = file.getCanonicalPath();
            return canonicalFile.startsWith(canonicalBase) && file.isFile() ? file : null;
        } catch (IOException ignored) {
            return null;
        }
    }

    @Override
    public Anm2 anm2(String name) throws Exception {
        String p = Anm2.normPath(name);
        File f = findGfx(p);
        if (f == null) throw new IOException("Missing animation resource: " + p);
        int slash = p.lastIndexOf('/');
        String base = slash < 0 ? "" : p.substring(0, slash);
        try (InputStream in = new BufferedInputStream(new FileInputStream(f))) {
            return Anm2.parse(in, base);
        }
    }

    // ---- importing --------------------------------------------------------------------

    /**
     * Imports every file beneath resources/, resources.fr/, and mods/ from the selected
     * ZIP. The archive is staged and validated before replacing the previous install.
     * Expected layout: resources/gfx/...; optional resources.fr/... and mods/<mod>/....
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

        int fileCount = 0;
        int gfxCount = 0;
        int frenchCount = 0;
        int modCount = 0;
        long totalBytes = 0;
        String stageCanon = stage.getCanonicalPath() + File.separator;

        try {
            InputStream opened = c.getContentResolver().openInputStream(uri);
            if (opened == null) throw new IOException("Android could not open the selected ZIP.");
            try (InputStream raw = opened;
                 ZipInputStream zin = new ZipInputStream(new BufferedInputStream(raw, 1 << 16))) {
                byte[] buf = new byte[1 << 16];
                ZipEntry entry;
                while ((entry = zin.getNextEntry()) != null) {
                    if (entry.isDirectory()) continue;
                    if (++fileCount > MAX_FILES) throw new IOException("ZIP contains too many files.");

                    String original = entry.getName().replace('\\', '/');
                    String normalized = original.toLowerCase(Locale.ROOT);
                    String prefix;
                    if (normalized.startsWith("resources/")) prefix = "resources/";
                    else if (normalized.startsWith("resources.fr/")) prefix = "resources.fr/";
                    else if (normalized.startsWith("mods/")) prefix = "mods/";
                    else continue;

                    String relative = safeRelative(normalized);
                    if (relative == null || relative.isEmpty()) {
                        throw new IOException("Unsafe path in ZIP: " + original);
                    }
                    File out = new File(stage, relative);
                    String canonical = out.getCanonicalPath();
                    if (!canonical.startsWith(stageCanon)) {
                        throw new IOException("Unsafe path in ZIP: " + original);
                    }
                    File parent = out.getParentFile();
                    if (parent != null && !parent.mkdirs() && !parent.isDirectory()) {
                        throw new IOException("Could not create folder for " + relative);
                    }

                    try (OutputStream os = new FileOutputStream(out)) {
                        int n;
                        while ((n = zin.read(buf)) != -1) {
                            if (n == 0) continue;
                            totalBytes += n;
                            if (totalBytes > MAX_UNCOMPRESSED_BYTES) {
                                throw new IOException("Extracted data exceeds the 1 GiB safety limit.");
                            }
                            os.write(buf, 0, n);
                        }
                    }

                    if (normalized.startsWith("resources/gfx/")) gfxCount++;
                    else if (normalized.startsWith("resources.fr/")) frenchCount++;
                    else if (prefix.equals("mods/")) modCount++;
                    if (cb != null && fileCount % 50 == 0) cb.onProgress(fileCount, relative);
                }
            }

            if (gfxCount == 0) {
                throw new IOException("No resources/gfx files found. Choose the ZIP containing your extracted base resources.");
            }

            try (OutputStream os = new FileOutputStream(new File(stage, "ready.txt"))) {
                String summary = "files=" + fileCount + "\nbase_gfx=" + gfxCount
                        + "\nfrench_files=" + frenchCount + "\nmod_files=" + modCount + "\n";
                os.write(summary.getBytes("UTF-8"));
            }

            boolean hadOld = root.exists();
            if (hadOld && !root.renameTo(backup)) {
                throw new IOException("Could not preserve the previous imported resources.");
            }
            if (!stage.renameTo(root)) {
                if (hadOld) backup.renameTo(root);
                throw new IOException("Could not activate the new resources. Your previous import was preserved.");
            }
            deleteRec(backup);
            return fileCount;
        } catch (IOException | RuntimeException ex) {
            deleteRec(stage);
            if (!root.exists() && backup.exists()) backup.renameTo(root);
            throw ex;
        }
    }
}
