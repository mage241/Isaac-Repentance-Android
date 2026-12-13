package com.mage.isaacnative.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Playable roguelike core: floors of connected rooms, enemies, a boss, items, bombs, hearts.
 * All coordinates are "room pixels" (the room art is 468 x 312). Simulation ticks at 30 Hz.
 * No Android classes in here, so it can be tested headless on a desktop JVM.
 */
public final class Game {
    public static final int ROOM_W = 468, ROOM_H = 312;
    public static final float FLOOR_X0 = 52, FLOOR_Y0 = 50, FLOOR_X1 = 416, FLOOR_Y1 = 262;
    public static final int GX = 13, GY = 7;
    public static final float CW = (FLOOR_X1 - FLOOR_X0) / GX, CH = (FLOOR_Y1 - FLOOR_Y0) / GY;
    static final int QW = 234, QH = 156;
    static final float MID_X = ROOM_W / 2f, MID_Y = (FLOOR_Y0 + FLOOR_Y1) / 2f;

    /**
     * In the extracted files characters/costumes/character_001_isaac.png (256x1024) does NOT match 001.000_player.anm2
     * (grey placeholder head); the 512x512 sheets do, so the pink Isaac comes from character_001b_isaac.png.
     */
    public static final String PLAYER_SHEET = "characters/costumes/character_001b_isaac.png";
    public static final String DEFAULT_PLAYER_ANIMATION = "001.000_player.anm2";
    private final CharacterDefinition character;
    private final ResourceCatalog resourceCatalog;
    private StageRoomCatalog stageRoomCatalog;
    private int stageRoomCatalogIndex = -1;

    // enemy types
    public static final int FLY = 0, GAPER = 1, POOTER = 2, CLOTTY = 3, MONSTRO = 4,
            GUSHER = 5, HORF = 6, HOPPER = 7, MAGGOT = 8, CHARGER = 9,
            FROWNING_GAPER = 10, PACER = 11;
    // pickup types
    public static final int P_HEART = 0, P_HALF = 1, P_COIN = 2, P_BOMB = 3, P_KEY = 4;

    // ---- items ---------------------------------------------------------------------------
    // id, file, name, text
    static final String[][] ITEMS = {
        {"1", "collectibles_001_thesadonion.png", "THE SAD ONION", "TEARS UP"},
        {"2", "collectibles_002_theinnereye.png", "THE INNER EYE", "TRIPLE SHOT"},
        {"3", "collectibles_003_spoonbender.png", "SPOON BENDER", "HOMING TEARS"},
        {"4", "collectibles_004_cricketshead.png", "CRICKETS HEAD", "DAMAGE UP"},
        {"5", "collectibles_005_myreflection.png", "MY REFLECTION", "BOOMERANG TEARS"},
        {"6", "collectibles_006_numberone.png", "NUMBER ONE", "TEARS UP"},
        {"7", "collectibles_007_bloodofthemartyr.png", "BLOOD OF THE MARTYR", "DAMAGE UP"},
        {"12", "collectibles_012_magicmushroom.png", "MAGIC MUSHROOM", "ALL STATS UP"},
        {"13", "collectibles_013_thevirus.png", "THE VIRUS", "POISON TOUCH"},
        {"14", "collectibles_014_roidrage.png", "ROID RAGE", "SPEED UP"},
        {"15", "collectibles_015_heart.png", "A HEART", "HP UP"},
        {"16", "collectibles_016_rawliver.png", "RAW LIVER", "HP UP"},
        {"17", "collectibles_017_skeletonkey.png", "SKELETON KEY", "99 KEYS"},
        {"18", "collectibles_018_adollar.png", "A DOLLAR", "99 COINS"},
        {"19", "collectibles_019_boom.png", "BOOM", "BOMB UP"},
        {"22", "collectibles_022_lunch.png", "LUNCH", "HP UP"},
        {"23", "collectibles_023_dinner.png", "DINNER", "HP UP"},
        {"24", "collectibles_024_dessert.png", "DESSERT", "HP UP"},
        {"25", "collectibles_025_breakfast.png", "BREAKFAST", "HP UP"},
        {"26", "collectibles_026_rottenmeat.png", "ROTTEN MEAT", "HP UP"},
        {"27", "collectibles_027_woodenspoon.png", "WOODEN SPOON", "SPEED UP"},
        {"28", "collectibles_028_thebelt.png", "THE BELT", "SPEED UP"},
        {"32", "collectibles_032_wirecoathanger.png", "WIRE COAT HANGER", "TEARS UP"},
        {"53", "collectibles_053_magneto.png", "MAGNETO", "PICKUP MAGNET"},
        {"74", "collectibles_074_aquarter.png", "A QUARTER", "25 COINS"},
        {"51", "collectibles_051_pentagram.png", "PENTAGRAM", "DAMAGE UP"},
        {"45", "collectibles_045_yumheart.png", "YUM HEART", "ACTIVE ITEM"},
    };
    // Original extracted backdrop names for the ten main progression chapters.
    static final String[] THEMES = {
        "01_basement", "03_caves", "05_depths", "07_the womb",
        "10_cathedral", "09_sheol", "11_chest", "12_darkroom",
        "07x_corpse", "0gx_moms_bedroom"
    };
    static final String[] ROCKSHEET = {
        "rocks_basement", "rocks_caves", "rocks_depths", "rocks_womb",
        "rocks_cathedral", "rocks_sheol", "rocks_basement", "rocks_sheol",
        "rocks_corpse", "rocks_basement"
    };
    static final String[] THEME_NAMES = {
        "BASEMENT", "CAVES", "DEPTHS", "WOMB", "CATHEDRAL",
        "SHEOL", "CHEST", "DARK ROOM", "CORPSE", "HOME"
    };
    // Main progression stage pools; alternate floor variants share a room catalog.
    static final String[] STAGE_ROOM_FILES = {
        "01.basement.stb", "04.caves.stb", "07.depths.stb", "10.womb.stb",
        "15.cathedral.stb", "14.sheol.stb", "17.chest.stb", "16.dark room.stb",
        "33.corpse.stb", "35.home.stb"
    };
    static final String[] ROMAN = {"I", "II"};

    // ---- entities --------------------------------------------------------------------------
    public static final class Enemy {
        public int type; public float x, y, vx, vy, hp, maxHp, r;
        public boolean flying, invuln, hidden;
        public int t, state, hurt, cd, dir; public float tx, ty, faceX = 1;
        Anm2Instance a, a2;
    }
    static final class PTear {
        float x, y, vx, vy, h; int age, life, sourceType = -1; boolean enemy, pop; float dmg; Anm2Instance a;
    }
    public static final class Pickup { public int type; public float x, y; boolean taken; Anm2Instance a; }
    static final class BombE { float x, y; int fuse = 52; Anm2Instance a; }
    static final class Fx { float x, y, sx = 1; Anm2Instance a; }
    static final class AmbientFly {
        float x, y, vx, vy;
        int changeIn;
        Anm2Instance a;
    }
    public static final class Door {
        public int dir, kind; public boolean open, locked; Anm2Instance a; int openTimer;
    }

    // ---- state ---------------------------------------------------------------------------------
    final Loader loader;
    final Map<String, Anm2> cache = new HashMap<>();
    Random rnd;
    long seed;

    public volatile float moveX, moveY, aimX, aimY;
    public volatile boolean bombPressed, itemPressed, tapPressed;

    public float px = MID_X, py = MID_Y + 20, vx, vy;
    public int hp = 6, maxHp = 6, bombs = 1, keys = 1, coins = 0;
    public float dmg = 3.5f; float tearDelay = 10f, speed = 2.8f, tearSpeed = 6f; int tearLife = 30; boolean triple;
    int bodyDir, headDir, fireCd, headShoot, eyeSide, invuln, activeItem = -1, charge, doorCd;
    public int tick, floorNo, deadTimer, fade, msgTimer, kills, roomsCleared;
    public boolean dead, godMode;
    public String deathCause = "UNKNOWN";
    private Anm2Instance deathScreenArt;
    public volatile boolean paused;
    public volatile boolean mapExpanded;
    Anm2Instance pauseScreen;
    String msg1 = "", msg2 = "";
    final List<Integer> owned = new ArrayList<>();
    final List<String> audioEvents = new ArrayList<>();

    /** Audio events are drained by the Android presentation layer after each simulation tick. */
    public List<String> drainAudioEvents() {
        List<String> out = new ArrayList<>(audioEvents);
        audioEvents.clear();
        return out;
    }

    public boolean bossActive() {
        for (Enemy e : enemies) if (e.type == MONSTRO && e.hp > 0) return true;
        return false;
    }

    Anm2Instance body, head;
    public Floor floor;
    public boolean pedestalAvailable() { return pedestal != null && !cur.pedestalTaken; }
    public boolean trapdoorOpen() { return trapdoorA != null; }
    public Floor.Room cur;
    public final List<Enemy> enemies = new ArrayList<>();
    final List<PTear> tears = new ArrayList<>();
    final List<Fx> fxs = new ArrayList<>();
    final List<Fx> bloodStains = new ArrayList<>();
    final List<AmbientFly> ambientFlies = new ArrayList<>();
    Random ambientRnd = new Random(0);
    public final List<Pickup> pickups = new ArrayList<>();
    final List<BombE> bombList = new ArrayList<>();
    public final List<Door> doors = new ArrayList<>();
    Anm2Instance pedestal, trapdoorA;
    public float pedX, pedY;
    final Anm2Instance[] rockA = new Anm2Instance[1];
    final Map<String, Anm2Instance> hudA = new HashMap<>();

    public Game(Loader loader, long seed) {
        this(loader, seed, CharacterDefinition.isaac());
    }

    public Game(Loader loader, long seed, CharacterDefinition character) {
        this.loader = loader;
        this.seed = seed;
        this.rnd = new Random(seed);
        this.character = character == null ? CharacterDefinition.isaac() : character;
        this.resourceCatalog = ResourceCatalog.load(loader);
        restart();
    }

