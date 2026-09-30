package com.riyo.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * All notification data lives in this single on-device SQLite file (app-private storage,
 * encrypted at rest by Android's file-based encryption; excluded from backups in the manifest).
 */
@Database(
    entities = [NotificationEntity::class, RuleEntity::class, BehaviorEntity::class],
    version = 2,
    exportSchema = true,
)
abstract class RiyoDatabase : RoomDatabase() {
    abstract fun notifications(): NotificationDao
    abstract fun rules(): RuleDao
    abstract fun behavior(): BehaviorDao

    companion object {
        /**
         * v1 (0.1 MVP) → v2 (0.2): adds Event fields and shade-reaction fields.
         * Purely additive, so every stored notification, rule and learned preference survives.
         * Existing rows get eventVersion = 0 and are re-read by the event extractor on next start.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE notifications ADD COLUMN eventType TEXT")
                db.execSQL("ALTER TABLE notifications ADD COLUMN eventTitle TEXT")
                db.execSQL("ALTER TABLE notifications ADD COLUMN eventAmount REAL")
                db.execSQL("ALTER TABLE notifications ADD COLUMN eventDueAt INTEGER")
                db.execSQL("ALTER TABLE notifications ADD COLUMN eventCounterparty TEXT")
                db.execSQL("ALTER TABLE notifications ADD COLUMN eventAction TEXT")
                db.execSQL("ALTER TABLE notifications ADD COLUMN eventVersion INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE notifications ADD COLUMN shadeReaction INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE notifications ADD COLUMN reactedAt INTEGER")
            }
        }

        fun create(context: Context): RiyoDatabase =
            Room.databaseBuilder(context, RiyoDatabase::class.java, "riyo.db")
                .addMigrations(MIGRATION_1_2)
                // Upgrades must migrate (no silent data loss). Only a downgrade, which a
                // normal user can't do, falls back to recreating the database.
                .fallbackToDestructiveMigrationOnDowngrade()
                .build()
    }
}
