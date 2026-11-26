package com.mage241.isaacandroid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class GameXmlCatalogTest {
    private val catalog = GameXmlCatalog(listOf(
        GameXmlRecord("items.xml", "passive", 2, mapOf("id" to "1", "name" to "Collectible A", "description" to "#A_DESC", "gfx" to "Collectibles_001.png")),
        GameXmlRecord("items.xml", "active", 2, mapOf("id" to "2", "name" to "Collectible B")),
        GameXmlRecord("players.xml", "player", 1, mapOf("id" to "0", "name" to "Isaac", "skin" to "Character_001.png")),
        GameXmlRecord("stages.xml", "stage", 2, mapOf("id" to "1", "name" to "Basement", "path" to "01.Basement.xml", "music" to "1", "backdrop" to "1"), "stages", mapOf("root" to "rooms/", "greedroot" to "rooms/greed/")),
        GameXmlRecord("itempools.xml", "Pool", 1, mapOf("Name" to "treasure")),
        GameXmlRecord("itempools.xml", "Item", 2, mapOf("Id" to "1", "Weight" to "1", "DecreaseBy" to "1", "RemoveOn" to "0.1"), "Pool", mapOf("Name" to "treasure")),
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

    @Test fun createsTypedItemPlayerAndStageDefinitions() {
        assertEquals(1, catalog.items().first().id)
        assertEquals("passive", catalog.items().first().kind)
        assertEquals(0, catalog.players().single().id)
        assertEquals("Character_001.png", catalog.players().single().skin)
        assertEquals("01.Basement.xml", catalog.stages().single().roomFile)
        assertEquals(1, catalog.stages().single().musicId)
    }

    @Test fun retainsNestedItemPoolAssociation() {
        val entry = catalog.itemPoolEntries().single()
        assertEquals("treasure", entry.pool)
        assertEquals(1, entry.itemId)
        assertEquals(1f, entry.weight!!, 0f)
    }
    @Test fun mapsStageMetadataToItsRoomFileAndSpecialRoomLibrary() {
        val rooms = listOf(
            StbRoomTemplate(1, 0, 0, 1, "basement-room", 1f, 13, 7, 1, emptyList(), emptyList(), "rooms/01.basement.stb"),
            StbRoomTemplate(1, 0, 0, 1, "special-room", 1f, 13, 7, 1, emptyList(), emptyList(), "rooms/00.special rooms.stb"),
            StbRoomTemplate(1, 0, 0, 1, "caves-room", 1f, 13, 7, 1, emptyList(), emptyList(), "rooms/04.caves.stb")
        )
        val selected = catalog.roomsForStage(1, StbRoomLibrary(rooms))
        assertEquals(listOf("basement-room", "special-room"), selected.map { it.name })
        assertEquals(listOf("basement-room"), catalog.roomsForStage(1, StbRoomLibrary(rooms), false).map { it.name })
    }
    @Test fun resolvesGreedRoomsAndSpecialRoomsFromGreedRoot() {
        val greedCatalog = GameXmlCatalog(listOf(
            GameXmlRecord(
                "stages.xml", "stage", 2,
                mapOf("id" to "24", "name" to "The Shop", "path" to "24.The Shop.xml"),
                "stages", mapOf("root" to "rooms/", "greedroot" to "rooms/greed/")
            )
        ))
        val rooms = listOf(
            StbRoomTemplate(1, 0, 0, 1, "greed-shop", 1f, 13, 7, 1, emptyList(), emptyList(), "rooms/greed/24.the shop.stb"),
            StbRoomTemplate(1, 0, 0, 1, "greed-special", 1f, 13, 7, 1, emptyList(), emptyList(), "rooms/greed/00.special rooms.stb"),
            StbRoomTemplate(1, 0, 0, 1, "normal-shop", 1f, 13, 7, 1, emptyList(), emptyList(), "rooms/24.the shop.stb")
        )
        assertEquals(
            listOf("greed-shop", "greed-special"),
            greedCatalog.roomsForStage(24, StbRoomLibrary(rooms)).map { it.name }
        )
    }

    @Test fun reportsDistinctSourceFiles() {
        assertEquals(setOf("items.xml", "players.xml", "stages.xml", "itempools.xml"), catalog.sourceFiles)
    }
}
