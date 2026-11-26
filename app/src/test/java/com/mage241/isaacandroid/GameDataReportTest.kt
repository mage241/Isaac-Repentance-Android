package com.mage241.isaacandroid

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GameDataReportTest {
    @Test fun acceptsResourcesLayoutWithRoomsDirectory() {
        val report = GameDataReport(
            entriesVisited = 12,
            resourceRootFound = true,
            hasEntitiesXml = true,
            hasGraphics = true,
            hasRooms = true,
            hasXmlDirectory = false,
            hasAudio = false,
            extensionCounts = emptyMap(),
            truncated = false
        )
        assertTrue(report.minimumDataPresent)
    }

    @Test fun acceptsResourcesLayoutWithXmlDirectoryWhenRoomsIsNotPresent() {
        val report = GameDataReport(
            entriesVisited = 12,
            resourceRootFound = true,
            hasEntitiesXml = true,
            hasGraphics = true,
            hasRooms = false,
            hasXmlDirectory = true,
            hasAudio = false,
            extensionCounts = emptyMap(),
            truncated = false
        )
        assertTrue(report.minimumDataPresent)
    }

    @Test fun rejectsResourceRootWithoutEntityDefinitions() {
        val report = GameDataReport(
            entriesVisited = 12,
            resourceRootFound = true,
            hasEntitiesXml = false,
            hasGraphics = true,
            hasRooms = true,
            hasXmlDirectory = false,
            hasAudio = false,
            extensionCounts = emptyMap(),
            truncated = false
        )
        assertFalse(report.minimumDataPresent)
    }
}
