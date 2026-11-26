package com.mage241.isaacandroid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class GameXmlCatalogTest {
    private val catalog = GameXmlCatalog(listOf(
        GameXmlRecord("items.xml", "passive", 2, mapOf("id" to "1", "name" to "Collectible A")),
        GameXmlRecord("items.xml", "active", 2, mapOf("id" to "2", "name" to "Collectible B")),
        GameXmlRecord("players.xml", "player", 1, mapOf("id" to "0", "name" to "Isaac")),
        GameXmlRecord("stages.xml", "stage", 1, mapOf("id" to "1", "name" to "Basement"))
    ))

    @Test fun filtersBySourceAndTagCaseInsensitively() {
        assertEquals(2, catalog.find(GameXmlQuery(sourceFile = "ITEMS.XML")).size)
        assertEquals("Collectible A", catalog.first(GameXmlQuery(tag = "PASSIVE"))?.attributes?.get("name"))
    }

    @Test fun filtersByMultipleAttributes() {
        val result = catalog.find(GameXmlQuery(sourceFile = "items.xml", attributes = mapOf("id" to "2", "name" to "Collectible B")))
        assertEquals(1, result.size)
        assertEquals("active", result.single().tag)
    }

    @Test fun unknownMetadataDoesNotProduceInventedRecords() {
        assertNull(catalog.first(GameXmlQuery(sourceFile = "bosses.xml")))
        assertNotNull(catalog.first(GameXmlQuery(tag = "stage", attributes = mapOf("id" to "1"))))
    }

    @Test fun reportsDistinctSourceFiles() {
        assertEquals(setOf("items.xml", "players.xml", "stages.xml"), catalog.sourceFiles)
    }
}
