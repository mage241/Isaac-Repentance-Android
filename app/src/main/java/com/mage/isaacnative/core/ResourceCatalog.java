package com.mage.isaacnative.core;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Reads the player's own Repentance resource metadata. Items are not invented
 * by the renderer: item IDs, sprite names and treasure-pool weights come from
 * resources/items.xml and resources/itempools.xml.
 */
public final class ResourceCatalog {
    public static final class Item {
        public final int id;
        public final String kind, nameKey, descriptionKey, gfx, cache;
        public final int quality;
        Item(int id, String kind, String nameKey, String descriptionKey,
             String gfx, String cache, int quality) {
            this.id=id; this.kind=kind; this.nameKey=nameKey;
            this.descriptionKey=descriptionKey; this.gfx=gfx; this.cache=cache;
            this.quality=quality;
        }
    }
    private static final class PoolEntry {
        final int id; final double weight;
        PoolEntry(int id, double weight) { this.id=id; this.weight=weight; }
    }

    private final Map<Integer, Item> items = new HashMap<>();
    private final List<PoolEntry> treasure = new ArrayList<>();
    private String gfxRoot = "items/";

    public static ResourceCatalog load(Loader loader) {
        ResourceCatalog out = new ResourceCatalog();
        if (loader == null) return out;
        out.readItems(loader.resourceFile("items.xml"));
        out.readTreasurePool(loader.resourceFile("itempools.xml"));
        return out;
    }

    public boolean isEmpty() { return items.isEmpty(); }
    public int itemCount() { return items.size(); }
    public int treasurePoolCount() { return treasure.size(); }
    public Item get(int id) { return items.get(id); }

    /** Weighted selection from the actual treasure pool, excluding already-owned items. */
    public int randomTreasureItem(Random random, List<Integer> owned, int[] supportedIds, int fallback) {
        Set<Integer> excluded = owned == null ? Collections.emptySet() : new HashSet<>(owned);
        Set<Integer> supported = new HashSet<>();
        if (supportedIds != null) for (int id : supportedIds) supported.add(id);
        double total = 0;
        for (PoolEntry e : treasure) {
            if (items.containsKey(e.id) && supported.contains(e.id)
                    && !excluded.contains(e.id) && e.weight > 0) total += e.weight;
        }
        if (total <= 0) return fallback;
        double roll = random.nextDouble() * total;
        for (PoolEntry e : treasure) {
            if (!items.containsKey(e.id) || !supported.contains(e.id)
                    || excluded.contains(e.id) || e.weight <= 0) continue;
            roll -= e.weight;
            if (roll <= 0) return e.id;
        }
        return fallback;
    }

    public String spritePath(Item item) {
        if (item == null || item.gfx.isEmpty()) return null;
        return (gfxRoot + item.gfx).replace('\\', '/').toLowerCase(java.util.Locale.ROOT);
    }

    private void readItems(File file) {
        if (file == null || !file.isFile()) return;
        try {
            Document doc = parse(file);
            Element root = doc.getDocumentElement();
            if (root != null) {
                String configured = root.getAttribute("gfxroot");
                if (configured != null && !configured.isEmpty()) {
                    String value = configured.replace('\\', '/').toLowerCase(java.util.Locale.ROOT);
                    if (value.startsWith("gfx/")) value = value.substring(4);
                    gfxRoot = value.endsWith("/") ? value : value + "/";
                }
            }
            NodeList children = root == null ? null : root.getChildNodes();
            if (children == null) return;
            for (int i=0; i<children.getLength(); i++) {
                Node n = children.item(i);
                if (!(n instanceof Element)) continue;
                Element e = (Element)n;
                int id = integer(e.getAttribute("id"), -1);
                if (id <= 0) continue;
                String kind = e.getTagName().toLowerCase(java.util.Locale.ROOT);
                String gfx = e.getAttribute("gfx");
                if (gfx == null) gfx = "";
                gfx = gfx.toLowerCase(java.util.Locale.ROOT);
                String name = e.getAttribute("name");
                String desc = e.getAttribute("description");
                String cache = e.getAttribute("cache");
                int quality = integer(e.getAttribute("quality"), -1);
                items.put(id, new Item(id, kind, name, desc, gfx, cache, quality));
            }
        } catch (Exception ignored) {
            // A malformed optional metadata file must not prevent the game from booting.
        }
    }

    private void readTreasurePool(File file) {
        if (file == null || !file.isFile()) return;
        try {
            Document doc = parse(file);
            NodeList pools = doc.getElementsByTagName("Pool");
            for (int i=0; i<pools.getLength(); i++) {
                Element pool = (Element)pools.item(i);
                if (!"treasure".equalsIgnoreCase(pool.getAttribute("Name"))) continue;
                NodeList entries = pool.getChildNodes();
                for (int j=0; j<entries.getLength(); j++) {
                    Node n = entries.item(j);
                    if (!(n instanceof Element) || !"Item".equalsIgnoreCase(n.getNodeName())) continue;
                    Element item = (Element)n;
                    int id = integer(item.getAttribute("Id"), -1);
                    double weight = decimal(item.getAttribute("Weight"), 1.0);
                    if (id > 0 && weight > 0) treasure.add(new PoolEntry(id, weight));
                }
                break;
            }
        } catch (Exception ignored) {
            // The caller falls back to the built-in starter catalog if this file is absent.
        }
    }

    private static Document parse(File file) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        return factory.newDocumentBuilder().parse(file);
    }

    private static int integer(String value, int fallback) {
        try { return Integer.parseInt(value); } catch (Exception ignored) { return fallback; }
    }
    private static double decimal(String value, double fallback) {
        try { return Double.parseDouble(value); } catch (Exception ignored) { return fallback; }
    }
}
