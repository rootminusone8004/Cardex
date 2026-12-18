package com.rootminusone8004.cardex.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [BusinessCard::class, DeletedCard::class], version = 2, exportSchema = true)
abstract class CardDatabase : RoomDatabase() {
    abstract fun cardDao(): CardDao

    companion object {
        fun create(context: Context): CardDatabase =
            Room.databaseBuilder(context, CardDatabase::class.java, "cardex.db")
                .addMigrations(MIGRATION_1_2)
                .build()

        /** Version 2 adds sync: a lasting id for every card, and a record of deleted cards. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `cards` ADD COLUMN `uid` TEXT NOT NULL DEFAULT ''")
                // A random UUID (version 4 layout) for each existing card.
                db.execSQL(
                    """UPDATE `cards` SET `uid` = lower(
                        hex(randomblob(4)) || '-' || hex(randomblob(2)) || '-4' ||
                        substr(hex(randomblob(2)), 2) || '-' ||
                        substr('89ab', 1 + (abs(random()) % 4), 1) || substr(hex(randomblob(2)), 2) || '-' ||
                        hex(randomblob(6)))"""
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_cards_uid` ON `cards` (`uid`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `deleted_cards` (`uid` TEXT NOT NULL, `deletedAt` INTEGER NOT NULL, PRIMARY KEY(`uid`))"
                )
            }
        }
    }
}
