package com.mage.isaacnative;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.SoundPool;
import com.mage.isaacnative.core.Anm2;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Audio is resolved from the imported Repentance+ resource catalog.
 * sounds.xml maps sound names to WAV samples; music.xml maps stage tracks to OGG paths.
 * No game audio is bundled in the APK.
 */
final class GameAudio {
    private final SoundPool sounds;
    private final Map<String, Integer> soundIds = new HashMap<>();
    private final Map<String, String> soundFiles = new HashMap<>();
    private final Set<Integer> readySoundIds = Collections.synchronizedSet(new HashSet<Integer>());
    private final List<String> pendingSounds = Collections.synchronizedList(new ArrayList<String>());
    private final List<MusicTrack> musicTracks = new ArrayList<>();
    private final File resourcesRoot;
    private MediaPlayer music;
    private int musicFloor = -1;
    private boolean musicBoss;
    private boolean released;

    private static final class MusicTrack {
        final String name, path, intro;
        MusicTrack(String name, String path, String intro) {
            this.name = name == null ? "" : name.toLowerCase(Locale.ROOT);
            this.path = path == null ? "" : path;
            this.intro = intro == null ? "" : intro;
        }
    }

    GameAudio(Context context) {
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
        sounds = new SoundPool.Builder().setMaxStreams(16).setAudioAttributes(attrs).build();
        sounds.setOnLoadCompleteListener((pool, sampleId, status) -> {
            if (status != 0) return;
            readySoundIds.add(sampleId);
            synchronized (pendingSounds) {
                for (int i = pendingSounds.size() - 1; i >= 0; i--) {
                    String key = pendingSounds.get(i);
                    Integer id = soundIds.get(key);
                    if (id != null && id == sampleId) {
                        pendingSounds.remove(i);
                        sounds.play(sampleId, 0.85f, 0.85f, 1, 0, 1f);
                    }
                }
            }
        });

        File resources = new File(AssetStore.resRoot(context), "resources");
        resourcesRoot = resources;
        loadSoundCatalog(resources);
        loadMusicCatalog(resources);
    }

    private static List<Element> children(Element parent, String tag) {
        List<Element> out = new ArrayList<>();
        if (parent == null) return out;
        NodeList list = parent.getChildNodes();
        for (int i = 0; i < list.getLength(); i++) {
            Node n = list.item(i);
            if (n instanceof Element && tag.equalsIgnoreCase(((Element) n).getTagName())) out.add((Element) n);
        }
        return out;
    }

    private static String attr(Element e, String name) {
        if (e == null) return "";
        if (e.hasAttribute(name)) return e.getAttribute(name).trim();
        org.w3c.dom.NamedNodeMap attrs = e.getAttributes();
        for (int i = 0; i < attrs.getLength(); i++) {
            Node n = attrs.item(i);
            if (name.equalsIgnoreCase(n.getNodeName())) return n.getNodeValue().trim();
        }
        return "";
    }

