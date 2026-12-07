package com.mage.isaacnative.core;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/** Parsed .anm2 animation file (Isaac's "AnimatedActor" XML). */
public final class Anm2 {

    public static final class Frame {
        public float x, y, xPivot, yPivot, xCrop, yCrop, w, h;
        public float xScale = 100, yScale = 100, rot;
        public int delay = 1;
        public boolean visible = true, interpolated;
        public int r = 255, g = 255, b = 255, a = 255;
    }

    public static final class LayerAnim {
        public int layerId;
        public boolean visible = true;
        public final List<Frame> frames = new ArrayList<>();
    }

    public static final class Animation {
        public String name;
        public int frameNum;
        public boolean loop;
        public final List<Frame> root = new ArrayList<>();
        public final List<LayerAnim> layers = new ArrayList<>();
    }

    /** layer id -> spritesheet id */
    public final Map<Integer, Integer> layerSheet = new HashMap<>();
    /** spritesheet id -> normalized path (lowercase, relative to gfx/) */
    public final Map<Integer, String> sheets = new HashMap<>();
    public final Map<String, Animation> anims = new LinkedHashMap<>();
    public String defaultAnim;

    public static String normPath(String p) {
        return p.replace('\\', '/').toLowerCase(Locale.ROOT);
    }

    private static float f(Element e, String k, float def) {
        String s = e.getAttribute(k);
        if (s == null || s.isEmpty()) return def;
        try { return Float.parseFloat(s.trim()); } catch (NumberFormatException ex) { return def; }
    }

    private static boolean b(Element e, String k, boolean def) {
        String s = e.getAttribute(k);
        if (s == null || s.isEmpty()) return def;
        return s.trim().equalsIgnoreCase("true");
    }

    private static Frame readFrame(Element e) {
        Frame fr = new Frame();
        fr.x = f(e, "XPosition", 0);
        fr.y = f(e, "YPosition", 0);
        fr.xPivot = f(e, "XPivot", 0);
        fr.yPivot = f(e, "YPivot", 0);
        fr.xCrop = f(e, "XCrop", 0);
        fr.yCrop = f(e, "YCrop", 0);
        fr.w = f(e, "Width", 0);
        fr.h = f(e, "Height", 0);
        fr.xScale = f(e, "XScale", 100);
        fr.yScale = f(e, "YScale", 100);
        fr.rot = f(e, "Rotation", 0);
        fr.delay = Math.max(1, (int) f(e, "Delay", 1));
        fr.visible = b(e, "Visible", true);
        fr.interpolated = b(e, "Interpolated", false);
        fr.r = (int) f(e, "RedTint", 255);
        fr.g = (int) f(e, "GreenTint", 255);
        fr.b = (int) f(e, "BlueTint", 255);
        fr.a = (int) f(e, "AlphaTint", 255);
        return fr;
    }

    private static List<Element> children(Element parent, String tag) {
        List<Element> out = new ArrayList<>();
        if (parent == null) return out;
        NodeList nl = parent.getChildNodes();
        for (int i = 0; i < nl.getLength(); i++) {
            Node n = nl.item(i);
            if (n instanceof Element && ((Element) n).getTagName().equals(tag)) out.add((Element) n);
        }
        return out;
    }

    private static Element child(Element parent, String tag) {
        List<Element> l = children(parent, tag);
        return l.isEmpty() ? null : l.get(0);
    }

    /** Joins the anm2's own folder and a sheet path ("../" and "./" handled). Sheet paths are relative to the anm2 file. */
    static String resolve(String baseDir, String path) {
        String p = normPath(path);
        if (baseDir != null && !baseDir.isEmpty()) p = baseDir + (baseDir.endsWith("/") ? "" : "/") + p;
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        for (String seg : p.split("/")) {
            if (seg.isEmpty() || seg.equals(".")) continue;
            if (seg.equals("..")) { if (!out.isEmpty()) out.remove(out.size() - 1); continue; }
            out.add(seg);
        }
        return String.join("/", out);
    }

    public static Anm2 parse(InputStream in) throws Exception { return parse(in, ""); }

    public static Anm2 parse(InputStream in, String baseDir) throws Exception {
        DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
        Document doc = dbf.newDocumentBuilder().parse(in);
        Element root = doc.getDocumentElement();
        Anm2 a = new Anm2();

        Element content = child(root, "Content");
        for (Element s : children(child(content, "Spritesheets"), "Spritesheet")) {
            a.sheets.put((int) f(s, "Id", 0), resolve(baseDir, s.getAttribute("Path")));
        }
        for (Element l : children(child(content, "Layers"), "Layer")) {
            a.layerSheet.put((int) f(l, "Id", 0), (int) f(l, "SpritesheetId", 0));
        }

        Element animsEl = child(root, "Animations");
        if (animsEl != null) {
            a.defaultAnim = animsEl.getAttribute("DefaultAnimation");
            for (Element ae : children(animsEl, "Animation")) {
                Animation an = new Animation();
                an.name = ae.getAttribute("Name");
                an.frameNum = (int) f(ae, "FrameNum", 1);
                an.loop = b(ae, "Loop", false);
                for (Element fe : children(child(ae, "RootAnimation"), "Frame")) an.root.add(readFrame(fe));
                for (Element le : children(child(ae, "LayerAnimations"), "LayerAnimation")) {
                    LayerAnim la = new LayerAnim();
                    la.layerId = (int) f(le, "LayerId", 0);
                    la.visible = b(le, "Visible", true);
                    for (Element fe : children(le, "Frame")) la.frames.add(readFrame(fe));
                    an.layers.add(la);
                }
                a.anims.put(an.name, an);
            }
        }
        return a;
    }
}
