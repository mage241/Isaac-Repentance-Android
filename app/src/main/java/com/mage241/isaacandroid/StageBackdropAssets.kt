package com.mage241.isaacandroid

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Rect
import android.net.Uri

/**
 * Resolves and loads a stage's real backdrop assets from the user's game installation.
 * Filenames and gfx roots come from resources/backdrops.xml; nothing is bundled.
 */
internal class StageBackdropAssets private constructor(
    val backdropId: Int,
    val backdropAtlas: Bitmap?,
    val narrowFloor: Bitmap?,
    val lRoomFloor: Bitmap?,
    val rocks: Bitmap?,
    val normalDoor: Bitmap?,
    val pit: Bitmap?,
    val props: Anm2CanvasRenderer?,
    val warnings: List<String>
) {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val source = Rect()
    private val warningsMutable = mutableListOf<String>()
    val runtimeWarnings: List<String> get() = warnings + warningsMutable

    /**
     * Draws the original 1x1 floor region from the backdrop atlas. The vanilla
     * room floor is a 442x286 region repeated as four mirrored quadrants.
     */
    fun drawStandardFloor(canvas: Canvas, destination: RectF, floorVariant: Int = 0): Boolean {
        val atlas = backdropAtlas ?: return false
        val atlasX = if (floorVariant == 2) 468 else 0
        val atlasY = if (floorVariant == 2) 312 else 0
        val sourceWidth = 442
        val sourceHeight = 286
        if (atlasX + sourceWidth > atlas.width || atlasY + sourceHeight > atlas.height) {
            warningsMutable += "Backdrop atlas is ${atlas.width}x${atlas.height}; floor crop is outside its bounds"
            return false
        }
        source.set(atlasX, atlasY, atlasX + sourceWidth, atlasY + sourceHeight)
        val halfW = destination.width() / 2f
        val halfH = destination.height() / 2f
        val quadrants = arrayOf(
            RectF(destination.left, destination.top, destination.left + halfW, destination.top + halfH),
            RectF(destination.left + halfW, destination.top, destination.right, destination.top + halfH),
            RectF(destination.left, destination.top + halfH, destination.left + halfW, destination.bottom),
            RectF(destination.left + halfW, destination.top + halfH, destination.right, destination.bottom)
        )
        for (index in quadrants.indices) {
            val target = quadrants[index]
            val save = canvas.save()
            if (index == 1 || index == 3) canvas.scale(-1f, 1f, target.centerX(), target.centerY())
            if (index == 2 || index == 3) canvas.scale(1f, -1f, target.centerX(), target.centerY())
            canvas.drawBitmap(atlas, source, target, paint)
            canvas.restoreToCount(save)
        }
        return true
    }

    /** Select the supplied floor artwork for the room's actual shape. */
    fun drawRoomFloor(canvas: Canvas, destination: RectF, roomShape: Int): Boolean {
        return when (roomShape) {
            2, 3, 4, 5, 6, 7 -> drawNarrowFloor(canvas, destination)
            8, 9, 10, 11, 12 -> drawLRoomFloor(canvas, destination)
            1 -> drawStandardFloor(canvas, destination)
            else -> false
        }
    }

    /** Draw the game's supplied narrow-room floor artwork into its room-space destination. */
    fun drawNarrowFloor(canvas: Canvas, destination: RectF): Boolean {
        val bitmap = narrowFloor ?: return false
        canvas.drawBitmap(bitmap, null, destination, paint)
        return true
    }

    /** Draw the game's supplied L-room floor artwork into its room-space destination. */
    fun drawLRoomFloor(canvas: Canvas, destination: RectF): Boolean {
        val bitmap = lRoomFloor ?: return false
        canvas.drawBitmap(bitmap, null, destination, paint)
        return true
    }

    fun drawProps(
        canvas: Canvas,
        animation: String,
        elapsedSeconds: Float,
        x: Float,
        y: Float,
        scale: Float
    ): Boolean = props?.draw(canvas, animation, elapsedSeconds, x, y, scale) == true

    fun close() {
        listOfNotNull(backdropAtlas, narrowFloor, lRoomFloor, rocks, normalDoor, pit)
            .distinct().forEach { if (!it.isRecycled) it.recycle() }
        props?.close()
    }

    companion object {
        fun load(context: Context, gameTree: Uri, backdropId: Int): StageBackdropAssets {
            val access = GameResourceAccess(context, gameTree)
            val records = access.open("backdrops.xml").use {
                GameXmlMetadataParser.parse(it, "backdrops.xml")
            }
            val root = records.firstOrNull { it.tag.equals("backdrops", true) }
                ?: throw IllegalArgumentException("backdrops.xml has no backdrops root")
            val entry = records.firstOrNull {
                it.tag.equals("backdrop", true) && it.attributes["id"]?.toIntOrNull() == backdropId
            } ?: throw IllegalArgumentException("Backdrop $backdropId is not defined in backdrops.xml")

            val gfxRoot = root.attributes["gfxroot"] ?: "gfx/backdrop/"
            val gridRoot = root.attributes["gridgfxroot"] ?: "gfx/grid/"
            fun path(rootPath: String, file: String?): String? =
                file?.takeIf { it.isNotBlank() }?.let { rootPath.trimEnd('/') + "/" + it }

            val warnings = mutableListOf<String>()
            fun bitmap(relativePath: String?): Bitmap? {
                if (relativePath == null) return null
                return runCatching { access.decodeBitmap(relativePath, maxDimension = 8192) }
                    .onFailure { warnings += "$relativePath: ${it.message ?: "could not load"}" }
                    .getOrNull()
            }

            val atlasPath = path(gfxRoot, entry.attributes["gfx"])
            val narrowPath = path(gfxRoot, entry.attributes["nfloorgfx"])
            val lRoomPath = path(gfxRoot, entry.attributes["lfloorgfx"])
            val rocksPath = path(gridRoot, entry.attributes["rocks"])
            val doorPath = path(gridRoot, entry.attributes["door"])
            val pitPath = path(gridRoot, entry.attributes["pit"])
            val propsPath = path(gridRoot, entry.attributes["props"])
            val props = propsPath?.let { assetPath ->
                runCatching {
                    val document = access.open(assetPath).use { Anm2MetadataParser.parse(it, assetPath) }
                    val firstAnimation = document.animations.firstOrNull()?.name
                        ?: throw IllegalArgumentException("Props ANM2 has no animations")
                    Anm2CanvasRenderer.load(context, gameTree, assetPath, firstAnimation)
                }.onFailure { warnings += "$assetPath: ${it.message ?: "could not load"}" }
                    .getOrNull()
            }

            return StageBackdropAssets(
                backdropId,
                bitmap(atlasPath),
                bitmap(narrowPath),
                bitmap(lRoomPath),
                bitmap(rocksPath),
                bitmap(doorPath),
                bitmap(pitPath),
                props,
                warnings
            )
        }
    }
}
