package com.mage.isaacnative.core;

import java.util.List;

/** Plays one animation of an Anm2 and draws it through a Gfx. Time is counted in animation frames (30 fps). */
public final class Anm2Instance {
    public final Anm2 anm;
    public Anm2.Animation cur;
    public float time;          // in frames
    public boolean paused;
    public boolean finished;
    public float speed = 1f;
    /** per-instance sheet replacement by layer id (e.g. the item picture on a pedestal) */
    public final String[] sheetOverride = new String[32];

    public boolean has(String name) { return anm.anims.containsKey(name); }

    /** Plays the first animation in the file (for effect files whose animation names we do not know). */
    public Anm2Instance playFirst() {
        for (String k : anm.anims.keySet()) { play(k, true); break; }
        return this;
    }

    public String animName() { return cur == null ? "" : cur.name; }

    public Anm2Instance(Anm2 anm) {
        this.anm = anm;
        if (anm.defaultAnim != null && anm.anims.containsKey(anm.defaultAnim)) play(anm.defaultAnim, true);
    }

    /** Switch animation. If keepTime is true and the animation changes, the current time is kept (useful for walk cycles). */
    public void play(String name, boolean restart) {
        Anm2.Animation a = anm.anims.get(name);
        if (a == null) return;
        if (a != cur) {
            cur = a;
            if (restart) { time = 0; finished = false; }
        } else if (restart) {
            time = 0; finished = false;
        }
    }

    public void setFrame(float t) { time = t; finished = false; }

    public void update(float frames) {
        if (cur == null || paused) return;
        time += frames * speed;
        if (cur.loop) {
            if (cur.frameNum > 0) while (time >= cur.frameNum) time -= cur.frameNum;
        } else if (time >= cur.frameNum) {
            time = Math.max(0, cur.frameNum - 0.001f);
            finished = true;
        }
    }

    // ---- evaluation ------------------------------------------------------------

    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }

    /** Returns the (possibly interpolated) frame at time t, or null if the list is empty. Result is a scratch copy. */
    static Anm2.Frame evalAt(List<Anm2.Frame> frames, float t) {
        if (frames.isEmpty()) return null;
        float start = 0;
        for (int i = 0; i < frames.size(); i++) {
            Anm2.Frame f = frames.get(i);
            boolean last = i == frames.size() - 1;
            if (t < start + f.delay || last) {
                if (f.interpolated && !last) {
                    Anm2.Frame n = frames.get(i + 1);
                    float k = (t - start) / f.delay;
                    if (k < 0) k = 0; if (k > 1) k = 1;
                    Anm2.Frame o = new Anm2.Frame();
                    o.x = lerp(f.x, n.x, k); o.y = lerp(f.y, n.y, k);
                    o.xScale = lerp(f.xScale, n.xScale, k); o.yScale = lerp(f.yScale, n.yScale, k);
                    o.rot = lerp(f.rot, n.rot, k);
                    o.r = (int) lerp(f.r, n.r, k); o.g = (int) lerp(f.g, n.g, k);
                    o.b = (int) lerp(f.b, n.b, k); o.a = (int) lerp(f.a, n.a, k);
                    o.xPivot = f.xPivot; o.yPivot = f.yPivot; o.xCrop = f.xCrop; o.yCrop = f.yCrop;
                    o.w = f.w; o.h = f.h; o.visible = f.visible; o.delay = f.delay;
                    return o;
                }
                return f;
            }
            start += f.delay;
        }
        return frames.get(frames.size() - 1);
    }

    // ---- affine helpers: {a,b,c,d,tx,ty} ---------------------------------------

    private static float[] mul(float[] p, float[] q) { // p * q  (apply q first)
        return new float[] {
            p[0] * q[0] + p[2] * q[1],
            p[1] * q[0] + p[3] * q[1],
            p[0] * q[2] + p[2] * q[3],
            p[1] * q[2] + p[3] * q[3],
            p[0] * q[4] + p[2] * q[5] + p[4],
            p[1] * q[4] + p[3] * q[5] + p[5]
        };
    }

    private static float[] trans(float x, float y) { return new float[] {1, 0, 0, 1, x, y}; }
    private static float[] scale(float sx, float sy) { return new float[] {sx, 0, 0, sy, 0, 0}; }
    private static float[] rot(float deg) {
        double r = Math.toRadians(deg);
        float c = (float) Math.cos(r), s = (float) Math.sin(r);
        return new float[] {c, s, -s, c, 0, 0};
    }

    private static int tint(Anm2.Frame f, int base) {
        int a = f.a * ((base >>> 24) & 255) / 255;
        int r = f.r * ((base >>> 16) & 255) / 255;
        int g = f.g * ((base >>> 8) & 255) / 255;
        int b = f.b * (base & 255) / 255;
        return (clamp(a) << 24) | (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
    }

    private static int clamp(int v) { return v < 0 ? 0 : (v > 255 ? 255 : v); }

    /** Draw at entity position (ex,ey) with uniform scale s. */
    public void draw(Gfx g, float ex, float ey, float s) { draw(g, ex, ey, s, s, 0f, 0xFFFFFFFF); }

    public void draw(Gfx g, float ex, float ey, float s, int baseArgb) { draw(g, ex, ey, s, s, 0f, baseArgb); }

    public void draw(Gfx g, float ex, float ey, float sx, float sy, float rotDeg, int baseArgb) {
        if (cur == null) return;
        float[] entity = mul(trans(ex, ey), mul(rot(rotDeg), scale(sx, sy)));

        Anm2.Frame rf = evalAt(cur.root, time);
        float[] rootM = new float[] {1, 0, 0, 1, 0, 0};
        int rootArgb = baseArgb;
        if (rf != null) {
            if (!rf.visible) return;
            rootM = mul(trans(rf.x, rf.y), mul(rot(rf.rot), scale(rf.xScale / 100f, rf.yScale / 100f)));
            rootArgb = tint(rf, baseArgb);
        }
        float[] top = mul(entity, rootM);

        for (Anm2.LayerAnim la : cur.layers) {
            if (!la.visible) continue;
            Anm2.Frame f = evalAt(la.frames, time);
            if (f == null || !f.visible || f.w <= 0 || f.h <= 0) continue;
            Integer sid = anm.layerSheet.get(la.layerId);
            String sheet = (la.layerId >= 0 && la.layerId < 32 && sheetOverride[la.layerId] != null)
                ? sheetOverride[la.layerId] : anm.sheets.get(sid == null ? 0 : sid);
            if (sheet == null) continue;

            float[] local = mul(trans(f.x, f.y),
                            mul(rot(f.rot),
                            mul(scale(f.xScale / 100f, f.yScale / 100f),
                                trans(-f.xPivot, -f.yPivot))));
            float[] m = mul(top, local);
            g.drawRegion(sheet, (int) f.xCrop, (int) f.yCrop, (int) f.w, (int) f.h, m, tint(f, rootArgb));
        }
    }
}
