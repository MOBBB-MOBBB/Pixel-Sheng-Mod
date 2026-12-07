package com.drdisagree.pixellauncherenhanced.data.config

/**
 * Which group of preferences a backup file covers.
 *
 * Every preference is owned by exactly one section so that the backup cards mirror the sections
 * of the dashboard. Preferences that do not belong to any of the named sections (internal book
 * keeping, hook state, cached values...) are only part of [ALL].
 */
enum class BackupSection {

    SHENG,
    ICONS,
    DRAWER,
    FOLDERS,
    RECENTS,
    ALL;

    /** True when [key] belongs to this section. */
    fun includes(key: String): Boolean {
        if (this == ALL) return true

        return ownerOf(key) == this
    }

    /**
     * File name prefix used by the storage access framework dialog, e.g. `PLE_Icons_`.
     */
    val fileNamePrefix: String
        get() = "PLE_" + name.lowercase().replaceFirstChar { it.uppercase() } + "_"

    companion object {

        /**
         * Ordered matching rules. Order matters: the first match wins, so a preference such as
         * `xposed_dockiconcount` is owned by [SHENG] even though it mentions "icon".
         */
        private val RULES = listOf(
            SHENG to listOf(
                "desktopsearchbar",
                "dockiconcount",
                "dockcornerradius",
                "taskbaroffsetfix",
                "shade"
            ),
            FOLDERS to listOf("folder"),
            RECENTS to listOf("recents", "freeform", "clearall", "meminfo"),
            DRAWER to listOf("drawer", "hideapp", "searchhidden"),
            ICONS to listOf(
                "icon",
                "themed",
                "textsize",
                "colordot",
                "popup",
                "notificationdot"
            )
        )

        private fun ownerOf(key: String): BackupSection? {
            val name = key.lowercase()

            return RULES.firstOrNull { (_, needles) -> needles.any { name.contains(it) } }?.first
        }
    }
}
