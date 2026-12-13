package com.btsoftware.launcher.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import kotlinx.coroutines.flow.Flow

// ---------------------------------------------------------------------------
// Entities — lightweight persistence for grid coordinates, folders, hidden
// apps, custom labels, sidebar ordering and placed widgets.
// ---------------------------------------------------------------------------

/** Grid placement + label override + hidden flag for one installed app. */
@Entity(tableName = "app_layout")
data class AppLayoutEntity(
    @PrimaryKey val packageName: String,
    val activityName: String = "",
    val page: Int = 0,
    val row: Int = -1,
    val col: Int = -1,
    val labelOverride: String? = null,
    val hidden: Boolean = false,
    val folderId: Long? = null,
    val sortOrder: Int = 0
)

/** A translucent glass folder. */
@Entity(tableName = "folders")
data class FolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val page: Int = 0,
    val row: Int = -1,
    val col: Int = -1
)

/** A pinned middle-slot Edge Sidebar app. */
@Entity(tableName = "sidebar_apps")
data class SidebarAppEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val packageName: String,
    val slotIndex: Int
)

/** A built-in native widget placed on the home canvas. */
@Entity(tableName = "native_widgets")
data class NativeWidgetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val page: Int,
    val row: Int,
    val col: Int,
    val spanCols: Int,
    val spanRows: Int
)

/** A standard AppWidget placed on the home canvas. */
@Entity(tableName = "system_widgets")
data class SystemWidgetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val appWidgetId: Int,
    val page: Int,
    val row: Int,
    val col: Int,
    val spanCols: Int,
    val spanRows: Int,
    val label: String
)

// ---------------------------------------------------------------------------
// DAOs
// ---------------------------------------------------------------------------

@Dao
interface AppLayoutDao {
    @Query("SELECT * FROM app_layout")
    fun observeAll(): Flow<List<AppLayoutEntity>>

    @Query("SELECT * FROM app_layout")
    suspend fun getAll(): List<AppLayoutEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AppLayoutEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<AppLayoutEntity>)

    @Query("DELETE FROM app_layout WHERE packageName = :pkg")
    suspend fun delete(pkg: String)

    @Query("DELETE FROM app_layout WHERE hidden = 1 AND packageName NOT IN (:packages)")
    suspend fun pruneHiddenNotIn(packages: List<String>)

    @Query("UPDATE app_layout SET page = :page, row = :row, col = :col WHERE packageName = :pkg")
    suspend fun moveTo(pkg: String, page: Int, row: Int, col: Int)

    @Query("UPDATE app_layout SET folderId = :folderId WHERE packageName IN (:packages)")
    suspend fun assignToFolder(packages: List<String>, folderId: Long?)

    @Query("UPDATE app_layout SET hidden = :hidden WHERE packageName = :pkg")
    suspend fun setHidden(pkg: String, hidden: Boolean)

    @Query("UPDATE app_layout SET labelOverride = :label WHERE packageName = :pkg")
    suspend fun setLabel(pkg: String, label: String?)

    @Query("UPDATE app_layout SET sortOrder = :sort WHERE packageName = :pkg")
    suspend fun setSort(pkg: String, sort: Int)

    @Query("UPDATE app_layout SET page = :page, row = :row, col = :col, folderId = NULL WHERE packageName = :pkg")
    suspend fun placeOnHome(pkg: String, page: Int, row: Int, col: Int)
}

@Dao
interface FolderDao {
    @Query("SELECT * FROM folders")
    fun observeAll(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders")
    suspend fun getAll(): List<FolderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(folder: FolderEntity): Long

    @Query("DELETE FROM folders WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE folders SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("UPDATE folders SET page = :page, row = :row, col = :col WHERE id = :id")
    suspend fun moveTo(id: Long, page: Int, row: Int, col: Int)
}

@Dao
interface SidebarAppDao {
    @Query("SELECT * FROM sidebar_apps ORDER BY slotIndex ASC")
    fun observeAll(): Flow<List<SidebarAppEntity>>

    @Query("SELECT * FROM sidebar_apps ORDER BY slotIndex ASC")
    suspend fun getAll(): List<SidebarAppEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<SidebarAppEntity>)

    @Query("DELETE FROM sidebar_apps")
    suspend fun clear()

    @Query("DELETE FROM sidebar_apps WHERE packageName = :pkg")
    suspend fun remove(pkg: String)
}

@Dao
interface NativeWidgetDao {
    @Query("SELECT * FROM native_widgets")
    fun observeAll(): Flow<List<NativeWidgetEntity>>

    @Query("SELECT * FROM native_widgets")
    suspend fun getAll(): List<NativeWidgetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: NativeWidgetEntity): Long

    @Query("DELETE FROM native_widgets WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface SystemWidgetDao {
    @Query("SELECT * FROM system_widgets")
    fun observeAll(): Flow<List<SystemWidgetEntity>>

    @Query("SELECT * FROM system_widgets")
    suspend fun getAll(): List<SystemWidgetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SystemWidgetEntity): Long

    @Query("DELETE FROM system_widgets WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM system_widgets WHERE appWidgetId = :appWidgetId")
    suspend fun deleteByAppWidgetId(appWidgetId: Int)
}

// ---------------------------------------------------------------------------
// Database
// ---------------------------------------------------------------------------

class Converters {
    @TypeConverter
    fun fromStringSet(value: Set<String>): String = value.joinToString("|")

    @TypeConverter
    fun toStringSet(value: String): Set<String> =
        if (value.isEmpty()) emptySet() else value.split("|").toSet()
}

@Database(
    entities = [
        AppLayoutEntity::class,
        FolderEntity::class,
        SidebarAppEntity::class,
        NativeWidgetEntity::class,
        SystemWidgetEntity::class
    ],
    version = 1,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class BTLauncherDatabase : RoomDatabase() {
    abstract fun appLayoutDao(): AppLayoutDao
    abstract fun folderDao(): FolderDao
    abstract fun sidebarAppDao(): SidebarAppDao
    abstract fun nativeWidgetDao(): NativeWidgetDao
    abstract fun systemWidgetDao(): SystemWidgetDao

    companion object {
        @Volatile
        private var instance: BTLauncherDatabase? = null

        fun get(context: Context): BTLauncherDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    BTLauncherDatabase::class.java,
                    "bt_launcher.db"
                )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
    }
}
