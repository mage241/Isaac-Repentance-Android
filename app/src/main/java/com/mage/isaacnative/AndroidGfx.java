package com.mage.isaacnative;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LightingColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import com.mage.isaacnative.core.Gfx;

/** Gfx implementation on top of an Android Canvas. The canvas must already carry the room->screen transform. */
final class AndroidGfx implements Gfx {
    Canvas canvas;
    private final AssetStore store;
    private final Paint paint = new Paint();
    private final Paint fill = new Paint();
    private final Rect src = new Rect(), dst = new Rect();
    private final Matrix mat = new Matrix();
    private final float[] v = new float[9];

    AndroidGfx(AssetStore store) {
        this.store = store;
        paint.setFilterBitmap(false);   // keep pixel art crisp
        paint.setAntiAlias(false);
    }

    @Override
    public void fillRect(float x, float y, float w, float h, int argb) {
        fill.setColor(argb);
        canvas.drawRect(x, y, x + w, y + h, fill);
    }

    @Override
    public void applyRoomDarkness(float playerX, float playerY) {
        // The extracted Repentance light_gradient.png is the game's soft light mask.
        Bitmap gradient = store.bitmap("backdrop/light_gradient.png");
        if (gradient == null || canvas == null) return;
        int layer = canvas.saveLayer(0, 0, 468, 312, null);
        Paint darkness = new Paint();
        darkness.setColor(0x68000000); // keep the room moody without hiding floor details
        canvas.drawRect(0, 0, 468, 312, darkness);

        // The original mask's brightest oval is offset toward its lower half.
        // Align that oval with Isaac to create a soft, moving pool of visibility.
        float width = 450f, height = 540f;
        RectF lightBounds = new RectF(playerX - width / 2f, playerY - height * 0.75f,
                playerX + width / 2f, playerY + height * 0.25f);
        Paint cutout = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        cutout.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
        canvas.drawBitmap(gradient, null, lightBounds, cutout);
        cutout.setXfermode(null);
        canvas.restoreToCount(layer);
    }

    @Override
    public void drawRegion(String sheet, int sx, int sy, int sw, int sh, float[] m, int argb) {
        Bitmap bmp = store.bitmap(sheet);
        if (bmp == null) return;
        // clip the requested crop to the bitmap, shrinking the destination the same way
        int cx = Math.max(0, sx), cy = Math.max(0, sy);
        int cw = Math.min(sx + sw, bmp.getWidth()) - cx;
        int ch = Math.min(sy + sh, bmp.getHeight()) - cy;
        if (cw <= 0 || ch <= 0) return;

        v[0] = m[0]; v[1] = m[2]; v[2] = m[4];
        v[3] = m[1]; v[4] = m[3]; v[5] = m[5];
        v[6] = 0;    v[7] = 0;    v[8] = 1;
        mat.setValues(v);

        int a = (argb >>> 24) & 255;
        paint.setAlpha(a);
        if ((argb & 0xFFFFFF) == 0xFFFFFF) paint.setColorFilter(null);
        else paint.setColorFilter(new LightingColorFilter(0xFF000000 | (argb & 0xFFFFFF), 0));

        canvas.save();
        canvas.concat(mat);
        src.set(cx, cy, cx + cw, cy + ch);
        dst.set(cx - sx, cy - sy, cx - sx + cw, cy - sy + ch);
        canvas.drawBitmap(bmp, src, dst, paint);
        canvas.restore();
    }
}