    // ---- loading helpers ---------------------------------------------------------------------------
    Anm2 A(String path) {
        Anm2 a = cache.get(path);
        if (a == null) {
            try { a = loader.anm2(path); }
            catch (Exception e) { throw new RuntimeException("Cannot load " + path + ": " + e, e); }
            cache.put(path, a);
        }
        return a;
    }
    Anm2Instance inst(String path, String anim) {
        Anm2Instance i = new Anm2Instance(A(path));
        if (anim != null && i.has(anim)) i.play(anim, true); else i.playFirst();
        return i;
    }

    // ---- run / floor setup ---------------------------------------------------------------------------------
    public void restart() {
        hp = maxHp = character.maxHp;
        bombs = character.bombs; keys = character.keys; coins = character.coins;
        dmg = character.damage; tearDelay = character.tearDelay;
        speed = character.speed; tearSpeed = character.tearSpeed;
        tearLife = 30; triple = false; activeItem = -1; charge = 0; owned.clear();
        dead = false; deadTimer = 0; deathCause = "UNKNOWN"; deathScreenArt = null; invuln = 0; kills = 0; roomsCleared = 0; floorNo = 0;
        audioEvents.clear();
        Anm2 p = A(character.animationPath);
        if (character.sheetPath != null && !character.sheetPath.isEmpty()) {
            p.sheets.put(0, character.sheetPath);
        }
        body = new Anm2Instance(p); head = new Anm2Instance(p);
        body.play("WalkDown", true); body.paused = true;
        head.play("HeadDown", true); head.paused = true;
        bodyDir = headDir = 0;
        newFloor();
    }

    void loadStageRoomCatalog() {
        int stageIndex = Math.min(Math.max(0, floorNo / 2), STAGE_ROOM_FILES.length - 1);
        if (stageRoomCatalogIndex != stageIndex) {
            stageRoomCatalog = StageRoomCatalog.load(loader, STAGE_ROOM_FILES[stageIndex]);
            stageRoomCatalogIndex = stageIndex;
        }
    }

    void newFloor() {
        loadStageRoomCatalog();
        floor = Floor.generate(rnd, floorNo);
        String nm = THEME_NAMES[Math.min(floorNo / 2, THEME_NAMES.length - 1)] + " " + ROMAN[floorNo % 2];
        cur = floor.start;
        px = MID_X; py = MID_Y + 20; vx = vy = 0;
        enterRoom(cur, -1);
        say(nm, "");
    }

    void say(String a, String b) { msg1 = a; msg2 = b; msgTimer = 90; }

    /** Decorative flies use the original 1000.033 tiny-fly animation and never affect gameplay. */
    void seedAmbientFlies(Floor.Room room) {
        ambientFlies.clear();
        long roomSeed = seed ^ (((long) floorNo) << 40) ^ (((long) room.gx) << 20) ^ room.gy;
        Random ambient = new Random(roomSeed);
        ambientRnd = ambient;
        int count = 3 + ambient.nextInt(3);
        for (int i = 0; i < count; i++) {
            AmbientFly fly = new AmbientFly();
            fly.x = 74 + ambient.nextFloat() * (ROOM_W - 148);
            fly.y = 70 + ambient.nextFloat() * (ROOM_H - 140);
            fly.vx = (ambient.nextFloat() - 0.5f) * 0.28f;
            fly.vy = (ambient.nextFloat() - 0.5f) * 0.24f;
            fly.changeIn = 35 + ambient.nextInt(65);
            fly.a = inst("1000.033_tiny fly.anm2", "Idle");
            fly.a.speed = 0.7f;
            ambientFlies.add(fly);
        }
    }

    void updateAmbientFlies() {
        for (AmbientFly fly : ambientFlies) {
            if (--fly.changeIn <= 0) {
                // Slow, irregular drifting rather than enemy-like pursuit or combat movement.
                fly.vx = (ambientRnd.nextFloat() - 0.5f) * 0.22f;
                fly.vy = (ambientRnd.nextFloat() - 0.5f) * 0.18f;
                fly.changeIn = 35 + ambientRnd.nextInt(65);
            }
            fly.x += fly.vx;
            fly.y += fly.vy;
            if (fly.x < 62 || fly.x > ROOM_W - 62) fly.vx = -fly.vx;
            if (fly.y < 62 || fly.y > ROOM_H - 62) fly.vy = -fly.vy;
            fly.x = Math.max(62, Math.min(ROOM_W - 62, fly.x));
            fly.y = Math.max(62, Math.min(ROOM_H - 62, fly.y));
            fly.a.update(1f);
        }
    }

    int theme() { return Math.min(floorNo / 2, THEMES.length - 1); }

    // ---- room building ----------------------------------------------------------------------------------------
    boolean rockAt(int i, int j) { return i >= 0 && j >= 0 && i < GX && j < GY && cur.rock[i][j]; }
    static float cellX(int i) { return FLOOR_X0 + (i + 0.5f) * CW; }
    static float cellY(int j) { return FLOOR_Y0 + (j + 0.5f) * CH; }

    void buildRoom(Floor.Room r) {
        r.built = true;
        if (r.type == Floor.START) { r.cleared = true; return; }
        if (r.type == Floor.TREASURE) {
            r.cleared = true; r.pedestalItem = randomItem();
            return;
        }
        if (r.type == Floor.BOSS) {
            r.spawns.add(new float[]{MONSTRO, MID_X, MID_Y - 30});
            return;
        }
        if (r.type == Floor.NORMAL && stageRoomCatalog != null && stageRoomCatalog.size() > 0) {
            boolean[] requiredDoors = new boolean[4];
            for (int d = 0; d < 4; d++) requiredDoors[d] = floor.neighbor(r, d) != null;
            boolean originalTemplateSelected = false;
            for (int attempt = 0; attempt < 8 && r.spawns.isEmpty(); attempt++) {
                StageRoomCatalog.Template template = stageRoomCatalog.chooseDefault(rnd, requiredDoors);
                if (template == null) break;
                originalTemplateSelected = true;
                for (StageRoomCatalog.Spawn spawn : template.spawns) {
                    StageRoomCatalog.Entity entity = chooseRoomEntity(spawn.entities);
                    if (entity == null) continue;
                    int type = mapRoomEntity(entity);
                    if (type < 0) continue;
                    int gx = Math.max(0, Math.min(GX - 1, spawn.x - 1));
                    int gy = Math.max(0, Math.min(GY - 1, spawn.y - 1));
                    float x = cellX(gx), y = cellY(gy);
                    if (!rockCell(r, x, y)) r.spawns.add(new float[]{type, x, y});
                }
            }
            // If an original STB template was available, honor it even when its
            // entities are not implemented yet. Do not silently replace an authored
            // empty/unsupported room with invented rocks and random enemies.
            if (originalTemplateSelected) return;
        }
        // Fallback rooms have procedural rocks; rooms populated from original STB data do not
        // receive invented obstacles that would contradict their authored spawn layout.
        int nr = rnd.nextInt(9);
        for (int k = 0; k < nr; k++) {
            int i = rnd.nextInt(GX), j = rnd.nextInt(GY);
            if (i == 6 || j == 3) continue;
            r.rock[i][j] = true; r.rockVar[i][j] = rnd.nextInt(3);
            if (rnd.nextInt(3) == 0 && i + 1 < GX && i + 1 != 6) { r.rock[i + 1][j] = true; r.rockVar[i + 1][j] = rnd.nextInt(3); }
        }
        int n = 2 + rnd.nextInt(2) + floorNo / 2;
        for (int k = 0; k < n; k++) {
            int[] pool = {FLY, FLY, GAPER, GAPER, POOTER, CLOTTY};
            int t = pool[rnd.nextInt(pool.length)];
            float x = 0, y = 0; int tries = 0;
            do {
                x = FLOOR_X0 + 30 + rnd.nextFloat() * (FLOOR_X1 - FLOOR_X0 - 60);
                y = FLOOR_Y0 + 25 + rnd.nextFloat() * (FLOOR_Y1 - FLOOR_Y0 - 50);
                tries++;
            } while (tries < 40 && (rockCell(r, x, y) || Math.hypot(x - MID_X, y - MID_Y) < 70
                     || nearDoor(r, x, y)));
            r.spawns.add(new float[]{t, x, y});
        }
    }

    StageRoomCatalog.Entity chooseRoomEntity(List<StageRoomCatalog.Entity> entities) {
        if (entities == null || entities.isEmpty()) return null;
        double total = 0;
        for (StageRoomCatalog.Entity e : entities) if (mapRoomEntity(e) >= 0 && e.weight > 0) total += e.weight;
        if (total <= 0) return null;
        double roll = rnd.nextDouble() * total;
        for (StageRoomCatalog.Entity e : entities) {
            if (mapRoomEntity(e) < 0 || e.weight <= 0) continue;
            roll -= e.weight;
            if (roll <= 0) return e;
        }
        return null;
    }

    int mapRoomEntity(StageRoomCatalog.Entity e) {
        if (e == null) return -1;
        switch (e.type) {
            case 10: return e.variant == 0 ? FROWNING_GAPER : e.variant == 1 ? GAPER : -1;
            case 11: return e.variant == 0 ? GUSHER : e.variant == 1 ? PACER : -1;
            case 12: return e.variant == 0 ? HORF : -1;
            case 13: return e.variant == 0 ? FLY : -1;
            case 14: return e.variant == 0 ? POOTER : -1;
            case 15: return e.variant == 0 ? CLOTTY : -1;
            case 21: return e.variant == 0 ? MAGGOT : -1;
            case 23: return e.variant == 0 ? CHARGER : -1;
            case 29: return e.variant == 0 ? HOPPER : -1;
            default: return -1;
        }
    }

