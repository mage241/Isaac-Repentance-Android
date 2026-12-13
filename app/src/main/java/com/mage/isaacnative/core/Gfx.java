package com.mage.isaacnative.core;

/** Minimal drawing surface so the game core has no Android dependency (and can be tested on desktop). */
public interface Gfx {
    /**
     * Draw a rectangle of a sprite sheet.
     * @param sheet  lowercase path relative to the gfx folder, e.g. "bulletatlas.png"
     * @param m      affine matrix {a,b,c,d,tx,ty}: screen.x = a*u + c*v + tx ; screen.y = b*u + d*v + ty,
     *               where (u,v) is the pixel position inside the cropped region (0..sw, 0..sh)
     * @param argb   tint (multiplied with the texture)
     */
    /** Solid rectangle in the same coordinate space as the canvas (room pixels). */
    void fillRect(float x, float y, float w, float h, int argb);

    void drawRegion(String sheet, int sx, int sy, int sw, int sh, float[] m, int argb);

    /** Apply the room's dark ambient lighting while leaving the HUD untouched. */
    default void applyRoomDarkness(float playerX, float playerY) {}
}
