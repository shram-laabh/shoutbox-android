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
 *
 * Version 5 (M4d, zones and channels) adds `zones` and `channels`. Messages of the old "nearby"
 * channel are dropped: they belong to no zone.
 *
 * Version 6 (M6a, personal block) adds `blocked_users`.
 *
 * Version 7 (M6c, moderation) adds `channels.mutedUntil` / `removedFromChannel` and `messages.event` / `eventUntil`.
 *
 * Version 8 (M5, replies) adds the reply quote to `messages`: `replyToSenderId`, `replyToSenderUsername`, `replyToText`.
 */
@Database(
    entities = [MessageEntity::class, ZoneEntity::class, ChannelEntity::class, BlockedUserEntity::class],
    version = 8,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun messageDao(): MessageDao

    abstract fun channelDao(): ChannelDao

    abstract fun blockedUserDao(): BlockedUserDao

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

        // Same rule as above: these must match what Room generates for ZoneEntity and ChannelEntity
        // (Booleans are INTEGER, nullable columns have no NOT NULL, and no DEFAULT values).
        internal val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DELETE FROM messages WHERE channelId = 'nearby'")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `zones` (`zoneId` TEXT NOT NULL, `kind` TEXT NOT NULL, `name` TEXT, " +
                        "`lastSeenAt` INTEGER NOT NULL, PRIMARY KEY(`zoneId`))",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `channels` (`channelId` TEXT NOT NULL, `zoneId` TEXT NOT NULL, " +
                        "`kind` TEXT NOT NULL, `name` TEXT, `memberCount` INTEGER NOT NULL, `joined` INTEGER NOT NULL, " +
                        "`isCreator` INTEGER NOT NULL, `creatorUsername` TEXT, `creatorPromoted` INTEGER NOT NULL, " +
                        "`notifications` INTEGER NOT NULL, `createdAt` INTEGER, `lastMessageAt` INTEGER, " +
                        "`removed` TEXT, PRIMARY KEY(`channelId`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_channels_zoneId` ON `channels` (`zoneId`)")
            }
        }

        // Must match what Room generates for BlockedUserEntity.
        internal val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `blocked_users` (`userId` TEXT NOT NULL, `username` TEXT NOT NULL, " +
                        "`blockedAt` INTEGER NOT NULL, PRIMARY KEY(`userId`))",
                )
            }
        }

        // New columns only, so stored channels and messages stay. Must match what Room generates (removedFromChannel
        // declares its default with @ColumnInfo, so Room expects the same DEFAULT 0 here).
        internal val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `channels` ADD COLUMN `mutedUntil` INTEGER")
                db.execSQL("ALTER TABLE `channels` ADD COLUMN `removedFromChannel` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `messages` ADD COLUMN `event` TEXT")
                db.execSQL("ALTER TABLE `messages` ADD COLUMN `eventUntil` INTEGER")
            }
        }

        internal val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `messages` ADD COLUMN `replyToSenderId` TEXT")
                db.execSQL("ALTER TABLE `messages` ADD COLUMN `replyToSenderUsername` TEXT")
                db.execSQL("ALTER TABLE `messages` ADD COLUMN `replyToText` TEXT")
            }
        }

        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, FILE_NAME)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
                .build()
    }
}