    boolean rockCell(Floor.Room r, float x, float y) {
        int i = (int) ((x - FLOOR_X0) / CW), j = (int) ((y - FLOOR_Y0) / CH);
        for (int a = i - 1; a <= i + 1; a++) for (int b = j - 1; b <= j + 1; b++)
            if (a >= 0 && b >= 0 && a < GX && b < GY && r.rock[a][b]) return true;
        return false;
    }

    boolean nearDoor(Floor.Room r, float x, float y) {
        for (int d = 0; d < 4; d++) {
            if (floor.neighbor(r, d) == null) continue;
            float[] p = doorPos(d);
            if (Math.hypot(x - p[0], y - p[1]) < 60) return true;
        }
        return false;
    }

    int randomItem() {
        if (resourceCatalog != null && !resourceCatalog.isEmpty()) {
            int[] supported = new int[ITEMS.length];
            for (int i = 0; i < ITEMS.length; i++) supported[i] = Integer.parseInt(ITEMS[i][0]);
            return resourceCatalog.randomTreasureItem(rnd, owned, supported, 22);
        }
        List<Integer> pool = new ArrayList<>();
        for (int i = 0; i < ITEMS.length; i++) if (!owned.contains(Integer.parseInt(ITEMS[i][0]))) pool.add(Integer.parseInt(ITEMS[i][0]));
        if (pool.isEmpty()) return 22;
        return pool.get(rnd.nextInt(pool.size()));
    }

    String[] itemInfo(int id) {
        ResourceCatalog.Item item = resourceCatalog == null ? null : resourceCatalog.get(id);
        for (String[] fallback : ITEMS) {
            if (Integer.parseInt(fallback[0]) != id) continue;
            if (item != null && item.gfx != null && !item.gfx.isEmpty()) {
                String name = item.nameKey == null || item.nameKey.startsWith("#") ? fallback[2] : item.nameKey;
                String description = item.descriptionKey == null || item.descriptionKey.startsWith("#")
                        ? fallback[3] : item.descriptionKey;
                return new String[]{String.valueOf(item.id), item.gfx, name, description};
            }
            return fallback;
        }
        if (item != null && item.gfx != null && !item.gfx.isEmpty()) {
            return new String[]{String.valueOf(item.id), item.gfx, item.nameKey, item.descriptionKey};
        }
        return ITEMS[0];
    }

    /**
     * Door centers in the original 15x9 STB room grid.
     * STB door cells are (8,1), (15,5), (8,9), (1,5); each cell is 26 px
     * and the room's grid origin is one tile (26 px) inside the 468x312 canvas.
     */
    public static float[] doorPos(int d) {
        switch (d) {
            case 0: return new float[]{234, 52};
            case 1: return new float[]{416, 156};
            case 2: return new float[]{234, 260};
            default: return new float[]{52, 156};
        }
    }
    static final float[] DOOR_ROT = {0, 90, 180, 270};

    void enterRoom(Floor.Room r, int fromDir) {
        cur = r;
        if (!r.built) buildRoom(r);
        r.visited = true; r.seen = true;
        for (int d = 0; d < 4; d++) { Floor.Room n = floor.neighbor(r, d); if (n != null) n.seen = true; }
        if (r.type == Floor.TREASURE) r.unlocked = true;

        enemies.clear(); tears.clear(); fxs.clear(); bloodStains.clear(); pickups.clear(); bombList.clear(); doors.clear();
        seedAmbientFlies(r);
        for (float[] s : r.spawns) if (!r.cleared) spawnEnemy((int) s[0], s[1], s[2]);
        for (float[] p : r.pickups) addPickup((int) p[0], p[1], p[2], false);
        r.pickups.clear();

        // doors
        for (int d = 0; d < 4; d++) {
            Floor.Room n = floor.neighbor(r, d);
            if (n == null) continue;
            Door dr = new Door(); dr.dir = d;
            boolean treasureDoor = r.type == Floor.TREASURE || n.type == Floor.TREASURE;
            boolean bossDoor = r.type == Floor.BOSS || n.type == Floor.BOSS;
            dr.kind = treasureDoor ? 1 : bossDoor ? 2 : 0;
            String file = dr.kind == 1 ? "grid/door_02_treasureroomdoor.anm2"
                        : dr.kind == 2 ? "grid/door_10_bossroomdoor.anm2" : "grid/door_01_normaldoor.anm2";
            dr.a = inst(file, "Closed");
            Floor.Room tr = floor.treasure;
            dr.locked = dr.kind == 1 && !tr.unlocked;
            dr.open = r.cleared && !dr.locked;
            dr.a.play(dr.locked ? "KeyClosed" : dr.open ? "Opened" : "Closed", true);
            doors.add(dr);
        }

        // pedestal / trapdoor
        pedestal = null; trapdoorA = null;
        if (r.pedestalItem >= 0) {
            pedX = MID_X; pedY = MID_Y;
            pedestal = inst("005.100_collectible.anm2", r.pedestalTaken ? "Empty" : "Idle");
            String[] it = itemInfo(r.pedestalItem);
            pedestal.sheetOverride[1] = "items/collectibles/" + it[1];
        }
        if (r.trapdoor) trapdoorA = inst("grid/door_11_trapdoor.anm2", "Opened");

        // player entry position
        if (fromDir >= 0) {
            int opp = (fromDir + 2) % 4;
            switch (opp) {
                case 0: px = MID_X; py = FLOOR_Y0 + 18; break;
                case 1: px = FLOOR_X1 - 18; py = MID_Y; break;
                case 2: px = MID_X; py = FLOOR_Y1 - 12; break;
                default: px = FLOOR_X0 + 18; py = MID_Y; break;
            }
            vx = vy = 0;
        }
        fade = fromDir >= 0 ? 0 : 8; doorCd = 15;
        if (fromDir >= 0) audioEvents.add("door");
    }

    void spawnEnemy(int type, float x, float y) {
        Enemy e = new Enemy();
        e.type = type; e.x = x; e.y = y;
        float scale = 1f + 0.3f * floorNo;
        switch (type) {
            case FLY: e.hp = 4; e.r = 7; e.flying = true; e.a = inst("013.000_fly.anm2", "Fly"); break;
            case GAPER: e.hp = 14; e.r = 9; e.a = inst("010.001_gaper.anm2", "WalkHori"); e.a2 = inst("010.001_gaper.anm2", "Head"); break;
            case FROWNING_GAPER: e.hp = 10; e.r = 9; e.a = inst("010.000_frowning gaper.anm2", "WalkHori"); e.a2 = inst("010.000_frowning gaper.anm2", "Head"); break;
            case PACER: e.hp = 10; e.r = 9; e.a = inst("011.001_pacer.anm2", "WalkHori"); break;
            case POOTER: e.hp = 8; e.r = 8; e.flying = true; e.a = inst("014.000_pooter.anm2", "Fly"); e.cd = 40 + rnd.nextInt(60); break;
            case CLOTTY: e.hp = 15; e.r = 10; e.a = inst("015.000_clotty.anm2", "Idle"); e.cd = 20 + rnd.nextInt(30); break;
            case GUSHER: e.hp = 10; e.r = 10; e.a = inst("011.000_gusher.anm2", "WalkHori"); break;
            case HORF: e.hp = 10; e.r = 9; e.a = inst("012.000_horf.anm2", "Shake"); e.cd = 45 + rnd.nextInt(35); break;
            case HOPPER: e.hp = 10; e.r = 9; e.a = inst("029.000_hopper.anm2", "Idle"); e.cd = 25 + rnd.nextInt(30); break;
            case MAGGOT: e.hp = 15; e.r = 9; e.a = inst("021.000_maggot.anm2", "Move Hori"); break;
            case CHARGER: e.hp = 20; e.r = 11; e.a = inst("023.000_charger.anm2", "Move Hori"); e.cd = 45 + rnd.nextInt(35); break;
            case MONSTRO: e.hp = 220; e.r = 26; e.a = inst("020.000_monstro.anm2", "Walk"); e.cd = 60; break;
            // Never disguise an unsupported entity as Monstro. Unknown room-pool IDs are skipped
            // until their own original Repentance animation and behaviour are implemented.
            default: return;
        }
        e.hp *= scale; e.maxHp = e.hp;
        e.tx = x; e.ty = y;
        enemies.add(e);
    }

    void addPickup(int type, float x, float y, boolean fx) {
        Pickup p = new Pickup(); p.type = type; p.x = x; p.y = y;
        String f = type == P_HEART ? "005.011_heart.anm2" : type == P_HALF ? "005.012_heart (half).anm2"
                 : type == P_COIN ? "005.021_penny.anm2" : type == P_BOMB ? "005.041_bomb.anm2" : "005.031_key.anm2";
        p.a = inst(f, "Idle");
        pickups.add(p);
    }

    // ---- collision ----------------------------------------------------------------------------------------------------------
    boolean blocked(float x, float y, float r) {
        int i0 = (int) ((x - r - FLOOR_X0) / CW), i1 = (int) ((x + r - FLOOR_X0) / CW);
        int j0 = (int) ((y - r - FLOOR_Y0) / CH), j1 = (int) ((y + r - FLOOR_Y0) / CH);
        for (int i = Math.max(0, i0); i <= Math.min(GX - 1, i1); i++)
            for (int j = Math.max(0, j0); j <= Math.min(GY - 1, j1); j++) {
                if (!cur.rock[i][j]) continue;
                float cx = cellX(i), cy = cellY(j);
                float nx = Math.max(cx - CW / 2 + 2, Math.min(x, cx + CW / 2 - 2));
                float ny = Math.max(cy - CH / 2 + 2, Math.min(y, cy + CH / 2 - 2));
                if ((x - nx) * (x - nx) + (y - ny) * (y - ny) < r * r) return true;
            }
        return false;
    }

