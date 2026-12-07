package com.drdisagree.pixellauncherenhanced.utils

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Base64
import com.drdisagree.pixellauncherenhanced.PLEnhanced.Companion.appContext
import com.drdisagree.pixellauncherenhanced.BuildConfig
import com.drdisagree.pixellauncherenhanced.R
import com.drdisagree.pixellauncherenhanced.data.common.Constants.APP_BLOCK_LIST
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DOCK_DATABASE_ICON_COUNT
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DRAWER_FOLDERS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.DRAWER_TABS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.HIDE_APPS_FROM_APP_DRAWER
import com.drdisagree.pixellauncherenhanced.data.common.Constants.NO_DRAWER_AUTO_SCREENS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.NO_DRAWER_FIRST_SCREEN
import com.drdisagree.pixellauncherenhanced.data.common.Constants.SEARCH_HIDDEN_APPS
import com.drdisagree.pixellauncherenhanced.data.common.Constants.XPOSED_HOOK_CHECK
import com.drdisagree.pixellauncherenhanced.data.config.BackupSection
import com.drdisagree.pixellauncherenhanced.data.config.RPrefs
import com.drdisagree.pixellauncherenhanced.data.iconpack.CustomIconStore
import com.drdisagree.pixellauncherenhanced.data.iconpack.IconPackManager
import com.drdisagree.pixellauncherenhanced.xposed.utils.BootLoopProtector.LOAD_TIME_KEY_KEY
import com.drdisagree.pixellauncherenhanced.xposed.utils.BootLoopProtector.PACKAGE_STRIKE_KEY_KEY
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

object SettingsBackup {

