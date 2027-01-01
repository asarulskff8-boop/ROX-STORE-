package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        UserEntity::class,
        DeveloperEntity::class,
        CategoryEntity::class,
        BannerEntity::class,
        AppEntity::class,
        ReviewEntity::class,
        ReportEntity::class,
        WishlistEntity::class,
        DownloadRecordEntity::class,
        NotificationEntity::class,
        UploadCheckpointEntity::class
    ],
    version = 1,
    exportSchema = false
)
@TypeConverters(StoreTypeConverters::class)
abstract class StoreDatabase : RoomDatabase() {
    abstract fun storeDao(): StoreDao

    companion object {
        @Volatile
        private var INSTANCE: StoreDatabase? = null

        fun getInstance(context: Context): StoreDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    StoreDatabase::class.java,
                    "store_3d.db"
                ).fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
