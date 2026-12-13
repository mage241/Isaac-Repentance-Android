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
        final int id;
        final String name, path, intro;
        MusicTrack(int id, String name, String path, String intro) {
            this.id = id;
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

    /**
     * Explicit mappings from simulation events to original Isaac SoundEffect IDs.
     * The numeric IDs in sounds.xml are authoritative; no filename guessing is used.
     */
    private static Map<String, int[]> soundEventIds() {
        Map<String, int[]> m = new HashMap<>();
        m.put("shoot", new int[]{153});                // TEARS_FIRE
        m.put("tearpoof", new int[]{150});             // TEARIMPACTS
        m.put("player_damage", new int[]{55});         // ISAAC_HURT_GRUNT
        m.put("player_death", new int[]{217});         // ISAAC_DIES
        m.put("enemy_death", new int[]{28, 30});       // DEATH_BURST_LARGE / SMALL
        m.put("explosion", new int[]{182, 183, 184});  // BOSS1_EXPLOSIONS / weak / strong
        m.put("pickup_coin", new int[]{199, 232, 234}); // dime / nickel / penny
        m.put("pickup_key", new int[]{58});            // KEYPICKUP_GAUNTLET
        m.put("pickup_bomb", new int[]{201});          // FETUS_FEET
        m.put("item", new int[]{128, 129, 130});       // POWERUP1 / 2 / 3
        m.put("door", new int[]{36});                  // DOOR_HEAVY_OPEN
        m.put("rock_break", new int[]{137});           // ROCK_CRUMBLE
        m.put("ui_select", new int[]{282});            // MENU_SCROLL
        m.put("ui_confirm", new int[]{283});           // MENU_NOTEAPPEAR
        m.put("ui_back", new int[]{284});              // MENU_NOTEHIDE
        m.put("boss_spit", new int[]{891});             // MONSTRO_LUNG_BARF
        return m;
    }

    private void loadSoundCatalog(File resources) {
        Element root = parseXml(new File(resources, "sounds.xml"));
        if (root == null) return;

        Map<Integer, List<String>> eventNames = new HashMap<>();
        for (Map.Entry<String, int[]> entry : soundEventIds().entrySet()) {
            for (int id : entry.getValue()) {
                List<String> events = eventNames.get(id);
                if (events == null) { events = new ArrayList<>(); eventNames.put(id, events); }
                events.add(entry.getKey());
            }
        }

        for (Element sound : descendants(root, "sound")) {
            int id;
            try { id = Integer.parseInt(attr(sound, "id")); }
            catch (NumberFormatException ignored) { continue; }
            List<String> events = eventNames.get(id);
            if (events == null || events.isEmpty()) continue;
            for (Element sample : descendants(sound, "sample")) {
                File file = resolveAudio(resources, attr(sample, "path"), "sfx");
                if (file == null || !file.isFile()) continue;
                for (String event : events) loadSample(event, file);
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
                int id;
                try { id = Integer.parseInt(attr(track, "id")); }
                catch (NumberFormatException ignored) { id = -1; }
                if (!path.isEmpty() || !intro.isEmpty()) musicTracks.add(new MusicTrack(id, name, path, intro));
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
                musicTracks.add(new MusicTrack(-1, file.getName(), relative, ""));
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
        // An intro is a one-shot cue, not the loop. Never loop it as a substitute.
        File file = resolveAudio(resourcesRoot, track.path, "music");
        return file != null && file.isFile() ? file : null;
    }

    private File chooseMenuMusic() {
        // Repentance title-screen loop is track 63; 61 is the older base-game theme.
        for (int preferredId : new int[]{63, 61}) {
            for (MusicTrack track : musicTracks) {
                if (track.id == preferredId) {
                    File file = trackFile(track);
                    if (file != null) return file;
                }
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