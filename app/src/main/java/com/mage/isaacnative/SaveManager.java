package com.mage.isaacnative;

import android.content.Context;
import com.mage.isaacnative.core.Game;
import com.mage.isaacnative.core.Loader;
import java.io.*;

/**
 * Isaac-style three-file save manager. Persistent profile data and the in-progress run
 * are separate files, mirroring persistentgamedataN.dat + gamestateN.dat.
 * The contents use this port's own versioned Java serialization, not Isaac's PC format.
 */
public final class SaveManager {
    private static final int VERSION = 1;
    private SaveManager() {}

    private static final class Profile implements Serializable {
        private static final long serialVersionUID = 1L;
        int version = VERSION;
        int runsStarted, deaths, bestFloor, bestKills, bestRoomsCleared;
        int lastFloor, lastKills, lastRoomsCleared;
    }

    private static File dir(Context c) {
        File d = new File(c.getFilesDir(), "saves");
        if (!d.exists()) d.mkdirs();
        return d;
    }
    private static File profileFile(Context c, int slot) {
        return new File(dir(c), "persistentgamedata" + slot + ".dat");
    }
    private static File runFile(Context c, int slot) {
        return new File(dir(c), "gamestate" + slot + ".dat");
    }
    private static void validSlot(int slot) {
        if (slot < 1 || slot > 3) throw new IllegalArgumentException("Save slot must be 1, 2 or 3");
    }

    private static Profile readProfile(Context c, int slot) {
        validSlot(slot);
        File f = profileFile(c, slot);
        if (!f.isFile()) return new Profile();
        try (ObjectInputStream in = new ObjectInputStream(new BufferedInputStream(new FileInputStream(f)))) {
            Object value = in.readObject();
            if (value instanceof Profile) {
                Profile p = (Profile) value;
                if (p.version == VERSION) return p;
            }
        } catch (Exception ignored) {}
        return new Profile();
    }

    private static void writeObjectAtomic(File target, Object value) throws IOException {
        File tmp = new File(target.getParentFile(), target.getName() + ".tmp");
        try (ObjectOutputStream out = new ObjectOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)))) {
            out.writeObject(value);
            out.flush();
        }
        if (target.exists() && !target.delete()) throw new IOException("Could not replace " + target.getName());
        if (!tmp.renameTo(target)) {
            tmp.delete();
            throw new IOException("Could not finish writing " + target.getName());
        }
    }

    private static void writeProfile(Context c, int slot, Profile p) throws IOException {
        writeObjectAtomic(profileFile(c, slot), p);
    }

    public static synchronized void recordRunStarted(Context c, int slot) throws IOException {
        Profile p = readProfile(c, slot);
        p.runsStarted++;
        writeProfile(c, slot, p);
    }

    public static synchronized void saveRun(Context c, int slot, Game game) throws IOException {
        validSlot(slot);
        synchronized (game) {
            Profile p = readProfile(c, slot);
            p.bestFloor = Math.max(p.bestFloor, game.floorNo + 1);
            p.bestKills = Math.max(p.bestKills, game.kills);
            p.bestRoomsCleared = Math.max(p.bestRoomsCleared, game.roomsCleared);
            p.lastFloor = game.floorNo + 1;
            p.lastKills = game.kills;
            p.lastRoomsCleared = game.roomsCleared;
            if (game.dead) {
                if (runFile(c, slot).exists()) p.deaths++;
                runFile(c, slot).delete();
            } else {
                writeObjectAtomic(runFile(c, slot), game);
            }
            writeProfile(c, slot, p);
        }
    }

    public static synchronized Game loadRun(Context c, int slot, Loader loader) throws IOException, ClassNotFoundException {
        validSlot(slot);
        File f = runFile(c, slot);
        if (!f.isFile()) throw new FileNotFoundException("No unfinished run in this slot");
        try (ObjectInputStream in = new ObjectInputStream(new BufferedInputStream(new FileInputStream(f)))) {
            Object value = in.readObject();
            if (!(value instanceof Game)) throw new IOException("Save file is not a game state");
            Game game = (Game) value;
            synchronized (game) { game.rebind(loader); }
            return game;
        }
    }

    public static synchronized boolean hasRun(Context c, int slot) {
        validSlot(slot);
        return runFile(c, slot).isFile();
    }
    public static synchronized boolean hasData(Context c, int slot) {
        validSlot(slot);
        return profileFile(c, slot).isFile() || runFile(c, slot).isFile();
    }
    public static synchronized void deleteSlot(Context c, int slot) {
        validSlot(slot);
        profileFile(c, slot).delete();
        runFile(c, slot).delete();
    }
    public static synchronized String summary(Context c, int slot) {
        Profile p = readProfile(c, slot);
        if (hasRun(c, slot)) return "CONTINUE AVAILABLE  •  Floor " + p.lastFloor
            + "  •  Kills " + p.lastKills;
        if (p.runsStarted == 0) return "EMPTY";
        return "NO ACTIVE RUN  •  Best floor " + p.bestFloor + "  •  Deaths " + p.deaths;
    }
}
