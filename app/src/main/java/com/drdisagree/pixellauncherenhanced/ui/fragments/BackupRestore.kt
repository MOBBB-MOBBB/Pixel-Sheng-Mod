package com.drdisagree.pixellauncherenhanced.ui.fragments

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.lifecycle.lifecycleScope
import com.drdisagree.pixellauncherenhanced.R
import com.drdisagree.pixellauncherenhanced.data.config.BackupSection
import com.drdisagree.pixellauncherenhanced.ui.base.ControlledPreferenceFragmentCompat
import com.drdisagree.pixellauncherenhanced.ui.preferences.BackupCardPreference
import com.drdisagree.pixellauncherenhanced.utils.BackupCrypto
import com.drdisagree.pixellauncherenhanced.utils.BackupException
import com.drdisagree.pixellauncherenhanced.utils.BundleBackup
import com.drdisagree.pixellauncherenhanced.utils.ExpressiveDialog
import com.drdisagree.pixellauncherenhanced.utils.LauncherUtils.restartLauncher
import com.drdisagree.pixellauncherenhanced.utils.Messages
import com.drdisagree.pixellauncherenhanced.utils.SettingsBackup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BackupRestore : ControlledPreferenceFragmentCompat() {

    private var includeHiddenApps = true
    private var fullIncludeHiddenApps = true

    // Sheng tweaks

    private val backupSheng: ActivityResultLauncher<String> =
        settingsBackupLauncher(BackupSection.SHENG, R.string.sheng_backup_success)

    private val restoreSheng: ActivityResultLauncher<Array<String>> =
        settingsRestoreLauncher(BackupSection.SHENG, R.string.settings_restore_success)

    // Icons

    private val backupIcons: ActivityResultLauncher<String> =
        settingsBackupLauncher(BackupSection.ICONS, R.string.icons_backup_success)

    private val restoreIcons: ActivityResultLauncher<Array<String>> =
        settingsRestoreLauncher(BackupSection.ICONS, R.string.settings_restore_success)

    // Folders

    private val backupFolders: ActivityResultLauncher<String> =
        settingsBackupLauncher(BackupSection.FOLDERS, R.string.folders_backup_success)

    private val restoreFolders: ActivityResultLauncher<Array<String>> =
        settingsRestoreLauncher(BackupSection.FOLDERS, R.string.settings_restore_success)

    // Recents

    private val backupRecents: ActivityResultLauncher<String> =
        settingsBackupLauncher(BackupSection.RECENTS, R.string.recents_backup_success)

    private val restoreRecents: ActivityResultLauncher<Array<String>> =
        settingsRestoreLauncher(BackupSection.RECENTS, R.string.settings_restore_success)

    // App drawer, together with the drawer layout

    private val backupDrawer: ActivityResultLauncher<String> =
        bundleBackupLauncher(BackupSection.DRAWER, R.string.drawer_backup_success) { includeHiddenApps }

    private val restoreDrawer: ActivityResultLauncher<Array<String>> =
        bundleRestoreLauncher(
            BackupSection.DRAWER,
            R.string.restore_drawer_layout_title,
            R.string.restore_drawer_layout_confirm_desc,
            R.string.drawer_layout_restore_success
        )

    // Everything

    private val backupFull: ActivityResultLauncher<String> =
        bundleBackupLauncher(BackupSection.ALL, R.string.full_backup_success) { fullIncludeHiddenApps }

    private val restoreFull: ActivityResultLauncher<Array<String>> =
        bundleRestoreLauncher(
            BackupSection.ALL,
            R.string.restore_full_title,
            R.string.restore_full_confirm_desc,
            R.string.full_restore_success
        )

    override val title: String
        get() = getString(R.string.fragment_backup_title)

    override val backButtonEnabled: Boolean
        get() = true

    override val layoutResource: Int
        get() = R.xml.backup_restore

    override val hasMenu: Boolean
        get() = false

    override val themeResource: Int
        get() = R.style.PrefsThemeCollapsingToolbar

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        super.onCreatePreferences(savedInstanceState, rootKey)

        bind(CARD_SHENG, R.string.backup_card_sheng_desc, { backupSheng.launch(SettingsBackup.defaultFileName(BackupSection.SHENG)) }) {
            restoreSheng.launch(BACKUP_MIME_TYPES)
        }

        bind(CARD_ICONS, R.string.backup_card_icons_desc, { backupIcons.launch(SettingsBackup.defaultFileName(BackupSection.ICONS)) }) {
            restoreIcons.launch(BACKUP_MIME_TYPES)
        }

        bind(CARD_FOLDERS, R.string.backup_card_folders_desc, { backupFolders.launch(SettingsBackup.defaultFileName(BackupSection.FOLDERS)) }) {
            restoreFolders.launch(BACKUP_MIME_TYPES)
        }

        bind(CARD_RECENTS, R.string.backup_card_recents_desc, { backupRecents.launch(SettingsBackup.defaultFileName(BackupSection.RECENTS)) }) {
            restoreRecents.launch(BACKUP_MIME_TYPES)
        }

        bind(CARD_DRAWER, R.string.backup_card_drawer_desc, { chooseHiddenAppsOption(false) }) {
            restoreDrawer.launch(BACKUP_MIME_TYPES)
        }

        bind(CARD_FULL, R.string.backup_card_full_desc, { chooseHiddenAppsOption(true) }) {
            restoreFull.launch(BACKUP_MIME_TYPES)
        }
    }

    private fun bind(
        key: String,
        @StringRes summaryRes: Int,
        onBackup: () -> Unit,
        onRestore: () -> Unit
    ) {
        findPreference<BackupCardPreference>(key)?.apply {
            summary = getString(summaryRes)
            this.onBackup = onBackup
            this.onRestore = onRestore
        }
    }

    private fun chooseHiddenAppsOption(full: Boolean) {
        var checked = if (full) fullIncludeHiddenApps else includeHiddenApps
        val context = requireContext()

        ExpressiveDialog.show(
            context = context,
            icon = R.drawable.ic_upload,
            title = getString(if (full) R.string.backup_full_title else R.string.backup_drawer_layout_title),
            content = ExpressiveDialog.toggleRow(
                context,
                getString(R.string.backup_drawer_layout_include_hidden_apps),
                checked
            ) { checked = it },
            positive = ExpressiveDialog.Action(getString(R.string.backup_button)) {
                if (full) {
                    fullIncludeHiddenApps = checked
                    backupFull.launch(BundleBackup.defaultFileName(BackupSection.ALL))
                } else {
                    includeHiddenApps = checked
                    backupDrawer.launch(BundleBackup.defaultFileName(BackupSection.DRAWER))
                }
            },
            negative = ExpressiveDialog.Action(getString(android.R.string.cancel))
        )
    }

    private fun settingsBackupLauncher(
        section: BackupSection,
        @StringRes successRes: Int
    ): ActivityResultLauncher<String> {
        return registerForActivityResult(ActivityResultContracts.CreateDocument(MIME_TYPE)) { uri: Uri? ->
            if (uri == null) return@registerForActivityResult

            runBackupTask(successRes) { SettingsBackup.backup(it, uri, section) }
        }
    }

    private fun settingsRestoreLauncher(
        section: BackupSection,
        @StringRes successRes: Int
    ): ActivityResultLauncher<Array<String>> {
        return registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri == null) return@registerForActivityResult

            verifySettingsBackup(uri, section) {
                val description = if (section == BackupSection.ALL) {
                    getString(R.string.restore_settings_confirm_desc)
                } else {
                    getString(R.string.restore_section_confirm_desc, getString(section.titleRes))
                }

                ExpressiveDialog.show(
                    context = requireContext(),
                    icon = R.drawable.ic_download,
                    title = getString(R.string.restore_settings_title),
                    message = description,
                    positive = ExpressiveDialog.Action(getString(R.string.restore_action)) {
                        runBackupTask(successRes, onSuccess = ::restartLauncherAfterRestore) {
                            SettingsBackup.restore(it, uri, section)
                        }
                    },
                    negative = ExpressiveDialog.Action(getString(android.R.string.cancel))
                )
            }
        }
    }

    private fun bundleBackupLauncher(
        section: BackupSection,
        @StringRes successRes: Int,
        includeHidden: () -> Boolean
    ): ActivityResultLauncher<String> {
        return registerForActivityResult(ActivityResultContracts.CreateDocument(MIME_TYPE)) { uri: Uri? ->
            if (uri == null) return@registerForActivityResult

            val hidden = includeHidden()
            runBackupTask(successRes) { BundleBackup.backup(it, uri, section, hidden) }
        }
    }

    private fun bundleRestoreLauncher(
        section: BackupSection,
        @StringRes titleRes: Int,
        @StringRes messageRes: Int,
        @StringRes successRes: Int
    ): ActivityResultLauncher<Array<String>> {
        return registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri == null) return@registerForActivityResult

            verifyBackup(uri, BackupCrypto.FULL_MAGIC, R.string.full_invalid_file) {
                ExpressiveDialog.show(
                    context = requireContext(),
                    icon = R.drawable.ic_download,
                    title = getString(titleRes),
                    message = getString(messageRes),
                    positive = ExpressiveDialog.Action(getString(R.string.restore_action)) {
                        runBackupTask(successRes, onSuccess = ::restartLauncherAfterRestore) {
                            BundleBackup.restore(it, uri, section)
                        }
                    },
                    negative = ExpressiveDialog.Action(getString(android.R.string.cancel))
                )
            }
        }
    }

    private fun restartLauncherAfterRestore(context: Context) {
        context.restartLauncher()
        activity?.recreate()
    }

    private fun verifyBackup(uri: Uri, magic: ByteArray, @StringRes invalidRes: Int, onValid: () -> Unit) {
        val context = requireContext().applicationContext

        lifecycleScope.launch {
            val header = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        val buffer = ByteArray(BACKUP_HEADER_SIZE)
                        var read = 0
                        while (read < buffer.size) {
                            val count = input.read(buffer, read, buffer.size - read)
                            if (count < 0) break
                            read += count
                        }
                        buffer.copyOf(read)
                    }
                }.getOrNull()
            }

            val error = when {
                header == null -> invalidRes
                else -> BackupCrypto.wrongTypeMessage(header, magic)
                    ?: invalidRes.takeUnless { BackupCrypto.hasMagic(magic, header) }
            }

            if (error == null) {
                onValid()
            } else {
                Messages.show(activity ?: context, context.getString(error), long = true)
            }
        }
    }

    /**
     * Settings backups are small, so the whole file is read up front: that way a backup created
     * for a different section, or a bundle that belongs to another card, is refused before the
     * user is asked to confirm anything.
     */
    private fun verifySettingsBackup(uri: Uri, section: BackupSection, onValid: () -> Unit) {
        val context = requireContext().applicationContext

        lifecycleScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            }

            val message = when {
                bytes == null -> context.getString(R.string.settings_invalid_file)
                else -> BackupCrypto.wrongTypeMessage(bytes, BackupCrypto.SETTINGS_MAGIC)?.let {
                    context.getString(it)
                } ?: run {
                    val source = SettingsBackup.sectionOfBackup(bytes)

                    when {
                        source == null -> context.getString(R.string.settings_invalid_file)
                        !section.accepts(source) -> context.getString(
                            R.string.backup_section_mismatch,
                            context.getString(source.titleRes),
                            context.getString(section.titleRes)
                        )

                        else -> null
                    }
                }
            }

            if (message == null) {
                onValid()
            } else {
                Messages.show(activity ?: context, message, long = true)
            }
        }
    }

    private fun runBackupTask(
        @StringRes successRes: Int,
        onSuccess: (Context) -> Unit = {},
        task: suspend (Context) -> Unit
    ) {
        val context = requireContext().applicationContext

        lifecycleScope.launch {
            val message = try {
                task(context)
                onSuccess(context)
                context.getString(successRes)
            } catch (e: BackupException) {
                context.getString(e.messageRes, *e.formatArgs)
            } catch (e: Exception) {
                context.getString(R.string.backup_failed)
            }

            Messages.show(activity ?: context, message, long = true)
        }
    }

    companion object {
        private const val MIME_TYPE = "application/octet-stream"
        private val BACKUP_MIME_TYPES = arrayOf(MIME_TYPE, "*/*")
        private const val BACKUP_HEADER_SIZE = 16
        private const val CARD_SHENG = "xposed_backupcard_sheng"
        private const val CARD_ICONS = "xposed_backupcard_icons"
        private const val CARD_DRAWER = "xposed_backupcard_drawer"
        private const val CARD_FOLDERS = "xposed_backupcard_folders"
        private const val CARD_RECENTS = "xposed_backupcard_recents"
        private const val CARD_FULL = "xposed_backupcard_full"
    }
}
