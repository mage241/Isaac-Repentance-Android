package com.mage241.isaacandroid

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream

data class Anm2SpriteSheet(val id: Int, val path: String)
data class Anm2Layer(val id: Int, val name: String, val spriteSheetId: Int)
data class Anm2Frame(
    val xCrop: Int,
    val yCrop: Int,
    val width: Int,
    val height: Int,
    val xPivot: Float,
    val yPivot: Float,
    val xPosition: Float,
    val yPosition: Float,
    val xScale: Float,
    val yScale: Float,
    val rotation: Float,
    val delay: Int,
    val visible: Boolean
)
data class Anm2Animation(
    val name: String,
    val declaredFrameCount: Int,
    val loop: Boolean,
    val layerFrames: Map<Int, List<Anm2Frame>>
)
data class Anm2Document(
    val sourceName: String,
    val version: Int?,
    val fps: Int?,
    val spriteSheets: List<Anm2SpriteSheet>,
    val layers: List<Anm2Layer>,
    val animations: List<Anm2Animation>
) {
    fun resolveSpriteSheet(id: Int): String? = spriteSheets.firstOrNull { it.id == id }?.path

    fun spriteSheetForLayer(layerId: Int): String? =
        layers.firstOrNull { it.id == layerId }?.let { resolveSpriteSheet(it.spriteSheetId) }

    /** Select a frame using the ANM2 delay ticks and source animation FPS. */
    fun frameAt(animationName: String, layerId: Int, elapsedSeconds: Float): Anm2Frame? {
        val animation = animations.firstOrNull { it.name == animationName } ?: return null
        val frames = animation.layerFrames[layerId] ?: return null
        if (frames.isEmpty()) return null
        val totalTicks = frames.sumOf { it.delay.coerceAtLeast(1) }.toLong()
        if (totalTicks <= 0L) return frames.first()
        var tick = (elapsedSeconds.coerceAtLeast(0f) * (fps ?: 30).coerceAtLeast(1)).toLong()
        tick = if (animation.loop) tick % totalTicks else tick.coerceAtMost(totalTicks - 1L)
        for (frame in frames) {
            val duration = frame.delay.coerceAtLeast(1).toLong()
            if (tick < duration) return frame
            tick -= duration
        }
        return frames.last()
    }

    /** Resolve an ANM2-relative spritesheet reference to a path below resources/. */
    fun resolveSpriteSheetResourcePath(sourceRelativePath: String, spriteSheetId: Int): String? {
        val sheet = resolveSpriteSheet(spriteSheetId)?.replace('\\\\', '/') ?: return null
        val source = sourceRelativePath.replace('\\\\', '/')
        require(!source.startsWith('/') && source.split('/').none { it == ".." || it == "." }) {
            "Unsafe ANM2 source path"
        }
        require(!sheet.startsWith('/') && sheet.split('/').none { it == ".." || it == "." }) {
            "Unsafe spritesheet path"
        }
        if (sheet.startsWith("gfx/")) return sheet
        val parent = source.substringBeforeLast('/', "")
        return if (parent.isEmpty()) sheet else "$parent/$sheet"
    }
}

/** Bounded parser for the XML-based ANM2 animation metadata format. */
object Anm2MetadataParser {
    private const val MAX_SPRITESHEETS = 64
    private const val MAX_LAYERS = 128
    private const val MAX_ANIMATIONS = 512
    private const val MAX_FRAMES_PER_FILE = 16_384

    fun parse(input: InputStream, sourceName: String): Anm2Document {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(input, "UTF-8")

        val sheets = mutableListOf<Anm2SpriteSheet>()
        val layers = mutableListOf<Anm2Layer>()
        val animations = mutableListOf<Anm2Animation>()
        var version: Int? = null
        var fps: Int? = null
        var currentAnimation: String? = null
        var declaredFrames = 0
        var loop = false
        var currentLayerId: Int? = null
        val frameMap = linkedMapOf<Int, MutableList<Anm2Frame>>()
        var totalFrames = 0

        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "Info" -> {
                        version = parser.intAttr("Version")
                        fps = parser.intAttr("Fps")
                    }
                    "Spritesheet" -> if (sheets.size < MAX_SPRITESHEETS) {
                        val id = parser.intAttr("Id") ?: sheets.size
                        val path = parser.getAttributeValue(null, "Path").orEmpty()
                            .replace('\\', '/')
                        if (path.isNotBlank()) sheets.add(Anm2SpriteSheet(id, path))
                    }
                    "Layer" -> if (layers.size < MAX_LAYERS) {
                        val id = parser.intAttr("Id") ?: layers.size
                        val name = parser.getAttributeValue(null, "Name").orEmpty()
                        val sheetId = parser.intAttr("SpritesheetId") ?: 0
                        layers.add(Anm2Layer(id, name, sheetId))
                    }
                    "Animation" -> if (animations.size < MAX_ANIMATIONS) {
                        currentAnimation = parser.getAttributeValue(null, "Name").orEmpty()
                        declaredFrames = parser.intAttr("FrameNum") ?: 0
                        loop = parser.getAttributeValue(null, "Loop").equals("true", true)
                        frameMap.clear()
                        currentLayerId = null
                    }
                    "LayerAnimation" -> currentLayerId = parser.intAttr("LayerId")
                    "Frame" -> {
                        val layerId = currentLayerId
                        if (currentAnimation != null && layerId != null && totalFrames < MAX_FRAMES_PER_FILE) {
                            val frames = frameMap.getOrPut(layerId) { mutableListOf() }
                            frames.add(
                                Anm2Frame(
                                    xCrop = parser.intAttr("XCrop") ?: 0,
                                    yCrop = parser.intAttr("YCrop") ?: 0,
                                    width = parser.intAttr("Width") ?: 0,
                                    height = parser.intAttr("Height") ?: 0,
                                    xPivot = parser.floatAttr("XPivot") ?: 0f,
                                    yPivot = parser.floatAttr("YPivot") ?: 0f,
                                    xPosition = parser.floatAttr("XPosition") ?: 0f,
                                    yPosition = parser.floatAttr("YPosition") ?: 0f,
                                    xScale = parser.floatAttr("XScale") ?: 100f,
                                    yScale = parser.floatAttr("YScale") ?: 100f,
                                    rotation = parser.floatAttr("Rotation") ?: 0f,
                                    delay = parser.intAttr("Delay") ?: 1,
                                    visible = !parser.getAttributeValue(null, "Visible").equals("false", true)
                                )
                            )
                            totalFrames++
                        }
                    }
                }
                XmlPullParser.END_TAG -> when (parser.name) {
                    "LayerAnimation" -> currentLayerId = null
                    "Animation" -> {
                        val name = currentAnimation
                        if (name != null && animations.size < MAX_ANIMATIONS) {
                            animations.add(
                                Anm2Animation(
                                    name,
                                    declaredFrames,
                                    loop,
                                    frameMap.mapValues { it.value.toList() }
                                )
                            )
                        }
                        currentAnimation = null
                        currentLayerId = null
                        frameMap.clear()
                    }
                }
            }
        }

        return Anm2Document(sourceName, version, fps, sheets, layers, animations)
    }

    private fun XmlPullParser.intAttr(name: String): Int? =
        getAttributeValue(null, name)?.toIntOrNull()

    private fun XmlPullParser.floatAttr(name: String): Float? =
        getAttributeValue(null, name)?.toFloatOrNull()
}
