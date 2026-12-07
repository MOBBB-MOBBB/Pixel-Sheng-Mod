package com.drdisagree.pixellauncherenhanced.utils

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.drdisagree.pixellauncherenhanced.R
import com.drdisagree.pixellauncherenhanced.data.config.BackupSection
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Archive with more than plain preferences: the app drawer layout rides along, so the
 * [BackupSection.DRAWER] card can restore tabs, folders and hidden apps together with the
 * related preferences.
 */
object BundleBackup {

    fun defaultFileName(section: BackupSection): String {
        val label = when (section) {
            BackupSection.ALL -> "Full"
            else -> section.name.lowercase().replaceFirstChar { it.uppercase() }
        }

        return "PLE_" + label + "_" +
                SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) +
                ".plebackup"
    }

    suspend fun backup(
        context: Context,
        uri: Uri,
        section: BackupSection,
        includeHiddenApps: Boolean
    ) = withContext(Dispatchers.IO) {
        try {
            val archive = ByteArrayOutputStream()
            ZipOutputStream(archive).use { zip ->
                zip.putEntry(SETTINGS_ENTRY, SettingsBackup.backupBytes(section))
                zip.putEntry(DRAWER_ENTRY, DrawerLayoutBackup.backupBytes(includeHiddenApps))
            }

            val output = context.contentResolver.openOutputStream(uri, "wt")
                ?: throw BackupException(R.string.backup_failed)

            output.use { it.write(BackupCrypto.encrypt(BackupCrypto.FULL_MAGIC, archive.toByteArray())) }
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
            throw e
        }
    }

    suspend fun restore(
        context: Context,
        uri: Uri,
        section: BackupSection
    ) = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw BackupException(R.string.full_invalid_file)

        BackupCrypto.wrongTypeMessage(bytes, BackupCrypto.FULL_MAGIC)?.let {
            throw BackupException(it)
        }

        val archive = BackupCrypto.decrypt(BackupCrypto.FULL_MAGIC, bytes)
            ?: throw BackupException(R.string.full_invalid_file)

        val parts = HashMap<String, ByteArray>()
        runCatching {
            ZipInputStream(archive.inputStream()).use { zip ->
                generateSequence { zip.nextEntry }.forEach { entry -> parts[entry.name] = zip.readBytes() }
            }
        }

        val settings = parts[SETTINGS_ENTRY]
            ?: throw BackupException(R.string.full_invalid_file)

        SettingsBackup.restoreBytes(settings, section)
        parts[DRAWER_ENTRY]?.let { DrawerLayoutBackup.restoreBytes(it) }
    }

    private fun ZipOutputStream.putEntry(name: String, bytes: ByteArray) {
        putNextEntry(ZipEntry(name))
        write(bytes)
        closeEntry()
    }

    private const val SETTINGS_ENTRY = "settings.plebackup"
    private const val DRAWER_ENTRY = "drawer.plebackup"
}