    private static Element parseXml(File file) {
        if (file == null || !file.isFile()) return null;
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setFeature("http://xml.org/sax/features/external-general-entities", false);
            f.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            f.setXIncludeAware(false);
            f.setExpandEntityReferences(false);
            return f.newDocumentBuilder().parse(file).getDocumentElement();
        } catch (Exception ignored) { return null; }
    }

    private void loadSoundCatalog(File resources) {
        Element root = parseXml(new File(resources, "sounds.xml"));
        if (root == null) return;
        Map<String, String[]> aliases = soundAliases();
        for (Element sound : children(root, "sound")) {
            String name = normalize(attr(sound, "name"));
            if (name.isEmpty()) continue;
            List<File> samples = new ArrayList<>();
            for (Element sample : children(sound, "sample")) {
                File file = resolveAudio(resources, attr(sample, "path"), "sfx");
                if (file != null && file.isFile()) samples.add(file);
            }
            if (samples.isEmpty()) continue;
            File sample = samples.get(0);
            for (Map.Entry<String, String[]> entry : aliases.entrySet()) {
                if (soundIds.containsKey(entry.getKey())) continue;
                if (matches(name, entry.getValue())) loadSample(entry.getKey(), sample);
            }
        }
        // Some resource extracts omit sounds.xml. Keep a conservative filename fallback
        // so audio remains usable with older or incomplete imports.
        // Always fill gaps from the real imported SFX directory. A partially matching
        // sounds.xml must not prevent the remaining gameplay events from getting audio.
        List<File> files = filesUnder(new File(resources, "sfx"));
        for (Map.Entry<String, String[]> entry : aliases.entrySet()) {
            if (!soundIds.containsKey(entry.getKey())) {
                File best = bestMatch(files, entry.getValue());
                if (best != null) loadSample(entry.getKey(), best);
            }
        }
    }

    private void loadMusicCatalog(File resources) {
        File xml = new File(resources, "music.xml");
        if (!xml.isFile()) xml = new File(new File(resources, "content"), "music.xml");
        Element root = parseXml(xml);
        if (root == null) {
            // Fallback for nonstandard extracts: retain the real imported OGG files.
            for (File file : filesUnder(new File(resources, "music"))) {
                // relativeTo already includes the leading "music/" directory.
                musicTracks.add(new MusicTrack(file.getName(), relativeTo(resources, file), ""));
            }
            return;
        }
        for (Element track : children(root, "track")) {
            String name = attr(track, "name");
            String path = attr(track, "path");
            String intro = attr(track, "intro");
            if (!path.isEmpty() || !intro.isEmpty()) musicTracks.add(new MusicTrack(name, path, intro));
        }
        // Some Repentance+ exports omit or partially populate music.xml. Add any
        // imported OGG tracks not already listed so the game still has real music.
        Set<String> known = new HashSet<>();
        for (MusicTrack t : musicTracks) {
            if (!t.path.isEmpty()) known.add(t.path.toLowerCase(Locale.ROOT));
            if (!t.intro.isEmpty()) known.add(t.intro.toLowerCase(Locale.ROOT));
        }
        for (File file : filesUnder(new File(resources, "music"))) {
            String relative = relativeTo(resources, file);
            if (known.add(relative.toLowerCase(Locale.ROOT)))
                musicTracks.add(new MusicTrack(file.getName(), relative, ""));
        }
    }

    private static String relativeTo(File root, File file) {
        String a = root.getAbsolutePath(), b = file.getAbsolutePath();
        return b.startsWith(a + File.separator) ? b.substring(a.length() + 1).replace(File.separatorChar, '/') : file.getName();
    }

    private static File resolveAudio(File resources, String raw, String folder) {
        if (raw == null || raw.trim().isEmpty()) return null;
        // Preserve the case used by the original XML: Android's filesystem is case-sensitive.
        String p = raw.trim().replace('\\', '/');
        while (p.startsWith("/")) p = p.substring(1);
        String lower = p.toLowerCase(Locale.ROOT);
        if (lower.contains("../")) return null;
        File direct = new File(resources, p);
        if (direct.isFile()) return direct;
        File underFolder = new File(new File(resources, folder), p);
        if (underFolder.isFile()) return underFolder;
        if ("music".equals(folder)) {
            File underMusic = new File(new File(resources, "music"), p);
            if (underMusic.isFile()) return underMusic;
        }
        // Some resource XML uses path casing that differs from the extracted archive.
        for (File candidate : filesUnder(new File(resources, folder))) {
            if (relativeTo(new File(resources, folder), candidate).equalsIgnoreCase(p)
                    || relativeTo(resources, candidate).equalsIgnoreCase(p)) return candidate;
        }
        return null;
    }

    private void loadSample(String key, File file) {
        if (file == null || !file.isFile() || soundIds.containsKey(key)) return;
        String absolute = file.getAbsolutePath();
        for (Map.Entry<String, String> loaded : soundFiles.entrySet()) {
            if (absolute.equals(loaded.getValue())) {
                soundIds.put(key, soundIds.get(loaded.getKey()));
                soundFiles.put(key, absolute);
                return;
            }
        }
        try {
            int id = sounds.load(absolute, 1);
            soundIds.put(key, id);
            soundFiles.put(key, absolute);
        } catch (RuntimeException ignored) { }
    }

    private static String normalize(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT)
                .replace('_', ' ').replace('-', ' ').replaceAll("[^a-z0-9 ]", " ")
                .replaceAll("\\s+", " ").trim();
    }

    private static boolean matches(String name, String[] aliases) {
        for (String alias : aliases) {
            String a = normalize(alias);
            if (!a.isEmpty() && (name.equals(a) || name.contains(a))) return true;
        }
        return false;
    }

    private static Map<String, String[]> soundAliases() {
        Map<String, String[]> m = new HashMap<>();
        m.put("shoot", new String[]{"tear fire", "tear shoot", "tear shot", "isaac tear"});
        m.put("player_damage", new String[]{"isaac hurt", "player hurt", "hurt grunt", "baby hurt"});
        m.put("enemy_hit", new String[]{"monster hurt", "monster hit", "enemy hit", "demon hit"});
        m.put("enemy_death", new String[]{"monster grunt", "monster death", "enemy death", "death burst"});
        m.put("bomb", new String[]{"bomb fuse", "bomb tick"});
        m.put("explosion", new String[]{"bomb explosion", "explosion"});
        m.put("pickup", new String[]{"coin pickup", "penny pickup", "key pickup", "heart pickup", "soul pickup", "pickup"});
        m.put("item", new String[]{"item raise", "item get", "item pickup", "power up"});
        m.put("door", new String[]{"door heavy open", "metal door open", "door open"});
        m.put("clear", new String[]{"door heavy open", "metal door open", "door open"});
        m.put("active_item", new String[]{"item raise", "item use"});
        m.put("boss_jump", new String[]{"monstros lung charge", "monstro jump"});
        m.put("boss_spit", new String[]{"monstros lung barf", "monstro spit"});
        return m;
    }

    private static List<File> filesUnder(File root) {
        if (root == null || !root.isDirectory()) return Collections.emptyList();
        List<File> out = new ArrayList<>();
        collect(root, out);
        return out;
    }

    private static void collect(File dir, List<File> out) {
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File f : children) {
            if (f.isDirectory()) collect(f, out);
            else {
                String n = f.getName().toLowerCase(Locale.ROOT);
                if (n.endsWith(".wav") || n.endsWith(".ogg") || n.endsWith(".mp3")) out.add(f);
            }
        }
    }

    private static File bestMatch(List<File> files, String... hints) {
        File best = null;
        int bestScore = 0;
        for (File f : files) {
            String name = normalize(f.getName());
            int score = 0;
            for (String hint : hints) {
                String h = normalize(hint);
                if (name.equals(h + " wav") || name.equals(h + " ogg")) score += 12;
                else if (name.contains(h)) score += Math.max(2, h.length());
            }
            if (score > bestScore) { bestScore = score; best = f; }
        }
        return best;
    }

    void play(String event) {
        if (released) return;
        Integer id = soundIds.get(event);
        if (id == null) return;
        if (readySoundIds.contains(id)) sounds.play(id, 0.85f, 0.85f, 1, 0, 1f);
        else pendingSounds.add(event);
    }

    void updateMusic(int floorNo, boolean bossActive) {
        if (released || (musicFloor == floorNo && musicBoss == bossActive)) return;
        File track = chooseMusic(floorNo, bossActive);
        if (track == null) return;
        musicFloor = floorNo;
        musicBoss = bossActive;
        stopMusic();
        try {
            MediaPlayer next = new MediaPlayer();
            next.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            next.setDataSource(track.getAbsolutePath());
            next.setLooping(true);
            next.setOnPreparedListener(mp -> {
                if (!released && music == mp) mp.start();
                else mp.release();
            });
            next.setOnErrorListener((mp, what, extra) -> { mp.release(); if (music == mp) music = null; return true; });
            music = next;
            next.prepareAsync();
        } catch (IOException | RuntimeException ignored) {
            stopMusic();
        }
    }

    private File chooseMusic(int floorNo, boolean boss) {
        if (musicTracks.isEmpty()) return null;
        String[] stageHints = {
            "basement", "caves", "depths", "womb", "cathedral",
            "sheol", "chest", "dark room", "corpse", "home"
        };
        String[] bossHints = {"boss", "mother", "beast", "mega satan"};
        if (boss) {
            for (MusicTrack t : musicTracks) {
                if (matches(t.name, bossHints)) {
                    File f = resolveAudio(resourcesRoot, t.path, "music");
                    if (f != null && f.isFile()) return f;
                }
            }
        }
        String stage = stageHints[Math.min(Math.max(0, floorNo / 2), stageHints.length - 1)];
        MusicTrack selected = null;
        for (MusicTrack t : musicTracks) {
            if (matches(t.name, new String[]{stage})) { selected = t; break; }
        }
        if (selected == null) {
            for (MusicTrack t : musicTracks) {
                if (matches(t.name, new String[]{"diptera sonata", "the calm", "basement"})) { selected = t; break; }
            }
        }
        if (selected == null && !musicTracks.isEmpty()) selected = musicTracks.get(0);
        if (selected == null) return null;
        File f = resolveAudio(resourcesRoot, selected.path, "music");
        if (f == null || !f.isFile()) f = resolveAudio(resourcesRoot, selected.intro, "music");
        return f != null && f.isFile() ? f : null;
    }


    private void stopMusic() {
        if (music != null) {
            try { music.stop(); } catch (IllegalStateException ignored) { }
            music.release();
            music = null;
        }
    }

    boolean isReleased() { return released; }

    void release() {
        if (released) return;
        released = true;
        stopMusic();
        sounds.release();
        soundIds.clear();
        soundFiles.clear();
        readySoundIds.clear();
        pendingSounds.clear();
    }
}