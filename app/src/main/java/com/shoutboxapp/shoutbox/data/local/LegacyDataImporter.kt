package com.shoutboxapp.shoutbox.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "LegacyDataImporter"
private const val OLD_NAME_DB = "name_database"
private const val OLD_UNUSED_DB = "app_database"

/**
 * One-time copy of data from the database files used by app versions up to 1.8.
 * Older versions stored the user's name in a separate "name_database" file. This copies the
 * name into [AppDatabase] and deletes the old files. It's safe to call repeatedly.
 */
@Singleton
class LegacyDataImporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val nameDao: NameDao,
) {
    private val mutex = Mutex()
    private var done = false

    suspend fun importIfNeeded() = mutex.withLock {
        if (done) return@withLock
        withContext(Dispatchers.IO) {
            val oldNameDb = context.getDatabasePath(OLD_NAME_DB)
            if (oldNameDb.exists()) {
                try {
                    val oldName = readOldName(oldNameDb.path)
                    if (!oldName.isNullOrEmpty() && nameDao.getName() == null) {
                        nameDao.insertName(NameEntity(name = oldName))
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Could not read old name database", e)
                }
                context.deleteDatabase(OLD_NAME_DB)
            }
            context.deleteDatabase(OLD_UNUSED_DB)
        }
        done = true
    }

    private fun readOldName(path: String): String? =
        SQLiteDatabase.openDatabase(path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery("SELECT name FROM name_table LIMIT 1", null).use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }
}
