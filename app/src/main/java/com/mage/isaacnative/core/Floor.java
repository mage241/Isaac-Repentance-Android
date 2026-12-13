package com.mage.isaacnative.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** One floor: a small grid of rooms connected by doors. Pure data + generation. */
public final class Floor {
    public static final int N = 9;
    public static final int START = 0, NORMAL = 1, TREASURE = 2, BOSS = 3;
    public static final int[] DX = {0, 1, 0, -1};   // 0 up, 1 right, 2 down, 3 left
    public static final int[] DY = {-1, 0, 1, 0};

    public static final class Room {
        public int gx, gy, type;
        public boolean visited, seen, cleared, built, unlocked;
        public final boolean[][] rock = new boolean[13][7];
        public final int[][] rockVar = new int[13][7];
        public final List<float[]> spawns = new ArrayList<>();    // {enemyType, x, y}
        public final List<float[]> pickups = new ArrayList<>();   // {pickupType, x, y}
        public int pedestalItem = -1;                              // item id or -1
        public boolean pedestalTaken, trapdoor;
    }

    public final Room[][] grid = new Room[N][N];
    public final List<Room> rooms = new ArrayList<>();
    public Room start, boss, treasure;
    public int index;

    public Room at(int x, int y) { return (x < 0 || y < 0 || x >= N || y >= N) ? null : grid[x][y]; }
    public Room neighbor(Room r, int dir) { return at(r.gx + DX[dir], r.gy + DY[dir]); }

    private Room add(int x, int y, int type) {
        Room r = new Room();
        r.gx = x; r.gy = y; r.type = type;
        grid[x][y] = r;
        rooms.add(r);
        return r;
    }

    private int neighborCount(int x, int y) {
        int n = 0;
        for (int d = 0; d < 4; d++) if (at(x + DX[d], y + DY[d]) != null) n++;
        return n;
    }

    public static Floor generate(Random rnd, int index) {
        Floor f = new Floor();
        f.index = index;
        f.start = f.add(N / 2, N / 2, START);
        // Repentance floors normally contain a substantial network of combat rooms;
        // the earlier 6-10-room prototype made each floor feel like a short demo.
        // Keep the map bounded to the 7x7 playable grid while generating 15-22
        // ordinary rooms, plus the start, treasure and boss rooms.
        int target = 15 + Math.min(index, 3) + rnd.nextInt(5);
        int guard = 0;
        while (f.rooms.size() < target && guard++ < 2000) {
            Room p = f.rooms.get(rnd.nextInt(f.rooms.size()));
            int d = rnd.nextInt(4);
            int nx = p.gx + DX[d], ny = p.gy + DY[d];
            if (nx < 1 || ny < 1 || nx > N - 2 || ny > N - 2 || f.grid[nx][ny] != null) continue;
            if (f.neighborCount(nx, ny) != 1) continue;
            f.add(nx, ny, NORMAL);
        }
        int[][] dist = f.distFrom(f.start);
        // boss: the farthest free leaf position
        int bestD = -1, bx = -1, by = -1;
        for (int x = 1; x <= N - 2; x++) for (int y = 1; y <= N - 2; y++) {
            if (f.grid[x][y] != null || f.neighborCount(x, y) != 1) continue;
            int pd = 0;
            for (int d = 0; d < 4; d++) { Room q = f.at(x + DX[d], y + DY[d]); if (q != null) pd = dist[q.gx][q.gy]; }
            if (pd > bestD || (pd == bestD && rnd.nextBoolean())) { bestD = pd; bx = x; by = y; }
        }
        f.boss = f.add(bx, by, BOSS);
        // treasure: any other free leaf position
        List<int[]> cands = new ArrayList<>();
        for (int x = 1; x <= N - 2; x++) for (int y = 1; y <= N - 2; y++)
            if (f.grid[x][y] == null && f.neighborCount(x, y) == 1) cands.add(new int[]{x, y});
        int[] c = cands.get(rnd.nextInt(cands.size()));
        f.treasure = f.add(c[0], c[1], TREASURE);
        return f;
    }

    public int[][] distFrom(Room from) {
        int[][] dist = new int[N][N];
        for (int[] row : dist) java.util.Arrays.fill(row, -1);
        ArrayDeque<Room> q = new ArrayDeque<>();
        dist[from.gx][from.gy] = 0;
        q.add(from);
        while (!q.isEmpty()) {
            Room r = q.poll();
            for (int d = 0; d < 4; d++) {
                Room n = neighbor(r, d);
                if (n != null && dist[n.gx][n.gy] < 0) { dist[n.gx][n.gy] = dist[r.gx][r.gy] + 1; q.add(n); }
            }
        }
        return dist;
    }

    /** Direction (0..3) of the first step on a shortest path from a to b, or -1. */
    public int stepToward(Room a, Room b) {
        int[][] dist = distFrom(b);
        int best = -1, bd = Integer.MAX_VALUE;
        for (int d = 0; d < 4; d++) {
            Room n = neighbor(a, d);
            if (n != null && dist[n.gx][n.gy] >= 0 && dist[n.gx][n.gy] < bd) { bd = dist[n.gx][n.gy]; best = d; }
        }
        return best;
    }
}
