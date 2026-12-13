package com.mage.isaacnative;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import com.mage.isaacnative.core.CharacterDefinition;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

/**
 * Manages player-imported resource-replacement mods.
 * This is deliberately not advertised as the original game's Lua mod API.
 */
public final class ModManager {
    private static final String PREFS = "isaac_mods";
    private static final long MAX_BYTES = 512L * 1024L * 1024L;
    private static final int MAX_FILES = 50000;

    public static final class ModInfo {
        public final String id;
        public final String name;
        public final boolean enabled;
        ModInfo(String id, String name, boolean enabled) {
            this.id = id; this.name = name; this.enabled = enabled;
        }
    }

    private ModManager() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean isEnabled(Context c, String id) {
        return prefs(c).getBoolean("enabled:" + id, false);
    }

    public static void setEnabled(Context c, String id, boolean enabled) {
        prefs(c).edit().putBoolean("enabled:" + id, enabled).apply();
    }

    public static List<ModInfo> list(Context c) {
        File root = AssetStore.getModsDirectory(c);
        File[] dirs = root.listFiles(File::isDirectory);
        if (dirs == null) return Collections.emptyList();
        Arrays.sort(dirs, Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER));
        List<ModInfo> out = new ArrayList<>();
        for (File dir : dirs) {
            String id = dir.getName();
            out.add(new ModInfo(id, readName(dir, id), isEnabled(c, id)));
        }
        return out;
    }

    public static final class CharacterInfo {
        public final String modId;
        public final CharacterDefinition definition;
        CharacterInfo(String modId, CharacterDefinition definition) {
            this.modId = modId; this.definition = definition;
        }
    }

    /** Finds enabled mods that provide a character.xml and a matching player .anm2. */
    public static List<CharacterInfo> listCharacters(Context c) {
        File root = AssetStore.getModsDirectory(c);
        File[] dirs = root.listFiles(File::isDirectory);
        if (dirs == null) return Collections.emptyList();
        Arrays.sort(dirs, Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER));
        List<CharacterInfo> out = new ArrayList<>();
        out.add(new CharacterInfo("base", CharacterDefinition.isaac()));
        for (File dir : dirs) {
            if (!isEnabled(c, dir.getName())) continue;
            File manifest = new File(dir, "character.xml");
            if (!manifest.isFile()) continue;
            try {
                DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
                f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
                f.setFeature("http://xml.org/sax/features/external-general-entities", false);
                f.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
                f.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
                f.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
                Document d = f.newDocumentBuilder().parse(manifest);
                org.w3c.dom.Element e = d.getDocumentElement();
                String name = attr(e, "name", dir.getName());
                String animation = safeAssetPath(attr(e, "animation", ""));
                String sheet = safeAssetPath(attr(e, "sheet", ""));
                if (animation.isEmpty()) continue;
                File anm = findModGfxFile(dir, animation);
                if (anm == null || !anm.isFile()) continue;
                CharacterDefinition def = new CharacterDefinition(dir.getName(), name,
                    animation, sheet, integer(e, "maxHp", 6), integer(e, "bombs", 1),
                    integer(e, "keys", 1), integer(e, "coins", 0),
                    decimal(e, "damage", 3.5f), decimal(e, "speed", 2.8f),
                    decimal(e, "tearDelay", 10f), decimal(e, "tearSpeed", 6f));
                out.add(new CharacterInfo(dir.getName(), def));
            } catch (Exception ignored) {
                // Invalid optional character manifests are skipped, not allowed to block game launch.
            }
        }
        return out;
    }

    private static String attr(org.w3c.dom.Element e, String key, String fallback) {
        String value = e.getAttribute(key);
        return value == null || value.trim().isEmpty() ? fallback : value.trim();
    }
    private static int integer(org.w3c.dom.Element e, String key, int fallback) {
        try { return Integer.parseInt(e.getAttribute(key)); } catch (Exception ignored) { return fallback; }
    }
    private static float decimal(org.w3c.dom.Element e, String key, float fallback) {
        try { return Float.parseFloat(e.getAttribute(key)); } catch (Exception ignored) { return fallback; }
    }
    private static String safeAssetPath(String raw) {
        if (raw == null) return "";
        String p = raw.replace('\\\\', '/').toLowerCase(Locale.ROOT);
        if (p.startsWith("/") || p.matches("^[a-zA-Z]:.*")) return "";
        for (String part : p.split("/")) if ("..".equals(part)) return "";
        return p;
    }
    private static File findModGfxFile(File dir, String relative) throws IOException {
        String[] candidates = {"resources/gfx/" + relative, "gfx/" + relative};
        for (String candidate : candidates) {
            File f = safeFile(dir, candidate);
            if (f != null && f.isFile()) return f;
        }
        return null;
    }

    private static String readName(File dir, String fallback) {
        File metadata = new File(dir, "metadata.xml");
        if (!metadata.isFile()) return fallback;
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setFeature("http://xml.org/sax/features/external-general-entities", false);
            f.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            f.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            f.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            Document d = f.newDocumentBuilder().parse(metadata);
            NodeList names = d.getElementsByTagName("name");
            if (names.getLength() > 0) {
                String value = names.item(0).getTextContent().trim();
                if (!value.isEmpty()) return value;
            }
        } catch (Exception ignored) {}
        return fallback;
    }

    private static File safeFile(File root, String relative) throws IOException {
        String p = relative.replace('\\', '/');
        if (p.startsWith("/") || p.matches("^[a-zA-Z]:.*")) return null;
        for (String part : p.split("/")) if ("..".equals(part)) return null;
        File f = new File(root, p);
        return f.getCanonicalPath().startsWith(root.getCanonicalPath() + File.separator) ? f : null;
    }

    /** Enabled mods override base sprites; later alphabetical IDs have higher priority. */
    static File findGfxOverride(Context c, String path) {
        File root = AssetStore.getModsDirectory(c);
        File[] dirs = root.listFiles(File::isDirectory);
        if (dirs == null) return null;
        Arrays.sort(dirs, Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER));
        boolean french = "fr".equals(AssetStore.getLanguage(c));
        for (int i = dirs.length - 1; i >= 0; i--) {
            File dir = dirs[i];
            if (!isEnabled(c, dir.getName())) continue;
            String[] candidates = french
                    ? new String[]{"resources.fr/gfx/" + path, "resources/gfx/" + path, "gfx/" + path}
                    : new String[]{"resources/gfx/" + path, "gfx/" + path};
            for (String candidate : candidates) {
                try {
                    File f = safeFile(dir, candidate);
                    if (f != null && f.isFile()) return f;
                } catch (IOException ignored) {}
            }
        }
        return null;
    }

    /** Imports a standalone mod ZIP, merging it with existing mods without touching base resources. */
    public static int importZip(Context c, Uri uri) throws IOException {
        if (uri == null) throw new IOException("No mod ZIP was selected.");
        File live = AssetStore.getModsDirectory(c);
        File stage = new File(c.getFilesDir(), "mods-import-staging");
        File backup = new File(c.getFilesDir(), "mods-import-backup");
        deleteRec(stage);
        deleteRec(backup);
        if (!stage.mkdirs() && !stage.isDirectory()) throw new IOException("Could not create mod staging folder.");
        copyTree(live, stage);

        int files = 0;
        long bytes = 0;
        String stagePrefix = stage.getCanonicalPath() + File.separator;
        boolean hasModFile = false;
        try {
            InputStream opened = c.getContentResolver().openInputStream(uri);
            if (opened == null) throw new IOException("Android could not open the selected mod ZIP.");
            try (InputStream raw = opened;
                 ZipInputStream zin = new ZipInputStream(new BufferedInputStream(raw, 1 << 16))) {
                byte[] buffer = new byte[1 << 16];
                ZipEntry entry;
                while ((entry = zin.getNextEntry()) != null) {
                    if (entry.isDirectory()) continue;
                    if (++files > MAX_FILES) throw new IOException("Mod ZIP contains too many files.");
                    String name = entry.getName().replace('\\', '/');
                    if (name.startsWith("/") || name.matches("^[a-zA-Z]:.*")) throw new IOException("Unsafe path in mod ZIP.");
                    String normalized = name.toLowerCase(Locale.ROOT);
                    if (normalized.startsWith("mods/")) name = name.substring(5);
                    String rel = name.toLowerCase(Locale.ROOT);
                    if (rel.isEmpty() || !rel.contains("/")) {
                        throw new IOException("Mod ZIP must contain a top-level mod folder (for example MyMod/resources/gfx/...).");
                    }
                    File out = new File(stage, rel);
                    if (!out.getCanonicalPath().startsWith(stagePrefix)) throw new IOException("Unsafe path in mod ZIP.");
                    File parent = out.getParentFile();
                    if (parent != null && !parent.mkdirs() && !parent.isDirectory()) throw new IOException("Could not create mod folder.");
                    try (OutputStream os = new FileOutputStream(out)) {
                        int n;
                        while ((n = zin.read(buffer)) != -1) {
                            if (n == 0) continue;
                            bytes += n;
                            if (bytes > MAX_BYTES) throw new IOException("Mod ZIP exceeds the 512 MiB safety limit.");
                            os.write(buffer, 0, n);
                        }
                    }
                    hasModFile = true;
                }
            }
            if (!hasModFile) throw new IOException("No mod files were found in that ZIP.");
            File[] mods = stage.listFiles(File::isDirectory);
            if (mods == null || mods.length == 0) throw new IOException("No mod folder was found.");
            boolean hadOld = live.exists();
            if (hadOld && !live.renameTo(backup)) throw new IOException("Could not preserve existing mods.");
            if (!stage.renameTo(live)) {
                if (hadOld) backup.renameTo(live);
                throw new IOException("Could not activate imported mods; previous mods were preserved.");
            }
            deleteRec(backup);
            return files;
        } catch (IOException | RuntimeException ex) {
            deleteRec(stage);
            if (!live.exists() && backup.exists()) backup.renameTo(live);
            throw ex;
        }
    }

    private static void copyTree(File source, File destination) throws IOException {
        if (source == null || !source.exists()) return;
        if (source.isDirectory()) {
            if (!destination.exists() && !destination.mkdirs()) throw new IOException("Could not copy existing mods.");
            File[] children = source.listFiles();
            if (children != null) for (File child : children) copyTree(child, new File(destination, child.getName()));
        } else {
            File parent = destination.getParentFile();
            if (parent != null && !parent.mkdirs() && !parent.isDirectory()) throw new IOException("Could not copy existing mods.");
            try (InputStream in = new FileInputStream(source); OutputStream out = new FileOutputStream(destination)) {
                byte[] b = new byte[1 << 16]; int n;
                while ((n = in.read(b)) != -1) out.write(b, 0, n);
            }
        }
    }

    private static void deleteRec(File f) {
        if (f == null || !f.exists()) return;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteRec(k);
        f.delete();
    }
}
