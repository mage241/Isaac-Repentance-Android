import com.mage.isaacnative.core.*;
import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import javax.imageio.ImageIO;

/** Plays the game core headless with a bot and writes screenshots of key moments. */
public class DesktopTest {
    static File gfxDir;
    static Map<String, BufferedImage> cache = new HashMap<>();
    static Set<String> missing = new TreeSet<>();

    static BufferedImage img(String p) {
        if (cache.containsKey(p)) return cache.get(p);
        BufferedImage b = null;
        try { File f = new File(gfxDir, p); if (f.exists()) b = ImageIO.read(f); else missing.add(p); } catch (IOException e) { missing.add(p + " (" + e + ")"); }
        cache.put(p, b);
        return b;
    }

    static class G2 implements Gfx {
        Graphics2D g; int S;
        public void fillRect(float x, float y, float w, float h, int argb) {
            g.setColor(new Color(argb, true));
            g.fill(new java.awt.geom.Rectangle2D.Float(x * S, y * S, w * S, h * S));
        }
        public void drawRegion(String sheet, int sx, int sy, int sw, int sh, float[] m, int argb) {
            BufferedImage im = img(sheet);
            if (im == null) return;
            int cx = Math.max(0, sx), cy = Math.max(0, sy);
            int cw = Math.min(sx + sw, im.getWidth()) - cx, ch = Math.min(sy + sh, im.getHeight()) - cy;
            if (cw <= 0 || ch <= 0) return;
            BufferedImage sub = im.getSubimage(cx, cy, cw, ch);
            AffineTransform old = g.getTransform();
            g.scale(S, S);
            g.transform(new AffineTransform(m[0], m[1], m[2], m[3], m[4], m[5]));
            g.translate(cx - sx, cy - sy);
            int al = (argb >>> 24) & 255;
            if (al != 255) g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, al / 255f));
            if ((argb & 0xFFFFFF) != 0xFFFFFF) {
                BufferedImage t = new BufferedImage(cw, ch, BufferedImage.TYPE_INT_ARGB);
                for (int y = 0; y < ch; y++) for (int x = 0; x < cw; x++) {
                    int p = sub.getRGB(x, y);
                    int r = ((p >> 16) & 255) * ((argb >> 16) & 255) / 255, gg = ((p >> 8) & 255) * ((argb >> 8) & 255) / 255, b = (p & 255) * (argb & 255) / 255;
                    t.setRGB(x, y, (p & 0xFF000000) | (r << 16) | (gg << 8) | b);
                }
                sub = t;
            }
            g.drawImage(sub, 0, 0, null);
            g.setComposite(AlphaComposite.SrcOver);
            g.setTransform(old);
        }
    }

    static final G2 gfx = new G2();

    static void shot(Game game, String name) throws IOException {
        int S = 3;
        BufferedImage out = new BufferedImage(Game.ROOM_W * S, Game.ROOM_H * S, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setColor(Color.BLACK); g.fillRect(0, 0, out.getWidth(), out.getHeight());
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        gfx.g = g; gfx.S = S;
        game.render(gfx);
        g.dispose();
        ImageIO.write(out, "png", new File(outDir, name + ".png"));
    }
    static String outDir;

    // ---- bot ---------------------------------------------------------------
    static int roomStart = 0;
    static void bot(Game g) {
        g.moveX = g.moveY = g.aimX = g.aimY = 0;
        if (g.dead) { g.tapPressed = true; return; }
        Game.Enemy best = null; double bd = 1e9;
        for (Game.Enemy e : g.enemies) { if (e.hidden) continue; double d = Math.hypot(e.x - g.px, e.y - g.py); if (d < bd) { bd = d; best = e; } }
        if (best != null) {
            if (g.tick - roomStart > 500) { // stuck: wander so we get a new angle on the enemy
                int ph = (g.tick / 35) % 4;
                g.moveX = ph == 0 ? 1 : ph == 2 ? -1 : 0; g.moveY = ph == 1 ? 1 : ph == 3 ? -1 : 0;
                g.aimX = Math.signum(best.x - g.px); g.aimY = 0;
                if (Math.abs(best.y - g.py) > Math.abs(best.x - g.px)) { g.aimX = 0; g.aimY = Math.signum(best.y - g.py); }
                return;
            }
            float dx = best.x - g.px, dy = (best.y - 8) - g.py;
            if (Math.abs(dx) < Math.abs(dy)) { g.aimY = Math.signum(dy); if (Math.abs(dx) > 5) g.moveX = Math.signum(dx); if (bd < 70) g.moveY = -Math.signum(dy); }
            else { g.aimX = Math.signum(dx); if (Math.abs(dy) > 5) g.moveY = Math.signum(dy); if (bd < 70) g.moveX = -Math.signum(dx); }
            if (g.bombs > 0 && best.type == Game.MONSTRO && g.tick % 150 == 0 && bd < 50) g.bombPressed = true;
            return;
        }
        // room is clear: pick a goal
        float tx = Game.ROOM_W / 2f, ty = Game.ROOM_H / 2f;
        Floor f = g.floor;
        if (g.pedestalAvailable()) { tx = g.pedX; ty = g.pedY; }
        else if (g.trapdoorOpen()) { tx = Game.ROOM_W / 2f; ty = (Game.FLOOR_Y0 + Game.FLOOR_Y1) / 2f; }
        else {
            Floor.Room goal;
            if (!f.treasure.unlocked && g.keys > 0 && !f.treasure.visited) goal = f.treasure;
            else if (f.treasure.visited && f.treasure.pedestalItem >= 0 && !f.treasure.pedestalTaken) goal = f.treasure;
            else goal = f.boss;
            if (g.cur == goal) { tx = Game.ROOM_W / 2f; ty = Game.ROOM_H / 2f; }
            else {
                int d = f.stepToward(g.cur, goal);
                float midX = Game.ROOM_W / 2f, midY = (Game.FLOOR_Y0 + Game.FLOOR_Y1) / 2f;
                float[] appr = d == 0 ? new float[]{midX, Game.FLOOR_Y0 + 12} : d == 2 ? new float[]{midX, Game.FLOOR_Y1 - 8}
                             : d == 1 ? new float[]{Game.FLOOR_X1 - 14, midY} : new float[]{Game.FLOOR_X0 + 14, midY};
                boolean there = Math.hypot(g.px - appr[0], g.py - appr[1]) < 22;
                float pushX = d == 1 ? 40 : d == 3 ? -40 : 0, pushY = d == 2 ? 40 : d == 0 ? -40 : 0;
                tx = there ? appr[0] + pushX : appr[0]; ty = there ? appr[1] + pushY : appr[1];
            }
        }
        navigate(g, tx, ty);
    }

    /** Grid BFS around rocks toward (tx,ty); when in the target cell, walk straight to the point (even beyond the walls, to push through doors). */
    static void navigate(Game g, float tx, float ty) {
        int W = Game.GX, H = Game.GY;
        int sx = clampI((int) ((g.px - Game.FLOOR_X0) / Game.CW), 0, W - 1), sy = clampI((int) ((g.py - Game.FLOOR_Y0) / Game.CH), 0, H - 1);
        int gx = clampI((int) ((tx - Game.FLOOR_X0) / Game.CW), 0, W - 1), gy = clampI((int) ((ty - Game.FLOOR_Y0) / Game.CH), 0, H - 1);
        float wx = tx, wy = ty;
        if (sx != gx || sy != gy) {
            int[][] prev = new int[W][H]; for (int[] r : prev) Arrays.fill(r, -2);
            ArrayDeque<int[]> q = new ArrayDeque<>(); q.add(new int[]{gx, gy}); prev[gx][gy] = -1;
            int[] DX = {1, -1, 0, 0}, DY = {0, 0, 1, -1};
            while (!q.isEmpty()) {
                int[] c = q.poll();
                for (int d = 0; d < 4; d++) {
                    int nx = c[0] + DX[d], ny = c[1] + DY[d];
                    if (nx < 0 || ny < 0 || nx >= W || ny >= H || prev[nx][ny] != -2 || g.cur.rock[nx][ny]) continue;
                    prev[nx][ny] = c[0] * 100 + c[1]; q.add(new int[]{nx, ny});
                }
            }
            if (prev[sx][sy] >= 0) { int nx = prev[sx][sy] / 100, ny = prev[sx][sy] % 100; wx = Game.FLOOR_X0 + (nx + 0.5f) * Game.CW; wy = Game.FLOOR_Y0 + (ny + 0.5f) * Game.CH; }
        }
        float ddx = wx - g.px, ddy = wy - g.py; float m = (float) Math.hypot(ddx, ddy);
        if (m > 3) { g.moveX = ddx / m; g.moveY = ddy / m; }
    }
    static int clampI(int v, int lo, int hi) { return v < lo ? lo : v > hi ? hi : v; }

    static Anm2 parseFile(String path) throws Exception {
        String p = Anm2.normPath(path);
        int slash = p.lastIndexOf('/');
        String base = slash < 0 ? "" : p.substring(0, slash);
        try (InputStream in = new FileInputStream(new File(gfxDir, path))) { return Anm2.parse(in, base); }
    }

    public static void main(String[] a) throws Exception {
        gfxDir = new File(a[0]); outDir = a[1];
        long seed = a.length > 2 ? Long.parseLong(a[2]) : 1;
        int maxTicks = a.length > 3 ? Integer.parseInt(a[3]) : 30000;
        boolean god = a.length > 4 && a[4].equals("god");
        // anm2 files are looked up case-insensitively by the real app; here the names we use are exact on disk
        Loader loader = path -> parseFile(path);
        Game game = new Game(loader, seed);
        game.godMode = god;
        Set<String> shots = new HashSet<>();
        int lastFloor = 0; int lastRoomTick = 0; Floor.Room lastRoom = null;
        shot(game, "00_start_room");
        for (int t = 0; t < maxTicks; t++) {
            bot(game);
            game.update();
            Floor.Room r = game.cur;
            if (r != lastRoom) { lastRoom = r; lastRoomTick = t; roomStart = game.tick; if (a.length > 5) System.out.println("t" + t + " enter room type " + r.type + " (" + r.gx + "," + r.gy + ") keys=" + game.keys); }
            String key = "room_" + r.type + "_f" + game.floorNo;
            if (game.enemies.size() > 0 && t - lastRoomTick == 25 && shots.add("enemy_" + key + (game.enemies.get(0).type))) shot(game, "enemies_" + key + "_t" + game.enemies.get(0).type);
            if (r.type == Floor.TREASURE && t - lastRoomTick == 14 && shots.add(key)) shot(game, "treasure_f" + game.floorNo);
            if (r.type == Floor.BOSS && game.enemies.size() > 0 && t - lastRoomTick == 90 && shots.add(key + "b")) shot(game, "boss_f" + game.floorNo);
            if (r.type == Floor.BOSS && game.trapdoorOpen() && shots.add(key + "trap")) shot(game, "boss_cleared_f" + game.floorNo);
            if (game.floorNo != lastFloor) { lastFloor = game.floorNo; shot(game, "floor_" + game.floorNo + "_start"); System.out.println("tick " + t + ": reached floor " + (game.floorNo + 1) + " hp=" + game.hp + "/" + game.maxHp + " dmg=" + game.dmg); }
            if (game.floorNo >= 3) break;
            if (t % 3000 == 0 && a.length > 5) for (Game.Enemy e : game.enemies) System.out.println("   enemy type " + e.type + " at " + e.x + "," + e.y + " hp " + e.hp + " hidden " + e.hidden + " invuln " + e.invuln + " player " + game.px + "," + game.py);
            if (t % 3000 == 0 && a.length > 5) { StringBuilder sb = new StringBuilder("   doors:"); for (Game.Door d : game.doors) sb.append(" dir" + d.dir + (d.open ? "(open)" : "(closed)") + (d.locked ? "L" : "")); sb.append(" cleared=" + game.cur.cleared + " player " + game.px + "," + game.py + " goalstep=" + game.floor.stepToward(game.cur, game.floor.boss)); for (int j = 0; j < 7; j++) { sb.append("\n   "); for (int i = 0; i < 13; i++) sb.append(game.cur.rock[i][j] ? "#" : "."); } System.out.println(sb); }
            if (t % 3000 == 0) System.out.println("tick " + t + " floor " + (game.floorNo + 1) + " room " + r.type + " (" + r.gx + "," + r.gy + ") hp " + game.hp + " enemies " + game.enemies.size() + " kills " + game.kills + (game.dead ? " DEAD" : ""));
        }
        shot(game, "99_end");
        System.out.println("END floor=" + (game.floorNo + 1) + " kills=" + game.kills + " roomsCleared=" + game.roomsCleared + " hp=" + game.hp + "/" + game.maxHp + " dead=" + game.dead);
        System.out.println("missing sheets: " + missing);
    }
}
