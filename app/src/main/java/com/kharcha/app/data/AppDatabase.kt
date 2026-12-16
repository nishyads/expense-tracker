package com.kharcha.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        AccountEntity::class, TxnEntity::class, PersonEntity::class, CategoryEntity::class,
        RuleEntity::class, EmiEntity::class, SettlementEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): AppDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "kharcha.db")
                .addMigrations(MIGRATION_1_2)
                .build()

        /** v2: accounts can be merged into another one; merchants can be ignored. */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE accounts ADD COLUMN mergedIntoId INTEGER")
                db.execSQL("ALTER TABLE rules ADD COLUMN ignore INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}
