package com.btsoftware.launcher.data

import com.btsoftware.launcher.data.model.AppCategory

/**
 * SmartFolders — auto-detection of where each app belongs.
 *
 * The launcher files every app the user has not explicitly placed into a
 * named glass folder so the home screen never scatters. Resolution order:
 *
 *  1. BT ecosystem (BT Suite)
 *  2. Finance / Shopping / Games keyword overrides
 *  3. Faith apps (Bible…) → Study
 *  4. The existing heuristic [AppRepository.categorize] category
 *
 * Folder names are stable strings — they double as the Room folder names and
 * must not drift between releases (existing folders match case-insensitively).
 */
object SmartFolders {

    const val BT_SUITE = "BT Suite"
    const val FINANCE = "Finance"
    const val SHOPPING = "Shopping"
    const val GAMES = "Games"
    const val STUDY = "Study"
    const val AI_DEV = "AI & Dev"
    const val MEDIA = "Media"
    const val SOCIAL = "Social"
    const val TOOLS = "Tools"

    /** Returns the folder name for [packageName]/[label], or null to skip. */
    fun folderNameFor(
        packageName: String,
        label: String,
        category: AppCategory
    ): String? {
        val pkg = packageName.lowercase()
        val name = label.lowercase()

        // 1. BT ecosystem first — owns its own folder.
        if (pkg.startsWith("com.btsoftware") ||
            pkg.startsWith("com.btplayer") ||
            name == "bt" || name.startsWith("bt ")
        ) {
            return BT_SUITE
        }

        // 2. Money apps.
        if (FINANCE_KEYWORDS.any { it in pkg || it in name }) return FINANCE

        // 3. Shopping.
        if (SHOPPING_KEYWORDS.any { it in pkg || it in name }) return SHOPPING

        // 4. Games.
        if (GAME_KEYWORDS.any { it in pkg || it in name }) return GAMES

        // 5. Faith / devotional → Study.
        if ("bible" in pkg || "bible" in name || "devotion" in name) return STUDY

        // 6. Existing heuristic category.
        return when (category) {
            AppCategory.AI_DEV -> AI_DEV
            AppCategory.STUDY -> STUDY
            // Not every app belongs in a folder: media/social/tools stay on
            // the home pages — the user files those manually if wanted.
            AppCategory.MEDIA -> null
            AppCategory.SOCIAL -> null
            AppCategory.TOOLS -> null
            AppCategory.ALL -> null
        }
    }

    private val FINANCE_KEYWORDS = listOf(
        "ecocash", "innbucks", "zipit", "bank", "wallet", "paypal", "stripe",
        "cash", "trade", "invest", "equity", "cbz", "steward", "nmb", "posb"
    )

    private val SHOPPING_KEYWORDS = listOf(
        "aliexpress", "amazon", "jumia", "takealot", "temu", "ebay",
        "alibaba", "shop", "store", "market", "wish"
    )

    private val GAME_KEYWORDS = listOf(
        "chess", "game", "puzzle", "ludo", "solitaire", "minecraft",
        "pubg", "freefire", "efootball", "dice", "gameroom"
    )
}
