package com.mage.isaacnative.core;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Bounds-checked reader for the original Repentance stage room-list (.stb) format. */
public final class StageRoomCatalog {
    public static final class Entity {
        public final int type, variant, subtype;
        public final float weight;
        Entity(int type, int variant, int subtype, float weight) {
            this.type=type; this.variant=variant; this.subtype=subtype; this.weight=weight;
        }
    }
    public static final class Spawn {
        public final int x, y;
        public final List<Entity> entities;
        Spawn(int x, int y, List<Entity> entities) {
            this.x=x; this.y=y; this.entities=entities;
        }
    }
    public static final class Door {
        public final int x, y;
        public final boolean exists;
        Door(int x, int y, boolean exists) { this.x=x; this.y=y; this.exists=exists; }
    }
    public static final class Template {
        public final int type, variant, difficulty, width, height;
        public final String name;
        public final float weight;
        public final List<Door> doors;
        public final List<Spawn> spawns;
        Template(int type, int variant, int difficulty, int width, int height,
                 String name, float weight, List<Door> doors, List<Spawn> spawns) {
            this.type=type; this.variant=variant; this.difficulty=difficulty;
            this.width=width; this.height=height; this.name=name; this.weight=weight;
            this.doors=doors; this.spawns=spawns;
        }
        public int existingDoorCount() {
            int n=0; for (Door d : doors) if (d.exists) n++; return n;
        }
    }

    private final List<Template> rooms = new ArrayList<>();
    private StageRoomCatalog() {}

    public static StageRoomCatalog load(Loader loader, String stageFile) {
        StageRoomCatalog out = new StageRoomCatalog();
        if (loader == null || stageFile == null) return out;
        try {
            File file = loader.resourceFile("rooms/" + stageFile);
            if (file == null || !file.isFile()) return out;
            byte[] bytes = Files.readAllBytes(file.toPath());
            ByteBuffer b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
            if (b.remaining() < 4) return out;
            long count = Integer.toUnsignedLong(b.getInt());
            if (count > 100000L || count > b.remaining() / 15L) return out;
            for (long i=0; i<count; i++) {
                Template t = readRoom(b);
                if (t == null) { out.rooms.clear(); return out; }
                out.rooms.add(t);
            }
        } catch (Exception ignored) {
            out.rooms.clear();
        }
        return out;
    }

    public int size() { return rooms.size(); }

    /** Select a weighted default-room template with the same number of open doors. */
    public Template chooseDefault(Random random, int doorCount) {
        List<Template> exact = new ArrayList<>();
        List<Template> any = new ArrayList<>();
        double total=0;
        for (Template t : rooms) {
            // The current renderer supports the standard 15x9 room footprint only.
            if (t.type != 1 || t.width != 15 || t.height != 9
                    || t.weight <= 0 || !Float.isFinite(t.weight)) continue;
            any.add(t);
            if (t.existingDoorCount() == doorCount) exact.add(t);
        }
        List<Template> candidates = exact.isEmpty() ? any : exact;
        for (Template t : candidates) total += t.weight;
        if (total <= 0) return null;
        double roll=random.nextDouble()*total;
        for (Template t : candidates) {
            roll-=t.weight;
            if (roll<=0) return t;
        }
        return candidates.isEmpty() ? null : candidates.get(candidates.size()-1);
    }

    private static Template readRoom(ByteBuffer b) {
        if (b.remaining()<15) return null;
        int type=b.getInt(), variant=b.getInt(), difficulty=Byte.toUnsignedInt(b.get());
        int nameLen=Short.toUnsignedInt(b.getShort());
        if (nameLen>b.remaining() || b.remaining()-nameLen<7) return null;
        byte[] name=new byte[nameLen]; b.get(name);
        float weight=b.getFloat();
        int width=Byte.toUnsignedInt(b.get())+2;
        int height=Byte.toUnsignedInt(b.get())+2;
        int doorCount=Byte.toUnsignedInt(b.get());
        if (b.remaining()<2) return null;
        int spawnCount=Short.toUnsignedInt(b.getShort());
        if (doorCount>b.remaining()/5) return null;
        List<Door> doors=new ArrayList<>(doorCount);
        for (int i=0;i<doorCount;i++) {
            if (b.remaining()<5) return null;
            int x=b.getShort()+1, y=b.getShort()+1;
            boolean exists=b.get()!=0;
            doors.add(new Door(x,y,exists));
        }
        List<Spawn> spawns=new ArrayList<>(spawnCount);
        for (int i=0;i<spawnCount;i++) {
            if (b.remaining()<5) return null;
            int x=b.getShort()+1, y=b.getShort()+1;
            int entityCount=Byte.toUnsignedInt(b.get());
            if (entityCount>b.remaining()/10) return null;
            List<Entity> entities=new ArrayList<>(entityCount);
            for (int j=0;j<entityCount;j++) {
                if (b.remaining()<10) return null;
                int id=Short.toUnsignedInt(b.getShort());
                int variantId=Short.toUnsignedInt(b.getShort());
                int subtype=Short.toUnsignedInt(b.getShort());
                float entityWeight=b.getFloat();
                entities.add(new Entity(id,variantId,subtype,entityWeight));
            }
            spawns.add(new Spawn(x,y,entities));
        }
        if (width<3 || height<3 || !Float.isFinite(weight)) return null;
        return new Template(type,variant,difficulty,width,height,
                new String(name, StandardCharsets.UTF_8),weight,doors,spawns);
    }
}
