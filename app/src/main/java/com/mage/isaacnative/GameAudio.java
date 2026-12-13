package com.mage.isaacnative;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.SoundPool;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Central Android audio service for player-imported Repentance+ resources.
 * Reads resources/sounds.xml and resources/music.xml when supplied, with conservative
 * filename fallbacks for extracted WAV/OGG/MP3 files. Proprietary FSB banks are not decoded.
 */
final class GameAudio {
    private final SoundPool sounds;
    private final Map<String, List<Integer>> soundIds = new HashMap<>();
    private final Map<String, Integer> loadedFiles = new HashMap<>();
    private final Set<Integer> readySoundIds = Collections.synchronizedSet(new HashSet<Integer>());
    private final List<MusicTrack> musicTracks = new ArrayList<>();
    private final File resourcesRoot;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random pitchRandom = new Random();
    private MediaPlayer music, fadingMusic;
    private Runnable fadeRunnable;
    private String musicKey = "";
    private int musicFloor = -1;
    private boolean musicBoss, musicDeath;
    private volatile boolean released, paused, muted;
    private volatile int masterVolume = 10, musicVolume = 5, sfxVolume = 5;
    private long lastShootNs;

    private static final class MusicTrack {
        final String name, path, intro;
        MusicTrack(String name, String path, String intro) {
            this.name = name == null ? "" : name;
            this.path = path == null ? "" : path;
            this.intro = intro == null ? "" : intro;
        }
    }

    GameAudio(Context context) {
        AudioAttributes sfxAttrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
        sounds = new SoundPool.Builder().setMaxStreams(24).setAudioAttributes(sfxAttrs).build();
        sounds.setOnLoadCompleteListener((pool, sampleId, status) -> {
            if (!released && status == 0) readySoundIds.add(sampleId);
        });
        resourcesRoot = new File(AssetStore.resRoot(context), "resources");
        loadSoundCatalog(resourcesRoot);
        loadMusicCatalog(resourcesRoot);
    }

    private static List<Element> children(Element parent, String tag) {
        List<Element> out = new ArrayList<>();
        if (parent == null) return out;
        NodeList list = parent.getChildNodes();
        for (int i = 0; i < list.getLength(); i++) {
            Node n = list.item(i);
            if (n instanceof Element && tag.equalsIgnoreCase(((Element)n).getTagName())) out.add((Element)n);
        }
        return out;
    }

