package com.mage.isaacnative;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import com.mage.isaacnative.core.Anm2;
import com.mage.isaacnative.core.Loader;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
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

    /** Maximum total uncompressed payload accepted from the player's resource ZIP: 3 GiB. */
    public static final long MAX_UNCOMPRESSED_BYTES = 3L * 1024L * 1024L * 1024L;
    private static final int MAX_FILES = 100000;
    private static final String PREFS = "isaac_settings";
    private static final String PREF_LANGUAGE = "language";

    private final Context appContext;
    private final File root;
    private final File[] gfxRoots;
    private final File[] frenchGfxRoots;
    private final Map<String, Bitmap> bitmaps = new HashMap<>();
    private final String language;

    public AssetStore(Context c) {
        appContext = c.getApplicationContext();
        root = resRoot(c);
        // Repentance+ resources are layered over Repentance and base Rebirth resources.
        // Search newest DLC first, then fall back to older shared files.
        gfxRoots = new File[]{
                new File(new File(root, "resources-dlc4"), "gfx"),
                new File(new File(root, "resources-dlc3"), "gfx"),
                new File(new File(root, "resources"), "gfx"),
                new File(root, "gfx") // legacy prototype import
        };
        frenchGfxRoots = new File[]{
                new File(new File(root, "resources-dlc4.fr"), "gfx"),
                new File(new File(root, "resources-dlc3.fr"), "gfx"),
                new File(new File(root, "resources.fr"), "gfx")
        };
        language = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(PREF_LANGUAGE, "en");
    }

    static File resRoot(Context c) { return new File(c.getFilesDir(), "res"); }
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
            String[] frenchRoots = {"resources-dlc4.fr", "resources-dlc3.fr", "resources.fr"};
            for (String folder : frenchRoots) {
                File candidate = new File(new File(base, folder), p);
                if (candidate.isFile()) return candidate;
            }
        }
        String[] gameRoots = {"resources-dlc4", "resources-dlc3", "resources"};
        for (String folder : gameRoots) {
            File candidate = new File(new File(base, folder), p);
            if (candidate.isFile()) return candidate;
        }
        // Compatibility with imports created by the earlier prototype.
        File legacy = new File(base, p);
        return legacy.isFile() ? legacy : null;
    }

    public static File getModsDirectory(Context c) {
        return new File(resRoot(c), "mods");
    }

    /** Returns an imported audio folder without exposing any path outside the private resource root. */
    public static File audioDirectory(Context c, String folder) {
        if (!"sfx".equals(folder) && !"music".equals(folder)) return null;
        File dir = new File(new File(resRoot(c), "resources"), folder);
        return dir.isDirectory() ? dir : null;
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
            for (File directory : frenchGfxRoots) {
                File localized = new File(directory, p);
                if (localized.isFile()) return localized;
            }
        }
        for (File directory : gfxRoots) {
            File normal = new File(directory, p);
            if (normal.isFile()) return normal;
        }
        return null;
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
        return getResourceFile(appContext, path, true);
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

    /** Imports a separate SFX or music archive without touching graphics, mods, or saves.
     * Also preserves the original sounds.xml/music.xml catalog when the selected archive
     * contains it, because those catalogs map in-game events/stages to the imported files.
     */
    public static int importAudioZip(Context c, Uri uri, String kind, Progress cb) throws IOException {
        if (uri == null) throw new IOException("No audio ZIP was selected.");
        if (!"sfx".equals(kind) && !"music".equals(kind)) throw new IOException("Unknown audio pack type.");
        File stage = new File(c.getFilesDir(), "audio-import-" + kind);
        deleteRec(stage);
        File audioStage = new File(stage, "audio");
        if (!audioStage.mkdirs() && !audioStage.isDirectory()) throw new IOException("Could not create audio staging folder.");
        File metadataStage = new File(stage, "metadata.xml");
        String metadataName = "sfx".equals(kind) ? "sounds.xml" : "music.xml";
        int count = 0;
        long bytes = 0;
        boolean fsbFound = false;
        String stageCanon = audioStage.getCanonicalPath() + File.separator;
        try {
            InputStream opened = c.getContentResolver().openInputStream(uri);
            if (opened == null) throw new IOException("Android could not open the selected ZIP.");
            try (InputStream raw = opened;
                 ZipInputStream zin = new ZipInputStream(new BufferedInputStream(raw, 1 << 16))) {
                byte[] buf = new byte[1 << 16];
                ZipEntry entry;
                while ((entry = zin.getNextEntry()) != null) {
                    if (entry.isDirectory()) continue;
                    String original = entry.getName().replace('\\', '/');
                    String lower = original.toLowerCase(Locale.ROOT);
                    if (lower.endsWith(".fsb")) { fsbFound = true; continue; }
                    String basename = original.substring(original.lastIndexOf('/') + 1);
                    if (metadataName.equalsIgnoreCase(basename)) {
                        if (!metadataStage.isFile()) {
                            try (OutputStream os = new FileOutputStream(metadataStage)) {
                                int n;
                                while ((n = zin.read(buf)) != -1) {
                                    if (n == 0) continue;
                                    if (n > MAX_UNCOMPRESSED_BYTES - bytes) throw new IOException("Audio ZIP exceeds the 3 GiB extraction limit.");
                                    bytes += n;
                                    os.write(buf, 0, n);
                                }
                            }
                        }
                        continue;
                    }
                    String prefix = "resources/" + kind + "/";
                    String shortPrefix = kind + "/";
                    String relative;
                    if (lower.startsWith(prefix)) relative = original.substring(prefix.length());
                    else if (lower.startsWith(shortPrefix)) relative = original.substring(shortPrefix.length());
                    else {
                        // Also accept archives containing only audio files under a wrapper folder.
                        int marker = lower.lastIndexOf("/" + kind + "/");
                        if (marker >= 0) relative = original.substring(marker + kind.length() + 2);
                        else if (original.indexOf('/') < 0) relative = original;
                        else continue;
                    }
                    String ext = relative.toLowerCase(Locale.ROOT);
                    boolean supported = "sfx".equals(kind)
                        ? (ext.endsWith(".wav") || ext.endsWith(".ogg"))
                        : (ext.endsWith(".ogg") || ext.endsWith(".mp3") || ext.endsWith(".wav"));
                    if (!supported) continue;
                    relative = safeRelative(relative);
                    if (relative == null || relative.isEmpty()) throw new IOException("Unsafe audio path: " + original);
                    File out = new File(audioStage, relative);
                    if (!out.getCanonicalPath().startsWith(stageCanon)) throw new IOException("Unsafe audio path: " + original);
                    File parent = out.getParentFile();
                    if (parent != null && !parent.mkdirs() && !parent.isDirectory()) throw new IOException("Could not create audio folder.");
                    try (OutputStream os = new FileOutputStream(out)) {
                        int n;
                        while ((n = zin.read(buf)) != -1) {
                            if (n == 0) continue;
                            if (n > MAX_UNCOMPRESSED_BYTES - bytes) throw new IOException("Audio ZIP exceeds the 3 GiB extraction limit.");
                            bytes += n;
                            os.write(buf, 0, n);
                        }
                    }
                    count++;
                    if (cb != null && count % 25 == 0) cb.onProgress(count, relative);
                }
            }
            if (count == 0) {
                if (fsbFound) throw new IOException("FSB soundbanks cannot be played directly on Android. Extract the bank into individual WAV/OGG samples, then import those files.");
                String formats = "sfx".equals(kind) ? "WAV/OGG" : "OGG/MP3/WAV";
                throw new IOException("No supported " + kind + " audio files found. Expected a " + kind + "/ folder with " + formats + " files.");
            }
            File resources = new File(resRoot(c), "resources");
            File destination = new File(resources, kind);
            if (!destination.mkdirs() && !destination.isDirectory()) throw new IOException("Could not create installed audio folder.");
            copyTree(audioStage, destination);
            // Metadata is optional, but when supplied it must live beside resources/sfx
            // and resources/music (not inside those folders) for GameAudio to resolve it.
            if (metadataStage.isFile()) {
                if (!resources.mkdirs() && !resources.isDirectory()) throw new IOException("Could not create resources folder.");
                File target = new File(resources, metadataName);
                try (InputStream in = new BufferedInputStream(new FileInputStream(metadataStage));
                     OutputStream out = new BufferedOutputStream(new FileOutputStream(target))) {
                    byte[] buffer = new byte[1 << 16];
                    int n;
                    while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
                }
            }
            return count;
        } finally {
            deleteRec(stage);
        }
    }

    private static void copyTree(File from, File to) throws IOException {
        File[] children = from.listFiles();
        if (children == null) return;
        for (File child : children) {
            File target = new File(to, child.getName());
            if (child.isDirectory()) {
                if (!target.mkdirs() && !target.isDirectory()) throw new IOException("Could not create " + target.getName());
                copyTree(child, target);
            } else {
                try (InputStream in = new BufferedInputStream(new FileInputStream(child));
                     OutputStream out = new FileOutputStream(target)) {
                    byte[] buffer = new byte[1 << 16];
                    int n;
                    while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
                }
            }
        }
    }

    public static int importedAudioCount(Context c, String kind) {
        File dir = audioDirectory(c, kind);
        return countFiles(dir);
    }

    private static int countFiles(File dir) {
        if (dir == null || !dir.isDirectory()) return 0;
        int total = 0;
        File[] children = dir.listFiles();
        if (children != null) for (File child : children) total += child.isDirectory() ? countFiles(child) : 1;
        return total;
    }

    /**
     * Imports base Rebirth resources plus Repentance (DLC3), Repentance+ (DLC4),
     * optional French resource roots, and mods. DLC4 files override DLC3, which
     * override base resources at lookup time. The archive is staged atomically.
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
        int baseGfxCount = 0;
        int dlc3GfxCount = 0;
        int dlc4GfxCount = 0;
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
                    if (normalized.startsWith("resources-dlc4.fr/")) prefix = "resources-dlc4.fr/";
                    else if (normalized.startsWith("resources-dlc3.fr/")) prefix = "resources-dlc3.fr/";
                    else if (normalized.startsWith("resources.fr/")) prefix = "resources.fr/";
                    else if (normalized.startsWith("resources-dlc4/")) prefix = "resources-dlc4/";
                    else if (normalized.startsWith("resources-dlc3/")) prefix = "resources-dlc3/";
                    else if (normalized.startsWith("resources/")) prefix = "resources/";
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
                            if (n > MAX_UNCOMPRESSED_BYTES - totalBytes) {
                                throw new IOException("Extracted data exceeds the 3 GiB safety limit.");
                            }
                            totalBytes += n;
                            os.write(buf, 0, n);
                        }
                    }

                    if (normalized.startsWith("resources/gfx/")) baseGfxCount++;
                    else if (normalized.startsWith("resources-dlc3/gfx/")) dlc3GfxCount++;
                    else if (normalized.startsWith("resources-dlc4/gfx/")) dlc4GfxCount++;
                    if (normalized.startsWith("resources.fr/")
                            || normalized.startsWith("resources-dlc3.fr/")
                            || normalized.startsWith("resources-dlc4.fr/")) frenchCount++;
                    if (prefix.equals("mods/")) modCount++;
                    if (cb != null && fileCount % 50 == 0) cb.onProgress(fileCount, relative);
                }
            }

            if (baseGfxCount + dlc3GfxCount + dlc4GfxCount == 0) {
                throw new IOException("No game graphics found. Include resources/gfx and the extracted resources-dlc3/resources-dlc4 folders when available.");
            }

            try (OutputStream os = new FileOutputStream(new File(stage, "ready.txt"))) {
                String summary = "files=" + fileCount + "\nbase_gfx=" + baseGfxCount
                        + "\ndlc3_gfx=" + dlc3GfxCount + "\ndlc4_gfx=" + dlc4GfxCount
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
