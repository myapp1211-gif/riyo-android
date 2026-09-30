package com.riyo.app.domain.model

/**
 * A Space the user created ("Clients", "Family", "Investments"). Default Spaces stay the [Category]
 * enum with their canonical names; custom Spaces are identified by a stable "custom:<uuid>" id.
 *
 * A custom Space is where an item *lives*. What the item *is* (money, a meeting…) still comes from
 * Riyo's classification, so scoring, money parsing and the safety floor are unaffected by moving
 * something into a custom Space.
 */
data class CustomSpace(
    val id: String,
    val name: String,
    /** Key into a small curated icon set (see [SpaceIcons]); storage never depends on a UI library. */
    val icon: String = SpaceIcons.DEFAULT,
    /** Key into a small curated accent palette (see [SpaceAccents]). */
    val accent: String = SpaceAccents.DEFAULT,
    val sortOrder: Int = 0,
    val enabled: Boolean = true,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

object SpaceIcons {
    const val DEFAULT = "star"
    val ALL = listOf("star", "wallet", "trending", "family", "heart", "health", "briefcase", "search", "cart", "plane", "home", "school", "pet", "sport")
}

object SpaceAccents {
    const val DEFAULT = "teal"
    val ALL = listOf("teal", "blue", "green", "purple", "orange", "pink", "red", "gray")
}

/** Space ids: a default Space is its [Category] name; a custom one is "custom:<uuid>". */
object SpaceIds {
    const val CUSTOM_PREFIX = "custom:"

    fun isCustom(id: String?): Boolean = id != null && id.startsWith(CUSTOM_PREFIX)

    /** The default Space for this id, or null if it's a custom id (or unknown). */
    fun defaultOf(id: String?): Category? =
        if (id == null || isCustom(id)) null else Category.entries.firstOrNull { it.name == id }

    fun newCustomId(): String = CUSTOM_PREFIX + java.util.UUID.randomUUID().toString()
}

/** Result of checking a proposed Space name. */
sealed interface SpaceNameCheck {
    data class Ok(val name: String) : SpaceNameCheck
    data object Blank : SpaceNameCheck
    data object TooLong : SpaceNameCheck
    /** Matches a default Space ("Finance" ≈ Money): use that one instead of duplicating it. */
    data class SameAsDefault(val space: Category) : SpaceNameCheck
    data class SameAsCustom(val space: CustomSpace) : SpaceNameCheck
}

object SpaceNames {
    const val MAX_LENGTH = 24

    /** Names that already mean a default Space. Compared case- and space-insensitively. */
    private val ALIASES: Map<Category, List<String>> = mapOf(
        Category.FINANCE to listOf("money", "finance", "banking", "bank", "payments"),
        Category.WORK to listOf("work", "office"),
        Category.PERSONAL to listOf("personal", "messages", "people"),
        Category.SOCIAL to listOf("social", "social media"),
        Category.SHOPPING to listOf("shopping", "shop", "orders"),
        Category.ENTERTAINMENT to listOf("entertainment", "fun", "media"),
        Category.TRAVEL_DELIVERY to listOf("travel", "delivery", "deliveries", "trips"),
        Category.CALENDAR to listOf("calendar", "events", "reminders"),
        Category.NEWS to listOf("news", "headlines"),
        Category.OTHER to listOf("other"),
    )

    private fun norm(s: String) = s.trim().replace(Regex("\\s+"), " ").lowercase()

    /**
     * @param existing current custom Spaces; [renaming] is the Space being renamed (it may keep its own name).
     */
    fun validate(name: String, existing: List<CustomSpace>, renaming: String? = null): SpaceNameCheck {
        val clean = name.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty()) return SpaceNameCheck.Blank
        if (clean.length > MAX_LENGTH) return SpaceNameCheck.TooLong
        val n = norm(clean)
        ALIASES.entries.firstOrNull { (_, names) -> n in names }?.let { return SpaceNameCheck.SameAsDefault(it.key) }
        existing.firstOrNull { it.id != renaming && norm(it.name) == n }?.let { return SpaceNameCheck.SameAsCustom(it) }
        return SpaceNameCheck.Ok(clean)
    }
}

/**
 * Every Space the user can see, in display order: the default Spaces, then enabled custom Spaces by
 * their sortOrder. Resolves labels for any Space id, and says which ids may receive items.
 */
class SpaceCatalog(customs: List<CustomSpace>) {
    val custom: List<CustomSpace> = customs.sortedWith(compareBy<CustomSpace> { it.sortOrder }.thenBy { it.createdAt })
    val enabledCustom: List<CustomSpace> = custom.filter { it.enabled }
    private val byId = custom.associateBy { it.id }

    /** Ids a notification may be filed under right now (deleted or disabled custom Spaces are not). */
    val activeCustomIds: Set<String> = enabledCustom.map { it.id }.toSet()

    fun custom(id: String?): CustomSpace? = id?.let { byId[it] }

    fun isActive(id: String?): Boolean = when {
        id == null -> false
        SpaceIds.isCustom(id) -> id in activeCustomIds
        else -> SpaceIds.defaultOf(id) != null
    }

    fun label(id: String?): String = SpaceIds.defaultOf(id)?.label ?: custom(id)?.name ?: "a removed Space"

    companion object {
        val EMPTY = SpaceCatalog(emptyList())
    }
}
