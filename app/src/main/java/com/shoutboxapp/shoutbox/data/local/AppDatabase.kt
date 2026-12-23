package com.shoutboxapp.shoutbox.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * The app's single local database. The file keeps its old name, "notification_database".
 *
 * Version 4 (M3c, protocol v2) replaces the v1 tables with `messages`. Old v1 messages are dropped:
 * they have no server id and can't be mixed with v2 ones. The display name (`name_table`) went
 * away with the phone login.
 */
@Database(entities = [MessageEntity::class], version = 4, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun messageDao(): MessageDao

    companion object {
        const val FILE_NAME = "notification_database"

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE notification_table ADD COLUMN distance REAL NOT NULL DEFAULT 0.0")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS name_table (id INTEGER NOT NULL, name TEXT NOT NULL, PRIMARY KEY(id))")
            }
        }

        // The CREATE statements must match exactly what Room generates for MessageEntity,
        // or Room refuses to open the database after migrating.
        internal val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS notification_table")
                db.execSQL("DROP TABLE IF EXISTS name_table")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `messages` (`messageId` TEXT NOT NULL, `channelId` TEXT NOT NULL, " +
                        "`senderId` TEXT NOT NULL, `senderUsername` TEXT NOT NULL, `text` TEXT NOT NULL, " +
                        "`replyOf` TEXT, `timestamp` INTEGER NOT NULL, PRIMARY KEY(`messageId`))",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_messages_channelId_timestamp` ON `messages` (`channelId`, `timestamp`)",
                )
            }
        }

        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, FILE_NAME)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build()
    }
}
