package com.mage.isaacnative.core;

/** Tiny built-in 3x5 pixel font (no font files needed): A-Z 0-9 and a few symbols. */
public final class Font {
    private static final String CH = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-.!+:/ ";
    private static final String[] G = {
        "010101111101101","110101110101110","011100100100011","110101101101110","111100110100111",
        "111100110100100","011100101101011","101101111101101","111010010010111","001001001101010",
        "101101110101101","100100100100111","101111111101101","110101101101101","010101101101010",
        "110101110100100","010101101111011","110101110101101","011100010001110","111010010010010",
        "101101101101111","101101101101010","101101111111101","101101010101101","101101010010010",
        "111001010100111",
        "111101101101111","010110010010111","110001010100111","110001010001110","101101111001001",
        "111100110001110","011100111101111","111001010010010","111101111101111","111101111001110",
        "000000111000000","000000000000010","010010010000010","000010111010000","000010000010000","001001010100100","000000000000000"
    };

    public static float width(String s, float scale) { return s.length() * 4 * scale; }

    public static void draw(Gfx g, String s, float x, float y, float scale, int argb) {
        s = s.toUpperCase();
        for (int i = 0; i < s.length(); i++) {
            int gi = CH.indexOf(s.charAt(i));
            if (gi < 0) gi = CH.length() - 1;
            String bits = G[gi];
            for (int k = 0; k < 15; k++) {
                if (bits.charAt(k) == '1') g.fillRect(x + (i * 4 + k % 3) * scale, y + (k / 3) * scale, scale, scale, argb);
            }
        }
    }

    /** Text with a dark shadow so it reads on any background. */
    public static void drawShadow(Gfx g, String s, float x, float y, float scale, int argb) {
        int sa = (int) (((argb >>> 24) & 255) * 0.85f);
        draw(g, s, x + scale, y + scale, scale, sa << 24);
        draw(g, s, x, y, scale, argb);
    }
}
