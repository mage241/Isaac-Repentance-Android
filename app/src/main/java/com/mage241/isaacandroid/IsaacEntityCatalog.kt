package com.mage241.isaacandroid

/** Stable lookup key matching the numeric identity stored in STB spawn entries. */
data class IsaacEntityKey(val type: Int, val variant: Int, val subtype: Int)

/** Resolved XML definition plus the lookup key that matched it. */
data class ResolvedIsaacEntity(
    val key: IsaacEntityKey,
    val definition: IsaacEntityDefinition,
    val matchLevel: MatchLevel
) {
    enum class MatchLevel { EXACT, TYPE_AND_VARIANT, TYPE_ONLY }
}

/**
 * Indexes entity definitions decoded from the user's entities2.xml.
 * Fallback matching is explicit so callers can distinguish exact IDs from broad matches.
 */
class IsaacEntityCatalog(definitions: List<IsaacEntityDefinition>) {
    private val exact = LinkedHashMap<IsaacEntityKey, IsaacEntityDefinition>()
    private val variant = LinkedHashMap<Pair<Int, Int>, IsaacEntityDefinition>()
    private val typeOnly = LinkedHashMap<Int, IsaacEntityDefinition>()

    init {
        definitions.forEach { definition ->
            val type = definition.id?.toIntOrNull() ?: return@forEach
            val variantId = definition.variant?.toIntOrNull() ?: 0
            val subtypeId = definition.subtype?.toIntOrNull() ?: 0
            exact.putIfAbsent(IsaacEntityKey(type, variantId, subtypeId), definition)
            variant.putIfAbsent(type to variantId, definition)
            typeOnly.putIfAbsent(type, definition)
        }
    }

    fun resolve(entry: StbEntityEntry): ResolvedIsaacEntity? {
        val key = IsaacEntityKey(entry.type, entry.variant, entry.subtype)
        exact[key]?.let { return ResolvedIsaacEntity(key, it, ResolvedIsaacEntity.MatchLevel.EXACT) }
        variant[entry.type to entry.variant]?.let {
            return ResolvedIsaacEntity(key, it, ResolvedIsaacEntity.MatchLevel.TYPE_AND_VARIANT)
        }
        typeOnly[entry.type]?.let {
            return ResolvedIsaacEntity(key, it, ResolvedIsaacEntity.MatchLevel.TYPE_ONLY)
        }
        return null
    }

    fun resolveAll(stack: StbSpawnStack): List<ResolvedIsaacEntity> =
        stack.entities.mapNotNull(::resolve)

    val indexedDefinitionCount: Int get() = exact.size
}