    // ---- update -----------------------------------------------------------------------------------------------------------------
    static final String[] WALK = {"WalkDown", "WalkLeft", "WalkUp", "WalkRight"};
    static final String[] HEAD = {"HeadDown", "HeadLeft", "HeadUp", "HeadRight"};

    static int dirOf(float x, float y, int fallback) {
        if (Math.abs(x) < 0.01f && Math.abs(y) < 0.01f) return fallback;
        if (Math.abs(x) > Math.abs(y)) return x < 0 ? 1 : 3;
        return y < 0 ? 2 : 0;
    }

    public void togglePause() {
        if (dead) return;
        paused = !paused;
        pauseScreen = paused ? inst("ui/pausescreen.anm2", "Appear") : null;
    }

    public void update() {
        tick++;
        if (paused) { if (pauseScreen != null) pauseScreen.update(1f); return; }
        if (fade > 0) fade--;
        if (msgTimer > 0) msgTimer--;
        if (dead) {
            deadTimer++;
            body.update(1f);
            if (tapPressed && deadTimer > 60) restart();
            tapPressed = false; bombPressed = itemPressed = false;
            return;
        }
        if (invuln > 0) invuln--;
        if (doorCd > 0) doorCd--;

        if (bombPressed && bombs > 0) { bombs--; BombE b = new BombE(); b.x = px; b.y = py + 2; b.a = inst("004.000_bomb.anm2", "Pulse"); bombList.add(b); audioEvents.add("bomb"); }
        if (itemPressed && activeItem == 45 && charge >= 4) { charge = 0; hp = Math.min(maxHp, hp + 2); audioEvents.add("active_item"); Fx f = new Fx(); f.x = px; f.y = py - 10; f.a = inst("1000.016_poof02.anm2", "Poof"); fxs.add(f); }
        bombPressed = itemPressed = false; tapPressed = false;

        updatePlayer();
        updateShooting();
        updateTears();
        updateEnemies();
        updateBombs();
        updatePickups();
        updateDoors();
        updateFx();
        updateAmbientFlies();
        checkClear();
        checkDoorsAndExit();
    }

    void updatePlayer() {
        float mag = (float) Math.hypot(moveX, moveY);
        float tx = 0, ty = 0;
        if (mag > 0.15f) { float k = Math.min(1f, mag) / mag; tx = moveX * k * speed; ty = moveY * k * speed; }
        vx += (tx - vx) * 0.4f; vy += (ty - vy) * 0.4f;
        float nx = px + vx; if (!blocked(nx, py, 8)) px = nx; else vx = 0;
        float ny = py + vy; if (!blocked(px, ny, 8)) py = ny; else vy = 0;
        px = Math.max(FLOOR_X0 + 12, Math.min(FLOOR_X1 - 12, px));
        py = Math.max(FLOOR_Y0 + 8, Math.min(FLOOR_Y1 - 4, py));

        boolean moving = Math.hypot(vx, vy) > 0.3f;
        boolean aiming = Math.hypot(aimX, aimY) > 0.3f;
        if (moving) bodyDir = dirOf(vx, vy, bodyDir);
        if (aiming) headDir = dirOf(aimX, aimY, headDir); else if (moving) headDir = dirOf(vx, vy, headDir);
        body.play(WALK[bodyDir], false);
        if (moving) { body.paused = false; body.update(1f); } else { body.paused = true; body.setFrame(0); }
        head.play(HEAD[headDir], false);
        head.setFrame(headShoot > 0 ? 2f : 0f);
        if (headShoot > 0) headShoot--;
    }