    fun defaultFileName(section: BackupSection = BackupSection.ALL): String {
        return section.fileNamePrefix +
                SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) +
                ".plebackup"
    }

    suspend fun backup(
        context: Context,
        uri: Uri,
        section: BackupSection = BackupSection.ALL
    ) = withContext(Dispatchers.IO) {
        try {
            val bytes = backupBytes(section)
            val output = context.contentResolver.openOutputStream(uri, "wt")
                ?: throw BackupException(R.string.backup_failed)

            output.use { it.write(bytes) }
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
            throw e
        }
    }

    fun backupBytes(section: BackupSection = BackupSection.ALL): ByteArray {
        val root = JSONObject()
            .put(KEY_BACKUP_TYPE, BACKUP_TYPE)
            .put(KEY_FORMAT_VERSION, FORMAT_VERSION)
            .put(KEY_APP_VERSION, BuildConfig.VERSION_NAME)
            .put(KEY_SECTION, section.name)
            .put(KEY_PREFS, PrefsSnapshot.capture { !isExcluded(it, section) })

        if (section.shipsCustomIcons()) {
            root.put(KEY_CUSTOM_ICONS, captureCustomIcons())
        }

        return BackupCrypto.encrypt(BackupCrypto.SETTINGS_MAGIC, root.toString().toByteArray())
    }

    suspend fun restore(
        context: Context,
        uri: Uri,
        section: BackupSection = BackupSection.ALL
    ) = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw BackupException(R.string.settings_invalid_file)
        restoreBytes(bytes, section)
    }

    /**
     * Section a settings backup was created for, or `null` when [bytes] is not a settings backup.
     */
    fun sectionOfBackup(bytes: ByteArray): BackupSection? {
        if (BackupCrypto.wrongTypeMessage(bytes, BackupCrypto.SETTINGS_MAGIC) != null) return null

        return parseBackup(bytes)?.let { sectionOf(it) }
    }

    fun restoreBytes(bytes: ByteArray, section: BackupSection = BackupSection.ALL) {
        BackupCrypto.wrongTypeMessage(bytes, BackupCrypto.SETTINGS_MAGIC)?.let {
            throw BackupException(it)
        }

        val root = parseBackup(bytes) ?: throw BackupException(R.string.settings_invalid_file)
        val prefs = root.optJSONObject(KEY_PREFS)
            ?: throw BackupException(R.string.settings_invalid_file)

        val source = sectionOf(root)
        if (!section.accepts(source)) {
            throw BackupException(
                R.string.backup_section_mismatch,
                appContext.getString(source.titleRes),
                appContext.getString(section.titleRes)
            )
        }

        val editor = RPrefs.getPrefs.edit()
        PrefsSnapshot.apply(editor, prefs) { !isExcluded(it, section) }

        if (!editor.commit()) throw BackupException(R.string.backup_failed)

        if (section.shipsCustomIcons()) {
            restoreCustomIcons(root.optJSONObject(KEY_CUSTOM_ICONS))
            CustomIconStore.migrate(appContext)
        }
    }

    private fun BackupSection.shipsCustomIcons(): Boolean {
        return this == BackupSection.ICONS || this == BackupSection.ALL
    }

    /**
     * Which card the file was created from. Files written before sections existed, or with an
     * unknown name, are treated as full backups.
     */
    private fun sectionOf(root: JSONObject): BackupSection {
        val name = root.optString(KEY_SECTION)

        return BackupSection.values().firstOrNull { it.name == name } ?: BackupSection.ALL
    }

    private fun captureCustomIcons(): JSONObject {
        val icons = JSONObject()
        RPrefs.getPrefs.all.forEach { (key, value) ->
            if (key == null || !IconPackManager.isCustomIconKey(key) || !CustomIconStore.isStamp(value as? String)) return@forEach
            CustomIconStore.read(appContext, key)?.let { icons.put(key, Base64.encodeToString(it, Base64.NO_WRAP)) }
        }
        return icons
    }

    private fun restoreCustomIcons(icons: JSONObject?) {
        icons ?: return
        val editor = RPrefs.getPrefs.edit()
        icons.keys().forEach { key ->
            if (!CustomIconStore.isValidKey(key)) return@forEach
            val bytes = runCatching { Base64.decode(icons.getString(key), Base64.NO_WRAP) }.getOrNull() ?: return@forEach
            editor.putString(key, CustomIconStore.write(appContext, key, bytes))
        }
        editor.commit()
    }

    private fun parseBackup(bytes: ByteArray): JSONObject? {
        val plain = BackupCrypto.decrypt(BackupCrypto.SETTINGS_MAGIC, bytes) ?: return null
        val root = runCatching { JSONObject(plain.decodeToString()) }.getOrNull() ?: return null

        return root.takeIf {
            it.optString(KEY_BACKUP_TYPE) == BACKUP_TYPE &&
                    it.optInt(KEY_FORMAT_VERSION) in 1..FORMAT_VERSION
        }
    }

    private fun isExcluded(key: String, section: BackupSection): Boolean {
        return !section.includes(key) ||
                key in EXCLUDED_KEYS ||
                key.startsWith(LOAD_TIME_KEY_KEY) ||
                key.startsWith(PACKAGE_STRIKE_KEY_KEY)
    }

    private const val BACKUP_TYPE = "ple_settings"
    private const val FORMAT_VERSION = 1

    private const val KEY_BACKUP_TYPE = "backupType"
    private const val KEY_FORMAT_VERSION = "formatVersion"
    private const val KEY_APP_VERSION = "appVersion"
    private const val KEY_SECTION = "section"
    private const val KEY_PREFS = "prefs"
    private const val KEY_CUSTOM_ICONS = "customIcons"

    private val EXCLUDED_KEYS = setOf(
        APP_BLOCK_LIST,
        DOCK_DATABASE_ICON_COUNT,
        HIDE_APPS_FROM_APP_DRAWER,
        SEARCH_HIDDEN_APPS,
        DRAWER_TABS,
        DRAWER_FOLDERS,
        XPOSED_HOOK_CHECK,
        NO_DRAWER_FIRST_SCREEN,
        NO_DRAWER_AUTO_SCREENS
    )
}
