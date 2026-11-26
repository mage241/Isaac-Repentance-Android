package com.mage241.isaacandroid

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri

/**
 * Minimal layered ANM2 renderer for the native Android prototype.
 * It reads the user's original resources in place and never copies them.
 */
internal class Anm2CanvasRenderer private constructor(
    private val document: Anm2Document,
    private val bitmaps: Map<Int, Bitmap>
) {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val sourceRect = Rect()
    private val destinationRect = RectF()

    fun draw(
        canvas: Canvas,
        animationName: String,
        elapsedSeconds: Float,
        centerX: Float,
        centerY: Float,
        worldScale: Float,
        alpha: Int = 255
    ): Boolean {
        var drewLayer = false
        for (layer in document.layers.sortedBy { it.id }) {
            val frame = document.frameAt(animationName, layer.id, elapsedSeconds) ?: continue
            if (!frame.visible || frame.width <= 0 || frame.height <= 0) continue
            val bitmap = bitmaps[layer.spriteSheetId] ?: continue
            val right = frame.xCrop.toLong() + frame.width
            val bottom = frame.yCrop.toLong() + frame.height
            if (frame.xCrop < 0 || frame.yCrop < 0 ||
                right > bitmap.width || bottom > bitmap.height) continue

            sourceRect.set(frame.xCrop, frame.yCrop, right.toInt(), bottom.toInt())
            destinationRect.set(
                -frame.xPivot,
                -frame.yPivot,
                frame.width - frame.xPivot,
                frame.height - frame.yPivot
            )
            paint.alpha = alpha.coerceIn(0, 255)
            val save = canvas.save()
            canvas.translate(
                centerX + frame.xPosition * worldScale,
                centerY + frame.yPosition * worldScale
            )
            canvas.rotate(frame.rotation)
            canvas.scale(
                frame.xScale.coerceIn(1f, 400f) / 100f * worldScale,
                frame.yScale.coerceIn(1f, 400f) / 100f * worldScale
            )
            canvas.drawBitmap(bitmap, sourceRect, destinationRect, paint)
            canvas.restoreToCount(save)
            drewLayer = true
        }
        return drewLayer
    }

    fun close() {
        bitmaps.values.distinct().forEach { if (!it.isRecycled) it.recycle() }
    }

    companion object {
        fun load(context: Context, gameTree: Uri): Anm2CanvasRenderer =
            load(context, gameTree, "gfx/001.000_player.anm2", "WalkDown")

        fun load(
            context: Context,
            gameTree: Uri,
            animationPath: String,
            requiredAnimation: String
        ): Anm2CanvasRenderer {
            val resources = GameResourceAccess(context, gameTree)
            val document = resources.open(animationPath).use {
                Anm2MetadataParser.parse(it, animationPath)
            }
            require(document.animations.any { it.name == requiredAnimation }) {
                "The selected ANM2 file has no $requiredAnimation animation"
            }
            val textures = mutableMapOf<Int, Bitmap>()
            try {
                for (sheet in document.spriteSheets) {
                    val path = document.resolveSpriteSheetResourcePath(animationPath, sheet.id)
                        ?: continue
                    runCatching { resources.decodeBitmap(path, maxDimension = 4096) }
                        .onSuccess { textures[sheet.id] = it }
                }
                require(textures.isNotEmpty()) { "Could not decode any referenced sprite sheets" }
                return Anm2CanvasRenderer(document, textures)
            } catch (error: Throwable) {
                textures.values.forEach { if (!it.isRecycled) it.recycle() }
                throw error
            }
        }
    }
}