    void updateShooting() {
        if (fireCd > 0) fireCd--;
        if (Math.hypot(aimX, aimY) > 0.3f && fireCd == 0) {
            int d = dirOf(aimX, aimY, headDir);
            float dx = d == 1 ? -1 : d == 3 ? 1 : 0, dy = d == 2 ? -1 : d == 0 ? 1 : 0;
            int shots = triple ? 3 : 1;
            for (int s = 0; s < shots; s++) {
                float ang = (s - (shots - 1) / 2f) * 0.22f;
                float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang);
                float ddx = dx * ca - dy * sa, ddy = dx * sa + dy * ca;
                PTear t = new PTear();
                float side = (eyeSide % 2 == 0 ? -1 : 1) * 5f;
                t.x = px + dx * 6 + (dx == 0 ? side : 0); t.y = py - 16 + dy * 4 + (dy == 0 ? side : 0);
                t.vx = ddx * tearSpeed + vx * 0.5f; t.vy = ddy * tearSpeed + vy * 0.5f;
                t.life = tearLife; t.dmg = dmg; t.enemy = false;
                int variant = Math.max(1, Math.min(13, 3 + Math.round(dmg / 1.5f)));
                t.a = inst("002.000_tear.anm2", "RegularTear" + variant); t.a.paused = false;
                tears.add(t);
            }
            eyeSide++;
            fireCd = Math.max(3, Math.round(tearDelay)); headShoot = 5;
            audioEvents.add("shoot");
        }
    }

    void popTear(PTear t) {
        audioEvents.add("tearpoof");
        Fx f = new Fx(); f.x = t.x; f.y = t.y; f.a = inst("1000.012_tear poof_small.anm2", "Poof"); fxs.add(f);
    }

    void updateTears() {
        for (Iterator<PTear> it = tears.iterator(); it.hasNext(); ) {
            PTear t = it.next();
            t.x += t.vx; t.y += t.vy; t.age++;
            if (!t.enemy && t.age > t.life - 8) { t.vx *= 0.9f; t.vy *= 0.9f; t.y += 0.8f * (t.age - (t.life - 8)); }
            boolean wall = t.x < FLOOR_X0 || t.x > FLOOR_X1 || t.y < FLOOR_Y0 + 6 || t.y > FLOOR_Y1 + 4 || blocked(t.x, t.y + (t.enemy ? 0 : 8), 2);
            if (t.enemy) {
                t.a.update(1f);
                if (Math.hypot(t.x - px, t.y - (py - 8)) < 11 && invuln == 0 && !dead) { hurtPlayer(2, enemyName(t.sourceType)); popTear(t); it.remove(); continue; }
            } else {
                // Spoon Bender gently steers tears toward the nearest visible enemy.
                if (owned.contains(3)) {
                    Enemy target = null;
                    float best = 190f;
                    for (Enemy candidate : enemies) {
                        if (candidate.hidden || candidate.hp <= 0) continue;
                        float d = (float) Math.hypot(candidate.x - t.x, candidate.y - (t.y + 12));
                        if (d < best) { best = d; target = candidate; }
                    }
                    if (target != null) {
                        float tx = target.x - t.x, ty = target.y - (t.y + 12);
                        float m = Math.max(1f, (float) Math.hypot(tx, ty));
                        float speedNow = Math.max(2.5f, (float) Math.hypot(t.vx, t.vy));
                        t.vx = t.vx * 0.88f + tx / m * speedNow * 0.12f;
                        t.vy = t.vy * 0.88f + ty / m * speedNow * 0.12f;
                    }
                }
                // My Reflection turns tears back toward Isaac near the end of their flight.
                if (owned.contains(5) && t.age > Math.max(8, t.life * 0.62f)) {
                    float rx = px - t.x, ry = (py - 8) - t.y;
                    float rm = Math.max(1f, (float) Math.hypot(rx, ry));
                    float speedNow = Math.max(2.5f, (float) Math.hypot(t.vx, t.vy));
                    t.vx = t.vx * 0.72f + rx / rm * speedNow * 0.28f;
                    t.vy = t.vy * 0.72f + ry / rm * speedNow * 0.28f;
                    if (rm < 13f) { popTear(t); it.remove(); continue; }
                }
                t.a.update(1f);
                boolean hit = false;
                for (Enemy e : enemies) {
                    if (e.hidden) continue;
                    if (Math.hypot(t.x - e.x, (t.y + 12) - e.y) < e.r + 5) {
                        if (!e.invuln) damageEnemy(e, t.dmg);
                        hit = true; break;
                    }
                }
                if (hit) { popTear(t); it.remove(); continue; }
            }
            if (wall || t.age >= t.life + (t.enemy ? 60 : 0)) { popTear(t); it.remove(); }
        }
    }

    void damageEnemy(Enemy e, float d) { e.hp -= d; e.hurt = 3; audioEvents.add("enemy_hit"); }

    void hurtPlayer(int half) { hurtPlayer(half, "UNKNOWN"); }

    void hurtPlayer(int half, String cause) {
        if (invuln > 0 || dead || godMode) return;
        hp -= half; invuln = 60;
        if (hp <= 0) {
            hp = 0; dead = true; deadTimer = 0;
            deathCause = (cause == null || cause.isEmpty()) ? "UNKNOWN" : cause;
            try { deathScreenArt = new Anm2Instance(A("ui/death screen.anm2")).playFirst(); }
            catch (Exception ignored) { deathScreenArt = null; }
            audioEvents.add("player_death");
            body.play("Death", true); body.paused = false;
        } else {
            audioEvents.add("player_damage");
        }
    }

    static String enemyName(int type) {
        switch (type) {
            case FLY: return "FLY"; case GAPER: return "GAPER"; case POOTER: return "POOTER";
            case CLOTTY: return "CLOTTY"; case MONSTRO: return "MONSTRO"; case GUSHER: return "GUSHER";
            case HORF: return "HORF"; case HOPPER: return "HOPPER"; case MAGGOT: return "MAGGOT";
            case CHARGER: return "CHARGER"; case FROWNING_GAPER: return "FROWNING GAPER";
            case PACER: return "PACER"; default: return "UNKNOWN";
        }
    }

    PTear enemyTear(float x, float y, float dx, float dy, float speed, int sourceType) {
        float m = (float) Math.hypot(dx, dy); if (m < 1e-3) { dx = 0; dy = 1; m = 1; }
        PTear t = new PTear(); t.x = x; t.y = y; t.vx = dx / m * speed; t.vy = dy / m * speed;
        t.enemy = true; t.sourceType = sourceType; t.life = 90; t.a = inst("009.000_projectile.anm2", "RegularTear6");
        tears.add(t); return t;
    }

    boolean moveGround(Enemy e, float dx, float dy) {
        boolean moved = false;
        float nx = e.x + dx; if (!blocked(nx, e.y, e.r * 0.7f)) { e.x = nx; moved |= Math.abs(dx) > 0.01f; }
        float ny = e.y + dy; if (!blocked(e.x, ny, e.r * 0.7f)) { e.y = ny; moved |= Math.abs(dy) > 0.01f; }
        return moved;
    }

    void updateEnemies() {
        for (Iterator<Enemy> it = enemies.iterator(); it.hasNext(); ) {
            Enemy e = it.next();
            e.t++; if (e.hurt > 0) e.hurt--;
            float dx = px - e.x, dy = (py - 6) - e.y; float dist = (float) Math.max(1, Math.hypot(dx, dy));
            switch (e.type) {
                case FLY: {
                    e.vx = e.vx * 0.92f + dx / dist * 0.28f + (rnd.nextFloat() - 0.5f) * 0.25f;
                    e.vy = e.vy * 0.92f + dy / dist * 0.28f + (rnd.nextFloat() - 0.5f) * 0.25f;
                    float m = (float) Math.hypot(e.vx, e.vy); if (m > 1.5f) { e.vx *= 1.5f / m; e.vy *= 1.5f / m; }
                    e.x += e.vx; e.y += e.vy; e.a.update(1f); break;
                }
                case GAPER: case FROWNING_GAPER: case PACER: {
                    if (e.cd > 0) { e.cd--; moveGround(e, e.tx, e.ty); }   // sidestepping around a rock
                    else if (!moveGround(e, dx / dist * 1.0f, dy / dist * 1.0f)) {
                        float sgn = rnd.nextBoolean() ? 1 : -1;
                        if (Math.abs(dx) > Math.abs(dy)) { e.tx = 0; e.ty = sgn * 1.1f; } else { e.tx = sgn * 1.1f; e.ty = 0; }
                        e.cd = 18;
                    }
                    String want = Math.abs(dx) > Math.abs(dy) ? "WalkHori" : "WalkVert";
                    e.a.play(want, false); if (Math.abs(dx) > 2) e.faceX = dx < 0 ? -1 : 1; e.a.update(1f); e.a2.paused = true; break;
                }
                case POOTER: {
                    if (e.t % 50 == 1) { e.tx = FLOOR_X0 + 30 + rnd.nextFloat() * (FLOOR_X1 - FLOOR_X0 - 60); e.ty = FLOOR_Y0 + 25 + rnd.nextFloat() * (FLOOR_Y1 - FLOOR_Y0 - 50); }
                    float ax = e.tx - e.x, ay = e.ty - e.y, am = (float) Math.max(1, Math.hypot(ax, ay));
                    e.x += ax / am * 0.7f; e.y += ay / am * 0.7f;
                    if (e.state == 0) {
                        e.a.play("Fly", false); e.a.update(1f);
                        if (--e.cd <= 0) { e.state = 1; e.a.play("Attack", true); }
                    } else {
                        e.a.update(1f);
                        if (e.a.time >= 6 && e.cd == 0) { e.cd = -1; enemyTear(e.x, e.y - 8, dx, dy, 2.6f, e.type); }
                        if (e.a.finished) { e.state = 0; e.cd = 70 + rnd.nextInt(60); }
                    }
                    break;
                }
                case GUSHER: {
                    boolean vertical = Math.abs(dy) > Math.abs(dx);
                    float move = 0.78f;
                    if (vertical) {
                        moveGround(e, 0, Math.signum(dy) * move);
                        e.a.play("WalkVert", false);
                    } else {
                        moveGround(e, Math.signum(dx) * move, 0);
                        if (Math.abs(dx) > 2) e.faceX = dx < 0 ? -1 : 1;
                        e.a.play("WalkHori", false);
                    }
                    e.a.update(1f);
                    break;
                }
                case HORF: {
                    if (e.state == 0) {
                        e.a.play("Shake", false); e.a.update(1f);
                        if (--e.cd <= 0) {
                            e.state = 1; e.dir = 0; e.a.play("Attack", true);
                        }
                    } else {
                        e.a.update(1f);
                        if (e.a.time >= 8 && e.dir == 0) {
                            e.dir = 1;
                            enemyTear(e.x, e.y - 7, dx, dy, 2.8f, e.type);
                        }
                        if (e.a.finished) {
                            e.state = 0; e.cd = 48 + rnd.nextInt(38);
                            e.a.play("Shake", true);
                        }
                    }
                    break;
                }
                case HOPPER: {
                    if (e.state == 0) {
                        e.a.play("Idle", false); e.a.update(1f);
                        if (--e.cd <= 0) {
                            e.state = 1; e.cd = 18; e.a.play("Hop", true);
                            e.vx = dx / dist * 2.1f; e.vy = dy / dist * 2.1f;
                        }
                    } else {
                        e.cd--;
                        moveGround(e, e.vx, e.vy);
                        e.a.update(1f);
                        if (e.cd <= 0) {
                            e.state = 0; e.cd = 38 + rnd.nextInt(30);
                            e.a.play("Idle", true);
                        }
                    }
                    break;
                }
                case MAGGOT: {
                    String anim;
                    if (Math.abs(dx) > Math.abs(dy)) {
                        anim = "Move Hori";
                        if (Math.abs(dx) > 2) e.faceX = dx < 0 ? -1 : 1;
                        moveGround(e, dx / dist * 1.05f, 0);
                    } else if (dy < 0) {
                        anim = "Move Up"; moveGround(e, 0, -0.95f);
                    } else {
                        anim = "Move Down"; moveGround(e, 0, 0.95f);
                    }
                    e.a.play(anim, false); e.a.update(1f);
                    break;
                }
                case CHARGER: {
                    if (e.state == 0) {
                        e.a.play("Move Hori", false); e.a.update(1f);
                        if (Math.abs(dx) > 2) e.faceX = dx < 0 ? -1 : 1;
                        if (--e.cd <= 0 && dist < 170) {
                            String attack = Math.abs(dx) > Math.abs(dy) ? "Attack Hori" : dy < 0 ? "Attack Up" : "Attack Down";
                            e.a.play(attack, true);
                            e.vx = dx / dist * 3.2f; e.vy = dy / dist * 3.2f;
                            e.state = 1; e.cd = 20;
                        }
                    } else {
                        boolean moved = moveGround(e, e.vx, e.vy);
                        e.a.update(1f);
                        if (!moved || --e.cd <= 0) {
                            e.state = 0; e.cd = 52 + rnd.nextInt(35);
                            e.vx = e.vy = 0; e.a.play("Move Hori", true);
                        }
                    }
                    break;
                }
                case CLOTTY: {
                    if (e.state == 0) {
                        e.a.play("Idle", false); e.a.update(1f);
                        if (--e.cd <= 0) {
                            if (rnd.nextInt(10) < 6) { e.state = 1; e.a.play("Hop", true);
                                float ang = (float) (Math.atan2(dy, dx) + (rnd.nextFloat() - 0.5f) * 2.2f); e.vx = (float) Math.cos(ang) * 1.3f; e.vy = (float) Math.sin(ang) * 1.3f; }
                            else { e.state = 2; e.a.play("Attack", true); e.cd = 0; }
                        }
                    } else if (e.state == 1) {
                        e.a.update(1f); moveGround(e, e.vx, e.vy);
                        if (e.a.finished || e.a.time >= 19) { e.state = 0; e.cd = 30 + rnd.nextInt(30); }
                    } else {
                        e.a.update(1f);
                        if (e.a.time >= 12 && e.cd == 0) { e.cd = 1;
                            enemyTear(e.x, e.y - 8, 1, 0, 2.4f, e.type); enemyTear(e.x, e.y - 8, -1, 0, 2.4f, e.type);
                            enemyTear(e.x, e.y - 8, 0, 1, 2.4f, e.type); enemyTear(e.x, e.y - 8, 0, -1, 2.4f, e.type); }
                        if (e.a.finished) { e.state = 0; e.cd = 40 + rnd.nextInt(30); }
                    }
                    break;
                }
                default: updateMonstro(e, dx, dy, dist);
            }
            e.x = Math.max(FLOOR_X0 + 6, Math.min(FLOOR_X1 - 6, e.x));
            e.y = Math.max(FLOOR_Y0 + 6, Math.min(FLOOR_Y1 - 2, e.y));

            float contactDistance = (float) Math.hypot(px - e.x, (py - 6) - e.y);
            if (owned.contains(13) && !e.hidden && e.hp > 0 && contactDistance < e.r + 16
                    && e.t % 30 == 0 && !e.invuln) {
                damageEnemy(e, 1.5f);
            }
            if (!e.hidden && !dead && contactDistance < e.r + 7) {
                hurtPlayer(2, enemyName(e.type));
                if (invuln == 60) { float m = (float) Math.max(1, Math.hypot(px - e.x, py - e.y)); vx += (px - e.x) / m * 4; vy += (py - e.y) / m * 4; }
            }
            if (e.hp <= 0) {
                Fx stain = new Fx();
                stain.x = e.x; stain.y = e.y;
                String stainSize = e.type == MONSTRO ? "Size6BloodStains" : e.r >= 14 ? "Size3BloodStains" : "Size2BloodStains";
                stain.a = inst("1000.007_blood splat.anm2", stainSize);
                stain.a.paused = true;
                bloodStains.add(stain);
                Fx f = new Fx(); f.x = e.x; f.y = e.y - 4; f.a = inst("1000.002_blood explosion.anm2", e.type == MONSTRO ? "Poof_Large1" : "Poof_Small");
                f.sx = e.type == MONSTRO ? 1.6f : 1f; fxs.add(f);
                kills++; audioEvents.add("enemy_death"); it.remove();
            }
        }
    }

    void updateMonstro(Enemy e, float dx, float dy, float dist) {
        switch (e.state) {
            case 0: { // chase
                e.a.play("Walk", false); e.a.update(1f); if (e.a.finished) e.a.play("Walk", true);
                if (e.a.time >= 44) e.a.play("Walk", true);
                moveGround(e, dx / dist * 0.8f, dy / dist * 0.8f);
                if (Math.abs(dx) > 3) e.faceX = dx < 0 ? -1 : 1;
                if (--e.cd <= 0) { if (rnd.nextBoolean()) { e.state = 1; e.a.play("JumpUp", true); audioEvents.add("boss_jump"); } else { e.state = 4; e.a.play("Taunt", true); e.t = 0; } }
                break;
            }
            case 1: e.a.update(1f); if (e.a.finished) { e.state = 2; e.hidden = true; e.invuln = true; e.t = 0; } break;
            case 2: { // in the air: drift toward where the player stands
                e.x += (px - e.x) * 0.12f; e.y += (py - e.y) * 0.12f;
                if (e.t > 20) { e.hidden = false; e.state = 3; e.a.play("JumpDown", true); e.t = 0; }
                break;
            }
            case 3: {
                e.a.update(1f);
                if (e.a.time >= 33 && e.cd != -7) {
                    e.cd = -7; e.invuln = false;
                    for (int k = 0; k < 10; k++) { double ang = k * Math.PI * 2 / 10; enemyTear(e.x, e.y - 6, (float) Math.cos(ang), (float) Math.sin(ang), 2.3f, e.type); }
                    if (Math.hypot(px - e.x, py - e.y) < 34) hurtPlayer(2, enemyName(e.type));
                }
                if (e.a.finished) { e.state = 0; e.cd = 70 + rnd.nextInt(50); e.invuln = false; }
                break;
            }
            default: { // spit
                e.a.update(1f);
                if (e.a.time == 24 || e.a.time == 40) {
                    audioEvents.add("boss_spit");
                    for (int k = -2; k <= 2; k++) { double ang = Math.atan2(dy, dx) + k * 0.28; enemyTear(e.x, e.y - 8, (float) Math.cos(ang), (float) Math.sin(ang), 2.8f, e.type); }
                }
                if (e.a.finished) { e.state = 0; e.cd = 70 + rnd.nextInt(50); }
            }
        }
    }

    void updateBombs() {
        for (Iterator<BombE> it = bombList.iterator(); it.hasNext(); ) {
            BombE b = it.next();
            b.a.update(1f); b.fuse--;
            if (b.fuse > 0) continue;
            Fx f = new Fx(); f.x = b.x; f.y = b.y; f.a = inst("1000.001_bomb explosion.anm2", "Explosion"); fxs.add(f);
            audioEvents.add("explosion");
            for (Enemy e : enemies) if (!e.invuln && Math.hypot(e.x - b.x, e.y - b.y) < 62) damageEnemy(e, e.type == MONSTRO ? 40 : 60);
            if (Math.hypot(px - b.x, py - b.y) < 46) hurtPlayer(2, "EXPLOSION");
            boolean brokeRock = false;
            for (int i = 0; i < GX; i++) for (int j = 0; j < GY; j++) {
                if (cur.rock[i][j] && Math.hypot(cellX(i) - b.x, cellY(j) - b.y) < 56) {
                    cur.rock[i][j] = false; brokeRock = true;
                }
            }
            if (brokeRock) audioEvents.add("rock_break");
            it.remove();
        }
    }

    void updatePickups() {
        for (Iterator<Pickup> it = pickups.iterator(); it.hasNext(); ) {
            Pickup p = it.next();
            p.a.update(1f);
            if (p.taken) { if (p.a.finished) it.remove(); continue; }
            if (owned.contains(53)) {
                float dx = px - p.x, dy = py - p.y;
                float distance = (float) Math.hypot(dx, dy);
                if (distance < 112f && distance > 14f) {
                    float pull = Math.min(2.2f, 0.9f + (112f - distance) * 0.018f);
                    p.x += dx / distance * pull;
                    p.y += dy / distance * pull;
                }
            }
            if (Math.hypot(px - p.x, py - p.y) < 14) {
                boolean ok = true;
                switch (p.type) {
                    case P_HEART: if (hp >= maxHp) ok = false; else hp = Math.min(maxHp, hp + 2); break;
                    case P_HALF: if (hp >= maxHp) ok = false; else hp = Math.min(maxHp, hp + 1); break;
                    case P_COIN: if (coins >= 99) ok = false; else coins = Math.min(99, coins + 1); break;
                    case P_BOMB: if (bombs >= 99) ok = false; else bombs = Math.min(99, bombs + 1); break;
                    default: if (keys >= 99) ok = false; else keys = Math.min(99, keys + 1);
                }
                if (ok) { p.taken = true; p.a.play("Collect", true); audioEvents.add(pickupSound(p.type)); }
            }
        }
        // pedestal
        if (pedestal != null && !cur.pedestalTaken && Math.hypot(px - pedX, py - pedY) < 16) takeItem(cur.pedestalItem);
        if (pedestal != null) pedestal.update(1f);
        if (trapdoorA != null) {
            trapdoorA.update(1f);
            if (Math.hypot(px - MID_X, py - MID_Y) < 18) { floorNo++; newFloor(); }
        }
    }

    static String pickupSound(int type) {
        switch (type) {
            case P_COIN: return "pickup_coin";
            case P_KEY: return "pickup_key";
            case P_BOMB: return "pickup_bomb";
            case P_HEART: case P_HALF: return "pickup_heart";
            default: return "pickup";
        }
    }

    void takeItem(int id) {
        cur.pedestalTaken = true; pedestal.play("Empty", true); owned.add(id); audioEvents.add("item");
        String[] it = itemInfo(id);
        switch (id) {
            case 1: tearDelay *= 0.75f; break;
            case 2: triple = true; break;
            case 3: /* homing is applied while owned */ break;
            case 4: dmg = dmg * 1.5f + 0.5f; break;
            case 5: /* returning tears are applied while owned */ break;
            case 6: tearDelay *= 0.6f; tearLife = (int) (tearLife * 0.75f); break;
            case 7: dmg += 1f; break;
            case 12: maxHp += 2; hp += 2; dmg *= 1.3f; speed += 0.2f; break;
            case 13: speed += 0.2f; break;
            case 14: speed += 0.35f; tearLife += 6; break;
            case 15: case 22: case 23: case 24: case 25: case 26: maxHp += 2; hp += 2; break;
            case 16: maxHp += 4; hp += 4; break;
            case 17: keys = Math.min(99, keys + 99); break;
            case 18: coins = Math.min(99, coins + 99); break;
            case 19: bombs = Math.min(99, bombs + 10); break;
            case 27: case 28: speed += 0.3f; break;
            case 32: tearDelay *= 0.8f; break;
            case 53: /* pickup attraction is applied while owned */ break;
            case 74: coins = Math.min(99, coins + 25); break;
            case 51: dmg += 1f; break;
            case 45: activeItem = 45; charge = 4; break;
        }
        say(it[2], it[3]);
    }

    void updateDoors() {
        for (Door d : doors) {
            d.a.update(1f);
            if (d.a.finished) {
                if (d.a.animName().equals("Open") || d.a.animName().equals("KeyOpen")) { d.a.play("Opened", true); audioEvents.add("door"); }
            }
        }
    }

    void updateFx() {
        for (Iterator<Fx> it = fxs.iterator(); it.hasNext(); ) { Fx f = it.next(); f.a.update(1f); if (f.a.finished) it.remove(); }
    }

    void checkClear() {
        if (cur.cleared || !enemies.isEmpty()) return;
        cur.cleared = true; roomsCleared++; audioEvents.add("clear");
        for (Door d : doors) if (!d.locked) { d.open = true; d.a.play("Open", true); }
        if (activeItem >= 0 && charge < 4) charge++;
        if (cur.type == Floor.BOSS) {
            cur.trapdoor = true; trapdoorA = inst("grid/door_11_trapdoor.anm2", "Opened");
            cur.pedestalItem = randomItem(); pedX = MID_X; pedY = MID_Y - 52;
            pedestal = inst("005.100_collectible.anm2", "Idle");
            pedestal.sheetOverride[1] = "items/collectibles/" + itemInfo(cur.pedestalItem)[1];
            return;
        }
        int roll = rnd.nextInt(100);
        if (roll < 45) {
            int[] kinds = {P_HEART, P_HEART, P_HALF, P_COIN, P_COIN, P_BOMB, P_KEY};
            int k = kinds[rnd.nextInt(kinds.length)];
            if ((k == P_HEART || k == P_HALF) && hp >= maxHp) k = P_COIN;
            addPickup(k, MID_X + (rnd.nextFloat() - 0.5f) * 40, MID_Y + (rnd.nextFloat() - 0.5f) * 30, true);
        }
    }

    void checkDoorsAndExit() {
        if (doorCd > 0) return;
        for (Door d : doors) {
            float[] p = doorPos(d.dir);
            boolean at;
            switch (d.dir) {
                case 0: at = py <= FLOOR_Y0 + 10 && Math.abs(px - MID_X) < 20 && moveY < -0.3f; break;
                case 1: at = px >= FLOOR_X1 - 14 && Math.abs(py - MID_Y) < 20 && moveX > 0.3f; break;
                case 2: at = py >= FLOOR_Y1 - 5 && Math.abs(px - MID_X) < 20 && moveY > 0.3f; break;
                default: at = px <= FLOOR_X0 + 14 && Math.abs(py - MID_Y) < 20 && moveX < -0.3f;
            }
            if (!at) continue;
            if (d.locked) {
                if (keys > 0) { keys--; d.locked = false; floor.treasure.unlocked = true; d.a.play("KeyOpen", true); d.open = true; audioEvents.add("door"); }
                continue;
            }
            if (d.open && d.a.animName().equals("Opened")) {
                Floor.Room n = floor.neighbor(cur, d.dir);
                if (n != null) { enterRoom(n, d.dir); return; }
            }
        }
    }

    // ---- rendering ---------------------------------------------------------------------------------------------------------------------------------------------
    public void render(Gfx g) {
        String bd = "backdrop/" + THEMES[theme()] + ".png";
        g.drawRegion(bd, 0, 0, QW, QH, new float[]{1, 0, 0, 1, 0, 0}, 0xFFFFFFFF);
        g.drawRegion(bd, 0, 0, QW, QH, new float[]{-1, 0, 0, 1, ROOM_W, 0}, 0xFFFFFFFF);
        g.drawRegion(bd, 0, 0, QW, QH, new float[]{1, 0, 0, -1, 0, ROOM_H}, 0xFFFFFFFF);
        g.drawRegion(bd, 0, 0, QW, QH, new float[]{-1, 0, 0, -1, ROOM_W, ROOM_H}, 0xFFFFFFFF);

        for (Door d : doors) { float[] p = doorPos(d.dir); d.a.draw(g, p[0], p[1], 1f, 1f, DOOR_ROT[d.dir], 0xFFFFFFFF); }
        if (trapdoorA != null) trapdoorA.draw(g, MID_X, MID_Y, 1f);

        // rocks
        Anm2Instance rk = rockInst();
        for (int i = 0; i < GX; i++) for (int j = 0; j < GY; j++)
            if (cur.rock[i][j]) { rk.play("normal", true); rk.setFrame(cur.rockVar[i][j]); rk.paused = true; rk.draw(g, cellX(i), cellY(j), 1f); }

        // Persistent blood decals use the original game's stain animation sheet.
        for (Fx stain : bloodStains) stain.a.draw(g, stain.x, stain.y, 1f);
        // Ambient background insects: the original game's tiny-fly sprite, not a custom placeholder.
        for (AmbientFly fly : ambientFlies) fly.a.draw(g, fly.x, fly.y, 0.65f);

        if (pedestal != null) {
            g.drawRegion("items/levelitem_001_itemaltar.png", 0, 0, 32, 32, new float[]{1, 0, 0, 1, pedX - 16, pedY - 24}, 0xFFFFFFFF);
            pedestal.draw(g, pedX, pedY, 1f);
        }
        for (Pickup p : pickups) p.a.draw(g, p.x, p.y, 1f);
        for (BombE b : bombList) b.a.draw(g, b.x, b.y, 1f);

        // sorted by y: enemies, player, player tears
        List<Object[]> list = new ArrayList<>();
        for (Enemy e : enemies) if (!e.hidden) list.add(new Object[]{e.y, e});
        list.add(new Object[]{py, this});
        for (PTear t : tears) if (!t.enemy) list.add(new Object[]{t.y, t});
        list.sort((a, b) -> Float.compare((Float) a[0], (Float) b[0]));
        for (Object[] o : list) {
            if (o[1] instanceof Enemy) drawEnemy(g, (Enemy) o[1]);
            else if (o[1] instanceof PTear) { PTear t = (PTear) o[1]; t.a.draw(g, t.x, t.y, 1f); }
            else drawPlayer(g);
        }
        for (PTear t : tears) if (t.enemy) t.a.draw(g, t.x, t.y - 6, 1f);
        for (Fx f : fxs) f.a.draw(g, f.x, f.y, f.sx, f.sx, 0f, 0xFFFFFFFF);
        for (Enemy e : enemies) if (e.hidden) { /* monstro in the air: show a small shadow */ g.fillRect(e.x - 14, e.y + 8, 28, 6, 0x66000000); }

        // Original Repentance light-gradient mask: darken the room, preserving a soft pool around Isaac.
        g.applyRoomDarkness(px, py);
        drawHud(g);
        if (fade > 0) g.fillRect(0, 0, ROOM_W, ROOM_H, ((int) (255f * fade / 8f) << 24));
        if (mapExpanded) drawExpandedMap(g);
    }

    private void drawExpandedMap(Gfx g) {
        if (floor == null || cur == null) return;
        g.fillRect(0, 0, ROOM_W, ROOM_H, 0xA0000000);
        // Repentance's large minimap uses 17x15 room spacing and the minimap2 ANM2.
        hud("ui/minimap2.anm2", "Frame").draw(g, MID_X - 80f, MID_Y - 60f, 2.5f);
        final float scale = 1.5f;
        for (Floor.Room r : floor.rooms) {
            if (!r.seen) continue;
            String anim = r == cur ? "RoomCurrent" : r.visited ? "RoomVisited" : "RoomUnvisited";
            float rx = MID_X - 13f * scale + (r.gx - 2) * 17f * scale;
            float ry = MID_Y - 12f * scale + (r.gy - 2) * 15f * scale;
            hud("ui/minimap2.anm2", anim).draw(g, rx, ry, scale);
            if (r.type == Floor.TREASURE) {
                hud("ui/minimap_icons.anm2", "IconTreasureRoom").draw(g, rx - 2f * scale, ry - 2f * scale, scale);
            } else if (r.type == Floor.BOSS) {
                hud("ui/minimap_icons.anm2", "IconBoss").draw(g, rx - 2f * scale, ry - 2f * scale, scale);
            }
        }
    }

    Anm2Instance rockInst() {
        if (rockA[0] == null) {
            rockA[0] = inst("grid/grid_rock.anm2", "normal");
        }
        String sheet = "grid/" + ROCKSHEET[theme()] + ".png";
        rockA[0].sheetOverride[0] = sheet; rockA[0].sheetOverride[1] = sheet;
        return rockA[0];
    }

    void drawEnemy(Gfx g, Enemy e) {
        int tint = e.hurt > 0 ? 0xFFFF8080 : 0xFFFFFFFF;
        float sx = (e.type == GAPER || e.type == FROWNING_GAPER || e.type == PACER || e.type == MONSTRO || e.type == GUSHER
                || e.type == MAGGOT || e.type == CHARGER) ? e.faceX : 1f;
        if (((e.type == GAPER || e.type == FROWNING_GAPER || e.type == PACER || e.type == GUSHER)
                    && e.a.animName().equals("WalkVert"))
                || (e.type == MAGGOT && !e.a.animName().equals("Move Hori"))
                || (e.type == CHARGER && !e.a.animName().endsWith("Hori"))) sx = 1f;
        e.a.draw(g, e.x, e.y, sx, 1f, 0f, tint);
        if (e.a2 != null) e.a2.draw(g, e.x, e.y, sx, 1f, 0f, tint);
    }

    void drawPlayer(Gfx g) {
        int argb = (invuln > 0 && (tick / 2) % 2 == 0) ? 0x66FFFFFF : 0xFFFFFFFF;
        body.draw(g, px, py, 1f, 1f, 0f, argb);
        if (!dead) head.draw(g, px, py, 1f, 1f, 0f, argb);
    }

    Anm2Instance hud(String path, String anim) {
        String k = path + "#" + anim;
        Anm2Instance a = hudA.get(k);
        if (a == null) { a = inst(path, anim); a.paused = true; hudA.put(k, a); }
        return a;
    }

    void drawHud(Gfx g) {
        // hearts
        int containers = maxHp / 2;
        for (int i = 0; i < containers; i++) {
            int full = hp - i * 2;
            String an = full >= 2 ? "RedHeartFull" : full == 1 ? "RedHeartHalf" : "EmptyHeart";
            hud("ui/ui_hearts.anm2", an).draw(g, 20 + (i % 6) * 15, 14 + (i / 6) * 14, 1f);
        }
        // counters
        hud("005.021_penny.anm2", "Idle").draw(g, 20, 40, 0.6f);
        Font.drawShadow(g, "" + coins, 28, 36, 2, 0xFFFFFFFF);
        hud("005.041_bomb.anm2", "Idle").draw(g, 20, 54, 0.6f);
        Font.drawShadow(g, "" + bombs, 28, 50, 2, 0xFFFFFFFF);
        hud("005.031_key.anm2", "Idle").draw(g, 20, 68, 0.6f);
        Font.drawShadow(g, "" + keys, 28, 64, 2, 0xFFFFFFFF);

        // active item + charge
        if (activeItem >= 0) {
            g.fillRect(20, 76, 24, 24, 0x88000000);
            Anm2Instance it = hud("005.100_collectible.anm2", "Empty");
            Font.drawShadow(g, "ITEM", 20, 104, 2, charge >= 4 ? 0xFF80FF80 : 0xFFAAAAAA);
            for (int c = 0; c < 4; c++) g.fillRect(20 + c * 7, 92 + 18, 6, 3, c < charge ? 0xFFFFE060 : 0xFF404040);
        }

        // Original Repentance minimap room animations.
        float mx0 = ROOM_W - 70, my0 = 12;
        hud("ui/minimap1.anm2", "Frame").draw(g, mx0 + 4, my0 + 4, 1f);
        for (Floor.Room r : floor.rooms) {
            if (!r.seen) continue;
            String anim = r == cur ? "RoomCurrent" : r.visited ? "RoomVisited" : "RoomUnvisited";
            float rx = mx0 + 9 + (r.gx - 2) * 9;
            float ry = my0 + 9 + (r.gy - 2) * 8;
            hud("ui/minimap1.anm2", anim).draw(g, rx, ry, 1f);
            // Repentance's native 16x16 map markers sit at the room origin;
            // the room tile itself is inset by the minimap ANM2 pivot.
            if (r.type == Floor.TREASURE) {
                hud("ui/minimap_icons.anm2", "IconTreasureRoom").draw(g, rx, ry, 1f);
            } else if (r.type == Floor.BOSS) {
                hud("ui/minimap_icons.anm2", "IconBoss").draw(g, rx, ry, 1f);
            }
        }
        if (paused && pauseScreen != null) pauseScreen.draw(g, MID_X, MID_Y, 1f);
        // messages
        if (msgTimer > 0) {
            int a = Math.min(255, msgTimer * 12) << 24;
            Font.drawShadow(g, msg1, MID_X - Font.width(msg1, 2) / 2, 118, 2, 0xFFFFFF | a);
            if (!msg2.isEmpty()) Font.drawShadow(g, msg2, MID_X - Font.width(msg2, 2) / 2, 132, 2, 0xFFE0A0 | a);
        }
        if (dead && deadTimer > 40) {
            g.fillRect(0, 0, ROOM_W, ROOM_H, 0xCC120D0D);
            // Use the player's imported official death-screen animation when available.
            if (deathScreenArt != null) {
                deathScreenArt.update(1f);
                deathScreenArt.draw(g, MID_X, MID_Y, 1f);
            }
            Font.drawShadow(g, "ISAAC'S LAST WILL", MID_X - Font.width("ISAAC'S LAST WILL", 3) / 2, 78, 3, 0xFFFFE6C0);
            Font.drawShadow(g, "KILLED BY " + deathCause, MID_X - Font.width("KILLED BY " + deathCause, 2) / 2, 132, 2, 0xFFFFFFFF);
            String s = "FLOOR " + (floorNo + 1) + "  KILLS " + kills;
            Font.drawShadow(g, s, MID_X - Font.width(s, 2) / 2, 158, 2, 0xFFFFFFFF);
            if (deadTimer > 60) Font.drawShadow(g, "TAP TO RETRY", MID_X - Font.width("TAP TO RETRY", 2) / 2, 188, 2, 0xFFFFE6C0);
        }
    }

    /** IDs currently collected in this run, for the persistent collection profile. */
    public int[] ownedItems() {
        int[] result = new int[owned.size()];
        for (int i = 0; i < owned.size(); i++) result[i] = owned.get(i);
        return result;
    }

    /** Begin a genuinely fresh run in the selected save slot. */
    public void beginNewRun(long newSeed) {
        seed = newSeed;
        rnd.setSeed(newSeed);
        restart();
    }

    /** Capture the stable simulation state. Transient visual effects are intentionally omitted. */
    public RunState capture() {
        RunState state = new RunState();
        state.seed = seed;
        state.random = rnd;
        state.floorNo = floorNo;
        state.hp = hp; state.maxHp = maxHp; state.bombs = bombs;
        state.keys = keys; state.coins = coins;
        state.tearLife = tearLife; state.activeItem = activeItem; state.charge = charge;
        state.kills = kills; state.roomsCleared = roomsCleared;
        state.dmg = dmg; state.tearDelay = tearDelay; state.speed = speed; state.tearSpeed = tearSpeed;
        state.triple = triple;
        state.owned = ownedItems();
        state.floor = floor;
        state.roomX = cur == null ? floor.start.gx : cur.gx;
        state.roomY = cur == null ? floor.start.gy : cur.gy;
        state.tick = tick;
        state.px = px; state.py = py; state.vx = vx; state.vy = vy;
        state.bodyDir = bodyDir; state.headDir = headDir;
        state.fireCd = fireCd; state.headShoot = headShoot; state.eyeSide = eyeSide;
        state.invuln = invuln; state.doorCd = doorCd;

        state.enemies = new RunState.EnemyState[enemies.size()];
        for (int i = 0; i < enemies.size(); i++) {
            Enemy e = enemies.get(i);
            RunState.EnemyState v = new RunState.EnemyState();
            v.type=e.type; v.t=e.t; v.state=e.state; v.hurt=e.hurt; v.cd=e.cd; v.dir=e.dir;
            v.x=e.x; v.y=e.y; v.vx=e.vx; v.vy=e.vy; v.hp=e.hp; v.maxHp=e.maxHp; v.r=e.r;
            v.tx=e.tx; v.ty=e.ty; v.faceX=e.faceX;
            v.flying=e.flying; v.invuln=e.invuln; v.hidden=e.hidden;
            state.enemies[i]=v;
        }
        state.pickups = new RunState.PickupState[pickups.size()];
        for (int i = 0; i < pickups.size(); i++) {
            Pickup p = pickups.get(i);
            RunState.PickupState v = new RunState.PickupState();
            v.type=p.type; v.x=p.x; v.y=p.y; v.taken=p.taken;
            state.pickups[i]=v;
        }
        state.activeBombs = new RunState.BombState[bombList.size()];
        for (int i = 0; i < bombList.size(); i++) {
            BombE b = bombList.get(i);
            RunState.BombState v = new RunState.BombState();
            v.x=b.x; v.y=b.y; v.fuse=b.fuse;
            state.activeBombs[i]=v;
        }
        state.tears = new RunState.TearState[tears.size()];
        for (int i = 0; i < tears.size(); i++) {
            PTear t = tears.get(i);
            RunState.TearState v = new RunState.TearState();
            v.x=t.x; v.y=t.y; v.vx=t.vx; v.vy=t.vy; v.h=t.h;
            v.dmg=t.dmg; v.age=t.age; v.life=t.life; v.enemy=t.enemy; v.pop=t.pop;
            state.tears[i]=v;
        }
        return state;
    }

    /** Restore a saved run and rebuild renderer/animation objects from the imported resources. */
    public void applyState(RunState state) {
        if (state == null) return;
        seed = state.seed;
        if (state.random != null) rnd = state.random;
        else rnd.setSeed(state.seed);
        floorNo=state.floorNo;
        loadStageRoomCatalog();
        hp=state.hp; maxHp=state.maxHp;
        bombs=state.bombs; keys=state.keys; coins=state.coins;
        tearLife=state.tearLife; activeItem=state.activeItem; charge=state.charge;
        kills=state.kills; roomsCleared=state.roomsCleared;
        dmg=state.dmg; tearDelay=state.tearDelay; speed=state.speed; tearSpeed=state.tearSpeed;
        triple=state.triple;
        owned.clear();
        if (state.owned != null) for (int id : state.owned) owned.add(id);
        floor = state.floor == null ? Floor.generate(rnd, floorNo) : state.floor;
        cur = floor.at(state.roomX, state.roomY);
        if (cur == null) cur = floor.start;

        Anm2 player = A(character.animationPath);
        if (character.sheetPath != null && !character.sheetPath.isEmpty())
            player.sheets.put(0, character.sheetPath);
        body = new Anm2Instance(player); head = new Anm2Instance(player);
        bodyDir = Math.max(0, Math.min(3, state.bodyDir));
        headDir = Math.max(0, Math.min(3, state.headDir));
        body.play(WALK[bodyDir], true); body.paused = true;
        head.play(HEAD[headDir], true); head.paused = true;

        enterRoom(cur, -1);
        enemies.clear(); pickups.clear(); tears.clear(); bombList.clear(); fxs.clear();
        if (state.enemies != null) for (RunState.EnemyState v : state.enemies) {
            if (v == null) continue;
            spawnEnemy(v.type, v.x, v.y);
            Enemy e = enemies.get(enemies.size()-1);
            e.t=v.t; e.state=v.state; e.hurt=v.hurt; e.cd=v.cd; e.dir=v.dir;
            e.x=v.x; e.y=v.y; e.vx=v.vx; e.vy=v.vy; e.hp=v.hp; e.maxHp=v.maxHp; e.r=v.r;
            e.tx=v.tx; e.ty=v.ty; e.faceX=v.faceX;
            e.flying=v.flying; e.invuln=v.invuln; e.hidden=v.hidden;
        }
        if (state.pickups != null) for (RunState.PickupState v : state.pickups) {
            if (v == null) continue;
            addPickup(v.type, v.x, v.y, false);
            pickups.get(pickups.size()-1).taken = v.taken;
        }
        if (state.activeBombs != null) for (RunState.BombState v : state.activeBombs) {
            if (v == null) continue;
            BombE b = new BombE();
            b.x=v.x; b.y=v.y; b.fuse=v.fuse;
            b.a=inst("004.000_bomb.anm2", "Pulse");
            bombList.add(b);
        }
        if (state.tears != null) for (RunState.TearState v : state.tears) {
            if (v == null) continue;
            PTear t = new PTear();
            t.x=v.x; t.y=v.y; t.vx=v.vx; t.vy=v.vy; t.h=v.h;
            t.dmg=v.dmg; t.age=v.age; t.life=v.life; t.enemy=v.enemy; t.pop=v.pop;
            if (t.enemy) {
                t.a=inst("009.000_projectile.anm2", "RegularTear6");
            } else {
                int variant=Math.max(1, Math.min(13, 3 + Math.round(t.dmg / 1.5f)));
                t.a=inst("002.000_tear.anm2", "RegularTear" + variant);
                t.a.paused=false;
            }
            tears.add(t);
        }
        if (cur.pedestalItem >= 0 && !cur.pedestalTaken) {
            pedestal = inst("005.100_collectible.anm2", "Idle");
            pedestal.sheetOverride[1] = "items/collectibles/" + itemInfo(cur.pedestalItem)[1];
            pedX = MID_X; pedY = MID_Y - 52;
        } else pedestal = null;
        trapdoorA = cur.trapdoor ? inst("grid/door_11_trapdoor.anm2", "Opened") : null;

        tick=state.tick; px=state.px; py=state.py; vx=state.vx; vy=state.vy;
        fireCd=state.fireCd; headShoot=state.headShoot; eyeSide=state.eyeSide;
        invuln=state.invuln; doorCd=state.doorCd;
        dead=false; deadTimer=0; fade=0; msgTimer=0; msg1=""; msg2="";
        moveX=moveY=aimX=aimY=0; bombPressed=itemPressed=tapPressed=false;
    }


}