    private static List<Element> descendants(Element parent, String tag) {
        List<Element> out = new ArrayList<>();
        if (parent == null) return out;
        NodeList list = parent.getElementsByTagName("*");
        for (int i = 0; i < list.getLength(); i++) {
            Node n = list.item(i);
            if (n instanceof Element && tag.equalsIgnoreCase(((Element)n).getNodeName())) out.add((Element)n);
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

    private static Map<String, String[]> soundAliases() {
        Map<String, String[]> m = new HashMap<>();
        m.put("shoot", new String[]{"tear fire", "tear shoot", "tear shot", "isaac tear", "isaac fire", "tear fire wet"});
        m.put("tearpoof", new String[]{"tear poof", "tearpoof", "tear impact", "tearimpact", "tear impacts", "tearimpacts", "tear hit", "poof small"});
        m.put("player_damage", new String[]{"isaac hurt", "player hurt", "hurt grunt", "baby hurt", "isaac damage"});
        m.put("player_death", new String[]{"isaac death", "isaac dies", "player death", "death screen"});
        m.put("enemy_hit", new String[]{"monster hurt", "monster hit", "enemy hit", "demon hit"});
        m.put("enemy_death", new String[]{"monster grunt", "monster death", "enemy death", "death burst"});
        m.put("bomb", new String[]{"bomb fuse", "bomb place", "bomb tick"});
        m.put("explosion", new String[]{"bomb explosion", "explosion"});
        m.put("pickup_coin", new String[]{"coin pickup", "penny pickup", "coin collect", "coinpickup"});
        m.put("pickup_key", new String[]{"key pickup", "key collect", "keypickup"});
        m.put("pickup_bomb", new String[]{"bomb pickup", "bomb collect"});
        m.put("pickup_heart", new String[]{"heart pickup", "heart collect", "heartpickup"});
        m.put("pickup", new String[]{"pickup", "collect"});
        m.put("item", new String[]{"item raise", "item get", "item pickup", "power up"});
        m.put("door", new String[]{"door heavy open", "metal door open", "door open", "door unlock"});
        m.put("clear", new String[]{"room clear", "clear"});
        m.put("active_item", new String[]{"item use", "active item"});
        m.put("boss_jump", new String[]{"monstros lung charge", "monstro jump"});
        m.put("boss_spit", new String[]{"monstros lung barf", "monstro spit"});
        m.put("rock_break", new String[]{"rock break", "rock destroy", "rock crumble", "rock poof"});
        m.put("ui_select", new String[]{"menu cursor", "menu move", "menu select", "menu option"});
        m.put("ui_confirm", new String[]{"menu confirm", "menu accept", "menu start", "menu select"});
        m.put("ui_back", new String[]{"menu back", "menu cancel", "menu close"});
        return m;
    }

    private void loadSoundCatalog(File resources) {
        Map<String, String[]> aliases = soundAliases();
        Element root = parseXml(new File(resources, "sounds.xml"));
        if (root != null) {
            List<Element> soundNodes = descendants(root, "sound");
            for (Element sound : soundNodes) {
                String name = normalize(attr(sound, "name"));
                if (name.isEmpty()) name = normalize(attr(sound, "id"));
                List<File> samples = new ArrayList<>();
                for (Element sample : descendants(sound, "sample")) {
                    File file = resolveAudio(resources, attr(sample, "path"), "sfx");
                    if (file != null && file.isFile()) samples.add(file);
                }
                if (samples.isEmpty()) {
                    File direct = resolveAudio(resources, attr(sound, "path"), "sfx");
                    if (direct != null && direct.isFile()) samples.add(direct);
                }
                if (samples.isEmpty()) continue;
                for (Map.Entry<String, String[]> entry : aliases.entrySet()) {
                    if (matches(name, entry.getValue())) {
                        for (File sample : samples) loadSample(entry.getKey(), sample);
                    }
                }
            }
        }

        // Always run the fallback, even when sounds.xml exists but is incomplete.
        List<File> files = filesUnder(new File(resources, "sfx"));
        for (Map.Entry<String, String[]> entry : aliases.entrySet()) {
            if (!soundIds.containsKey(entry.getKey())) {
                for (File candidate : files) {
                    if (filenameMatches(candidate, entry.getValue())) loadSample(entry.getKey(), candidate);
                }
            }
        }
    }

    private void loadMusicCatalog(File resources) {
        File xml = new File(resources, "music.xml");
        if (!xml.isFile()) xml = new File(new File(resources, "content"), "music.xml");
        Element root = parseXml(xml);
        if (root != null) {
            for (Element track : descendants(root, "track")) {
                String name = attr(track, "name");
                String path = attr(track, "path");
                String intro = attr(track, "intro");
                if (!path.isEmpty() || !intro.isEmpty()) musicTracks.add(new MusicTrack(name, path, intro));
            }
        }
        Set<String> known = new HashSet<>();
        for (MusicTrack track : musicTracks) {
            if (!track.path.isEmpty()) known.add(normalizePath(track.path));
            if (!track.intro.isEmpty()) known.add(normalizePath(track.intro));
        }
        for (File file : filesUnder(new File(resources, "music"))) {
            String relative = relativeTo(resources, file);
            if (known.add(normalizePath(relative)))
                musicTracks.add(new MusicTrack(file.getName(), relative, ""));
        }
    }

    private static String normalizePath(String p) {
        return p == null ? "" : p.replace('\\', '/').toLowerCase(Locale.ROOT);
    }

    private static String relativeTo(File root, File file) {
        String a = root.getAbsolutePath(), b = file.getAbsolutePath();
        return b.startsWith(a + File.separator)
                ? b.substring(a.length() + 1).replace(File.separatorChar, '/') : file.getName();
    }

    private static File resolveAudio(File resources, String raw, String folder) {
        if (raw == null || raw.trim().isEmpty()) return null;
        String p = raw.trim().replace('\\', '/');
        while (p.startsWith("/")) p = p.substring(1);
        if (p.toLowerCase(Locale.ROOT).startsWith("resources/")) p = p.substring(10);
        if (p.contains("../") || p.equals("..")) return null;
        File[] direct = {new File(resources, p), new File(new File(resources, folder), p)};
        for (File file : direct) {
            try {
                String root = resources.getCanonicalPath() + File.separator;
                if (file.getCanonicalPath().startsWith(root) && file.isFile()) return file;
            } catch (IOException ignored) { }
        }
        File searchRoot = new File(resources, folder);
        for (File candidate : filesUnder(searchRoot)) {
            if (relativeTo(searchRoot, candidate).equalsIgnoreCase(p)
                    || relativeTo(resources, candidate).equalsIgnoreCase(p)
                    || candidate.getName().equalsIgnoreCase(new File(p).getName())) return candidate;
        }
        return null;
    }

    private void loadSample(String event, File file) {
        if (file == null || !file.isFile()) return;
        String path = file.getAbsolutePath();
        Integer id = loadedFiles.get(path);
        if (id == null) {
            try {
                id = sounds.load(path, 1);
                loadedFiles.put(path, id);
            } catch (RuntimeException ignored) { return; }
        }
        List<Integer> ids = soundIds.get(event);
        if (ids == null) { ids = new ArrayList<>(); soundIds.put(event, ids); }
        if (!ids.contains(id)) ids.add(id);
    }

    private static String normalize(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT)
                .replace('_', ' ').replace('-', ' ')
                .replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
    }

    private static boolean matches(String name, String[] aliases) {
        for (String alias : aliases) {
            String a = normalize(alias);
            if (!a.isEmpty() && (name.equals(a) || name.contains(a))) return true;
        }
        return false;
    }

    private static boolean filenameMatches(File file, String[] aliases) {
        String name = normalize(file.getName());
        for (String alias : aliases) {
            String a = normalize(alias);
            if (name.equals(a) || name.equals(a + " wav") || name.equals(a + " ogg")) return true;
        }
        return false;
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
        for (File file : children) {
            if (file.isDirectory()) collect(file, out);
            else {
                String n = file.getName().toLowerCase(Locale.ROOT);
                if (n.endsWith(".wav") || n.endsWith(".ogg") || n.endsWith(".mp3")) out.add(file);
            }
        }
    }

    private static boolean hasAny(String value, String... hints) {
        String n = normalize(value);
        for (String hint : hints) if (n.contains(normalize(hint))) return true;
        return false;
    }

    private File trackFile(MusicTrack track) {
        File file = resolveAudio(resourcesRoot, track.path, "music");
        if (file == null || !file.isFile()) file = resolveAudio(resourcesRoot, track.intro, "music");
        return file != null && file.isFile() ? file : null;
    }

    private File chooseMenuMusic() {
        for (MusicTrack track : musicTracks) {
            if (hasAny(track.name, "title", "main menu", "menu theme", "menu music", "menu")
                    || hasAny(track.path, "title", "main menu", "menu theme", "menu music", "menu")) {
                File file = trackFile(track);
                if (file != null) return file;
            }
        }
        return null;
    }

    private File chooseGameMusic(int floorNo, boolean boss) {
        if (musicTracks.isEmpty()) return null;
        if (boss) {
            for (MusicTrack track : musicTracks) {
                if (hasAny(track.name + " " + track.path, "boss", "monstro", "mother", "beast", "mega satan")) {
                    File file = trackFile(track);
                    if (file != null) return file;
                }
            }
        }
        String[] stages = {"basement", "caves", "depths", "womb", "cathedral",
                "sheol", "chest", "dark room", "corpse", "home"};
        String stage = stages[Math.min(Math.max(0, floorNo / 2), stages.length - 1)];
        for (MusicTrack track : musicTracks) {
            if (hasAny(track.name + " " + track.path, stage)) {
                File file = trackFile(track);
                if (file != null) return file;
            }
        }
        return null;
    }

    private File chooseDeathMusic() {
        for (MusicTrack track : musicTracks) {
            if (hasAny(track.name + " " + track.path, "game over", "death screen", "last will")) {
                File file = trackFile(track);
                if (file != null) return file;
            }
        }
        return null;
    }

    void setVolumes(int music, int sfx) {
        musicVolume = clamp(music, 0, 10);
        sfxVolume = clamp(sfx, 0, 10);
        applyMusicVolume();
    }

    void setMasterVolume(int volume) {
        masterVolume = clamp(volume, 0, 10);
        applyMusicVolume();
    }

    void setMuted(boolean value) {
        muted = value;
        applyMusicVolume();
    }

    void setPaused(boolean value) {
        paused = value;
        synchronized (this) {
            pauseOrResume(music);
            pauseOrResume(fadingMusic);
        }
    }

    private void pauseOrResume(MediaPlayer player) {
        if (player == null) return;
        try {
            if (paused) {
                if (player.isPlaying()) player.pause();
            } else if (player == music || player == fadingMusic) {
                if (isPrepared(player) && !player.isPlaying()) player.start();
            }
        } catch (IllegalStateException ignored) { }
    }

    private boolean isPrepared(MediaPlayer player) {
        // A player becomes prepared only after its listener sets the marker below.
        return player == music ? musicPrepared : player == fadingMusic && fadingPrepared;
    }

    private boolean musicPrepared, fadingPrepared;

    private float musicGain() {
        if (muted || released) return 0f;
        return (masterVolume / 10f) * (musicVolume / 10f);
    }

    private float sfxGain() {
        if (muted || released) return 0f;
        return (masterVolume / 10f) * (sfxVolume / 10f);
    }

    private void applyMusicVolume() {
        float gain = musicGain();
        synchronized (this) {
            try { if (music != null) music.setVolume(gain, gain); } catch (IllegalStateException ignored) { }
            // Keep the outgoing track quieter while a crossfade is in progress.
            try { if (fadingMusic != null && fadeRunnable == null) fadingMusic.setVolume(gain, gain); } catch (IllegalStateException ignored) { }
        }
    }

    void play(String event) {
        if (released || muted || sfxVolume <= 0 || masterVolume <= 0) return;
        List<Integer> ids = soundIds.get(event);
        if (ids == null || ids.isEmpty()) return;
        int id = ids.get(pitchRandom.nextInt(ids.size()));
        if (!readySoundIds.contains(id)) return; // Never replay stale queued events after a long load.
        long now = System.nanoTime();
        if ("shoot".equals(event)) {
            // Cap very rapid fire events and add subtle pitch variation.
            if (now - lastShootNs < 24_000_000L) return;
            lastShootNs = now;
        }
        float pitch = "shoot".equals(event)
                ? 0.94f + pitchRandom.nextFloat() * 0.12f
                : 0.98f + pitchRandom.nextFloat() * 0.04f;
        float gain = sfxGain() * 0.85f;
        try { sounds.play(id, gain, gain, 1, 0, pitch); } catch (RuntimeException ignored) { }
    }

    synchronized void playMenuMusic() {
        if (released) return;
        musicFloor = -1; musicBoss = false; musicDeath = false;
        File track = chooseMenuMusic();
        if (track != null) switchMusic(track); else stopMusic();
    }

    synchronized void updateMusic(int floorNo, boolean bossActive) {
        if (released) return;
        if (musicDeath) { musicDeath = false; musicFloor = -1; musicBoss = false; }
        if (musicFloor == floorNo && musicBoss == bossActive) return;
        File track = chooseGameMusic(floorNo, bossActive);
        musicFloor = floorNo; musicBoss = bossActive;
        if (track != null) switchMusic(track); else stopMusic();
    }

    synchronized void playDeathMusic() {
        if (released || musicDeath) return;
        musicDeath = true;
        File track = chooseDeathMusic();
        if (track != null) switchMusic(track);
        else stopMusic();
    }

    private synchronized void switchMusic(File file) {
        if (file == null || released) return;
        String key = file.getAbsolutePath();
        if (key.equals(musicKey) && music != null) return;
        cancelFade();
        final MediaPlayer old = music;
        final boolean oldPrepared = musicPrepared;
        music = null; musicPrepared = false;
        fadingMusic = old;
        fadingPrepared = oldPrepared;
        musicKey = key;
        try {
            final MediaPlayer next = new MediaPlayer();
            next.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            next.setDataSource(key);
            next.setLooping(true);
            float gain = musicGain();
            next.setVolume(old == null ? gain : 0f, old == null ? gain : 0f);
            next.setOnPreparedListener(mp -> {
                synchronized (GameAudio.this) {
                    if (released || music != mp) { mp.release(); return; }
                    musicPrepared = true;
                    if (!paused) {
                        try { mp.start(); } catch (IllegalStateException ignored) { }
                    }
                    if (old != null) beginCrossfade(old, mp, oldPrepared);
                }
            });
            next.setOnErrorListener((mp, what, extra) -> {
                synchronized (GameAudio.this) {
                    try { mp.release(); } catch (RuntimeException ignored) { }
                    if (music == mp) { music = null; musicPrepared = false; musicKey = ""; }
                    if (fadingMusic == old) { releasePlayer(old); fadingMusic = null; fadingPrepared = false; }
                }
                return true;
            });
            music = next;
            next.prepareAsync();
        } catch (IOException | RuntimeException ignored) {
            if (music != null) { try { music.release(); } catch (RuntimeException ignored2) { } }
            music = null; musicPrepared = false; musicKey = "";
            if (old != null) releasePlayer(old);
            if (fadingMusic == old) { fadingMusic = null; fadingPrepared = false; }
        }
    }

    private void beginCrossfade(MediaPlayer old, MediaPlayer next, boolean oldWasPrepared) {
        fadingMusic = old;
        fadingPrepared = oldWasPrepared;
        final int[] step = {0};
        fadeRunnable = new Runnable() {
            @Override public void run() {
                synchronized (GameAudio.this) {
                    if (released || music != next || fadingMusic != old) return;
                    if (paused) { handler.postDelayed(this, 60); return; }
                    float p = Math.min(1f, ++step[0] / 6f);
                    float gain = musicGain();
                    try { old.setVolume(gain * (1f - p), gain * (1f - p)); } catch (IllegalStateException ignored) { }
                    try { next.setVolume(gain * p, gain * p); } catch (IllegalStateException ignored) { }
                    if (p >= 1f) {
                        releasePlayer(old);
                        fadingMusic = null; fadingPrepared = false; fadeRunnable = null;
                    } else handler.postDelayed(this, 60);
                }
            }
        };
        handler.post(fadeRunnable);
    }

    private void cancelFade() {
        if (fadeRunnable != null) handler.removeCallbacks(fadeRunnable);
        fadeRunnable = null;
        if (fadingMusic != null) releasePlayer(fadingMusic);
        fadingMusic = null; fadingPrepared = false;
    }

    private synchronized void stopMusic() {
        synchronized (this) {
            cancelFade();
            releasePlayer(music);
            music = null; musicPrepared = false; musicKey = "";
        }
    }

    private static void releasePlayer(MediaPlayer player) {
        if (player == null) return;
        try { if (player.isPlaying()) player.stop(); } catch (IllegalStateException ignored) { }
        try { player.release(); } catch (RuntimeException ignored) { }
    }

    private static int clamp(int value, int lo, int hi) {
        return Math.max(lo, Math.min(hi, value));
    }

    boolean hasSound(String event) {
        List<Integer> ids = soundIds.get(event);
        return ids != null && !ids.isEmpty();
    }

    boolean isReleased() { return released; }

    synchronized void release() {
        if (released) return;
        released = true;
        stopMusic();
        sounds.release();
        soundIds.clear();
        loadedFiles.clear();
        readySoundIds.clear();
    }
}