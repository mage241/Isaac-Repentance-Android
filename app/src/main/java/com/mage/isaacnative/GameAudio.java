package com.mage.isaacnative;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.SoundPool;
import com.mage.isaacnative.core.Game;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Loads audio only from the player's imported resources; no game audio is bundled. */
final class GameAudio {
    private final SoundPool sounds;
    private final Map<String, Integer> soundIds = new HashMap<>();
    private final Map<String, String> soundFiles = new HashMap<>();
    private final List<File> musicFiles = new ArrayList<>();
    private MediaPlayer music;
    private int musicFloor = -1;
    private boolean musicBoss;
    private boolean released;

    GameAudio(Context context) {
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
        sounds = new SoundPool.Builder().setMaxStreams(8).setAudioAttributes(attrs).build();
        sounds.setOnLoadCompleteListener((pool, sampleId, status) -> {
            if (status != 0) return;
        });

        File sfxRoot = AssetStore.audioDirectory(context, "sfx");
        List<File> sfx = filesUnder(sfxRoot);
        preload(sfx, "shoot", "tear fire", "tear_fire", "shoot", "bullet shot");
        preload(sfx, "player_damage", "hurt grunt", "hurt 1", "hurt 2", "baby hurt");
        preload(sfx, "enemy_hit", "monster hit", "enemy hit", "demon hit", "blood hit");
        preload(sfx, "enemy_death", "monster death", "enemy death", "death burst", "death");
        preload(sfx, "bomb", "bomb fuse", "bomb");
        preload(sfx, "explosion", "explosion", "bomb explosion");
        preload(sfx, "pickup", "soulpickup", "penny pickup", "key pickup", "pickup penny");
        preload(sfx, "item", "item raise", "item_raise", "power up");
        preload(sfx, "door", "door heavy open", "metaldooropen", "door open");
        preload(sfx, "clear", "door heavy open", "metaldooropen");
        preload(sfx, "active_item", "item_raise");
        preload(sfx, "boss_jump", "monstros lung charge");
        preload(sfx, "boss_spit", "monstros lung barf 01");

        musicFiles.addAll(filesUnder(AssetStore.audioDirectory(context, "music")));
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

    private void preload(List<File> files, String key, String... hints) {
        File best = bestMatch(files, hints);
        if (best == null || soundFiles.containsValue(best.getAbsolutePath())) return;
        try {
            int id = sounds.load(best.getAbsolutePath(), 1);
            soundIds.put(key, id);
            soundFiles.put(key, best.getAbsolutePath());
        } catch (RuntimeException ignored) { }
    }

    private static File bestMatch(List<File> files, String... hints) {
        File best = null;
        int bestScore = 0;
        for (File f : files) {
            String name = f.getName().toLowerCase(Locale.ROOT).replace('_', ' ');
            int score = 0;
            for (String hint : hints) {
                String h = hint.toLowerCase(Locale.ROOT).replace('_', ' ');
                if (name.equals(h + ".wav") || name.equals(h + ".ogg")) score += 12;
                else if (name.contains(h)) score += Math.max(2, h.length());
            }
            if (score > bestScore) { bestScore = score; best = f; }
        }
        return best;
    }

    void play(String event) {
        if (released) return;
        String key = event;
        if ("player_damage".equals(event)) key = "player_damage";
        Integer id = soundIds.get(key);
        if (id != null) sounds.play(id, 0.8f, 0.8f, 1, 0, 1f);
    }

    void updateMusic(int floorNo, boolean bossActive) {
        if (released || (musicFloor == floorNo && musicBoss == bossActive)) return;
        File track = chooseMusic(floorNo, bossActive);
        // Do not cache a failed lookup: a resource import or a later retry may make
        // the requested track available without changing floors.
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
        if (musicFiles.isEmpty()) return null;
        if (boss) {
            File bossTrack = bestMatch(musicFiles, "boss rush", "boss", "fight");
            if (bossTrack != null) return bossTrack;
        }
        String[] hints = {
            "diptera sonata", "the caves", "the depths", "the womb",
            "cathedral", "sheol", "the chest", "dark room", "corpse", "home"
        };
        int stage = Math.min(floorNo / 2, hints.length - 1);
        File selected = bestMatch(musicFiles, hints[stage]);
        if (selected == null) selected = bestMatch(musicFiles, "the calm");
        return selected;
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
    }
}
