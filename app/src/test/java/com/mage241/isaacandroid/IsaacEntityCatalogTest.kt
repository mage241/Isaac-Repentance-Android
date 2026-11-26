package com.mage241.isaacandroid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IsaacEntityCatalogTest {
    private val definitions = listOf(
        IsaacEntityDefinition("Gaper", "10", "0", "0"),
        IsaacEntityDefinition("Red Gaper", "10", "1", "0"),
        IsaacEntityDefinition("Special Red Gaper", "10", "1", "2"),
        IsaacEntityDefinition("Fly", "13", null, null),
        IsaacEntityDefinition("Invalid", "not-a-number", null, null)
    )

    @Test fun resolvesExactTypeVariantSubtypeFirst() {
        val result = IsaacEntityCatalog(definitions).resolve(StbEntityEntry(10, 1, 2, 1f))
        assertEquals("Special Red Gaper", result?.definition?.name)
        assertEquals(ResolvedIsaacEntity.MatchLevel.EXACT, result?.matchLevel)
    }

    @Test fun fallsBackToTypeAndVariantThenType() {
        val catalog = IsaacEntityCatalog(definitions)
        val variant = catalog.resolve(StbEntityEntry(10, 1, 99, 1f))
        assertEquals("Red Gaper", variant?.definition?.name)
        assertEquals(ResolvedIsaacEntity.MatchLevel.TYPE_AND_VARIANT, variant?.matchLevel)

        val type = catalog.resolve(StbEntityEntry(10, 9, 99, 1f))
        assertEquals("Gaper", type?.definition?.name)
        assertEquals(ResolvedIsaacEntity.MatchLevel.TYPE_ONLY, type?.matchLevel)
    }

    @Test fun missingAndInvalidIdsAreNotInvented() {
        val catalog = IsaacEntityCatalog(definitions)
        assertNull(catalog.resolve(StbEntityEntry(999, 0, 0, 1f)))
        assertEquals(4, catalog.indexedDefinitionCount)
    }

    @Test fun resolvesEveryKnownEntryInSpawnStack() {
        val catalog = IsaacEntityCatalog(definitions)
        val stack = StbSpawnStack(2, 3, listOf(
            StbEntityEntry(10, 0, 0, 1f),
            StbEntityEntry(13, 0, 0, 1f),
            StbEntityEntry(999, 0, 0, 1f)
        ))
        assertEquals(listOf("Gaper", "Fly"), catalog.resolveAll(stack).map { it.definition.name })
    }
}
