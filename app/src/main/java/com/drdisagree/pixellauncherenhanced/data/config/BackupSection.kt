package com.drdisagree.pixellauncherenhanced.data.config

import androidx.annotation.StringRes
import com.drdisagree.pixellauncherenhanced.R

/**
 * Which group of preferences a backup file covers.
 *
 * Every preference is owned by exactly one section so that the backup cards mirror the sections
 * of the dashboard. Preferences that do not belong to any of the named sections (internal book
 * keeping, hook state, cached values...) are only part of [ALL].
 */
enum class BackupSection(@StringRes val titleRes: Int) {

    SHENG(R.string.fragment_sheng_tweaks_title),
    ICONS(R.string.fragment_icons_title),
    DRAWER(R.string.fragment_app_drawer_title),
    FOLDERS(R.string.fragment_folders_title),
    RECENTS(R.string.fragment_recents_title),
    ALL(R.string.section_full_backup_title);

    /** True when [key] belongs to this section. */
    fun includes(key: String): Boolean {
        if (this == ALL) return true

        return ownerOf(key) == this
    }

    /**
     * True when a backup created for [source] may be restored through this card.
     *
     * A backup of only this section always fits, and so does a full backup — restoring it applies
     * just the keys of this section. The opposite direction is refused: pulling a single section
     * file through [ALL] would clear every other preference while writing back only one section.
     */
    fun accepts(source: BackupSection): Boolean {
        return source == this || source == ALL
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
