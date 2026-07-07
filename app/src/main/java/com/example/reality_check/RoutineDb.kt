package com.example.reality_check

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import kotlinx.coroutines.flow.Flow

enum class DayType { WEEKDAY, WEEKEND }

@Entity
data class AppLimit(
    @PrimaryKey val packageName: String,
    val appName: String,
    val dailyLimitMinutes: Int,
    val customMessage: String? = null,
)

@Entity
data class RoutineTask(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val dayType: DayType,
    val time: String, // "07:30" (24 jam)
    val title: String,
    val subtitle: String? = null,
    val isCompleted: Boolean = false,
    val customMessage: String? = null,
)

@Dao
interface RoutineDao {
    @Query("SELECT * FROM RoutineTask WHERE dayType = :dayType ORDER BY time")
    fun tasksFor(dayType: DayType): Flow<List<RoutineTask>>

    @Query("SELECT * FROM RoutineTask WHERE id = :id")
    suspend fun byId(id: Int): RoutineTask?

    @Query("SELECT * FROM RoutineTask")
    suspend fun allTasks(): List<RoutineTask>

    @Insert
    suspend fun insert(task: RoutineTask): Long

    @Update
    suspend fun update(task: RoutineTask)

    @Delete
    suspend fun delete(task: RoutineTask)

    @Query("UPDATE RoutineTask SET isCompleted = 0")
    suspend fun resetAllCompleted()
}

@Dao
interface LimitDao {
    @Query("SELECT * FROM AppLimit ORDER BY appName")
    fun allFlow(): Flow<List<AppLimit>>

    @Query("SELECT * FROM AppLimit")
    suspend fun all(): List<AppLimit>

    @androidx.room.Upsert
    suspend fun upsert(limit: AppLimit)

    @Delete
    suspend fun delete(limit: AppLimit)
}

// ponytail: exportSchema=false, migrasi ditulis manual; aktifkan Room Gradle plugin kalau schema makin sering berubah
@Database(entities = [RoutineTask::class, AppLimit::class], version = 2, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun routineDao(): RoutineDao
    abstract fun limitDao(): LimitDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    "CREATE TABLE IF NOT EXISTS `AppLimit` (" +
                        "`packageName` TEXT NOT NULL, `appName` TEXT NOT NULL, " +
                        "`dailyLimitMinutes` INTEGER NOT NULL, `customMessage` TEXT, " +
                        "PRIMARY KEY(`packageName`))"
                )
            }
        }

        @Volatile private var instance: AppDb? = null

        fun get(context: Context): AppDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext, AppDb::class.java, "reality_check.db"
            ).addMigrations(MIGRATION_1_2).build().also { instance = it }
        }
    }
}
