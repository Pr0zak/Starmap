package com.starmap.app.backup

import android.app.backup.BackupAgent
import android.app.backup.BackupDataInput
import android.app.backup.BackupDataOutput
import android.os.ParcelFileDescriptor
import android.util.Log
import com.starmap.app.settings.NotificationSettingsRepository
import kotlinx.coroutines.runBlocking

/**
 * Android's normal file backup, plus one step after a restore: drop what the settings file
 * remembers about the old phone. Which files are saved is decided by the backup rules XML.
 */
class StarmapBackupAgent : BackupAgent() {
    // Key/value backup is not used; the manifest sets fullBackupOnly.
    override fun onBackup(old: ParcelFileDescriptor?, data: BackupDataOutput?, new: ParcelFileDescriptor?) = Unit
    override fun onRestore(data: BackupDataInput?, appVersionCode: Int, new: ParcelFileDescriptor?) = Unit

    override fun onRestoreFinished() {
        try {
            runBlocking { NotificationSettingsRepository(applicationContext ?: this@StarmapBackupAgent).forgetOldPhone() }
        } catch (e: Exception) {
            // The settings themselves are restored, so this is not worth failing over.
            Log.w("Starmap", "Could not clear the old phone's state after a restore", e)
        }
    }
}
