package com.xunji.wear.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        CachedPlanEntity::class,
        WorkoutSessionEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class XunjiDatabase : RoomDatabase() {
    abstract fun cachedPlanDao(): CachedPlanDao
    abstract fun workoutSessionDao(): WorkoutSessionDao

    companion object {
        fun build(context: Context): XunjiDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                XunjiDatabase::class.java,
                "xunji_wear.db"
            ).build()
    }
}
