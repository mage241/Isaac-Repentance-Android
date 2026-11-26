package com.mage241.isaacandroid

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream

data class GameXmlRecord(
    val sourceFile: String,
    val tag: String,
    val depth: Int,
    val attributes: Map<String, String>,
    val parentTag: String? = null,
    val parentAttributes: Map<String, String> = emptyMap()
)

/** Bounded metadata-only parser for game configuration XML; never executes scripts or copies assets. */
object GameXmlMetadataParser {
    const val MAX_FILE_BYTES = 8 * 1024 * 1024
    const val MAX_RECORDS_PER_FILE = 50_000
    const val MAX_ATTRIBUTES_PER_RECORD = 64
    const val MAX_ATTRIBUTE_VALUE_CHARS = 4096

    fun parse(input: InputStream, sourceFile: String): List<GameXmlRecord> {
        val bounded = readBounded(input)
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        runCatching { parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false) }
        parser.setInput(bounded.inputStream(), "UTF-8")
        val records = ArrayList<GameXmlRecord>()
        val ancestors = HashMap<Int, Pair<String, Map<String, String>>>()
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.END_TAG) {
                ancestors.remove(parser.depth)
                continue
            }
            if (parser.eventType != XmlPullParser.START_TAG) continue
            require(records.size < MAX_RECORDS_PER_FILE) {
                "XML record count exceeds safety limit in $sourceFile"
            }
            val count = parser.attributeCount
            require(count <= MAX_ATTRIBUTES_PER_RECORD) {
                "XML attribute count exceeds safety limit in $sourceFile"
            }
            val attributes = LinkedHashMap<String, String>(count)
            for (index in 0 until count) {
                val name = parser.getAttributeName(index)
                val value = parser.getAttributeValue(index).orEmpty()
                require(value.length <= MAX_ATTRIBUTE_VALUE_CHARS) {
                    "XML attribute value exceeds safety limit in $sourceFile"
                }
                attributes[name] = value
            }
            val depth = parser.depth
            val parent = ancestors[depth - 1]
            records.add(
                GameXmlRecord(
                    sourceFile = sourceFile,
                    tag = parser.name.orEmpty(),
                    depth = depth,
                    attributes = attributes,
                    parentTag = parent?.first,
                    parentAttributes = parent?.second.orEmpty()
                )
            )
            ancestors[depth] = parser.name.orEmpty() to attributes
        }
        return records
    }

    private fun readBounded(input: InputStream): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(8192)
        while (true) {
            val count = input.read(chunk)
            if (count < 0) break
            require(output.size() + count <= MAX_FILE_BYTES) {
                "XML file exceeds 8 MiB safety limit"
            }
            output.write(chunk, 0, count)
        }
        return output.toByteArray()
    }
}
