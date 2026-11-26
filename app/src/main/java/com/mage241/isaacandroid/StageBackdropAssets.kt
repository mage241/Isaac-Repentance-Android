package com.mage241.isaacandroid

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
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

    /** Select the supplied special floor artwork for a Repentance room shape. */
    fun drawRoomFloor(canvas: Canvas, destination: RectF, roomShape: Int): Boolean {
        return when (roomShape) {
            2, 3, 4, 5, 6, 7 -> drawNarrowFloor(canvas, destination)
            8, 9, 10, 11, 12 -> drawLRoomFloor(canvas, destination)
            else -> false // 1x1 floor variants are cropped from the main backdrop atlas.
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
