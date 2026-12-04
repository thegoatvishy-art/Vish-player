package com.example.data.local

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
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "playback_history")
data class PlaybackHistoryEntity(
    @PrimaryKey val uri: String,
    val title: String,
    val durationMs: Long = 0L,
    val lastPositionMs: Long = 0L,
    val sizeBytes: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val isOnline: Boolean = false,
    val selectedAudioLanguage: String? = null,
    val selectedAudioId: String? = null,
    val lastPlayedAtMs: Long = System.currentTimeMillis(),
    val mediaType: String = TYPE_VIDEO,
    val artist: String = "",
    val artworkUri: String? = null
) {
    companion object {
        const val TYPE_VIDEO = "VIDEO"
        const val TYPE_AUDIO = "AUDIO"
        const val TYPE_STREAM = "STREAM"
    }
}

@Entity(tableName = "saf_folders")
data class SafFolderEntity(
    @PrimaryKey val treeUri: String,
    val displayName: String,
    val addedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "saved_streams")
data class SavedStreamEntity(
    @PrimaryKey val url: String,
    val title: String,
    val protocol: String,
    val lastPlayedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "favourite_tracks")
data class FavouriteTrackEntity(
    @PrimaryKey val uri: String,
    val addedAtMs: Long = System.currentTimeMillis()
)

@Dao
interface PlaybackHistoryDao {
    @Query("SELECT * FROM playback_history ORDER BY lastPlayedAtMs DESC LIMIT 100")
    fun observeRecentHistory(): Flow<List<PlaybackHistoryEntity>>

    @Query("SELECT * FROM playback_history")
    fun observeAllHistory(): Flow<List<PlaybackHistoryEntity>>

    @Query("SELECT * FROM playback_history WHERE uri = :uri LIMIT 1")
    suspend fun getByUri(uri: String): PlaybackHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: PlaybackHistoryEntity)

    @Query("DELETE FROM playback_history WHERE uri = :uri")
    suspend fun deleteByUri(uri: String)

    @Query("DELETE FROM playback_history")
    suspend fun clearAll()
}

@Dao
interface SafFolderDao {
    @Query("SELECT * FROM saf_folders ORDER BY displayName ASC")
    fun observeFolders(): Flow<List<SafFolderEntity>>

    @Query("SELECT * FROM saf_folders ORDER BY displayName ASC")
    suspend fun getFolders(): List<SafFolderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(folder: SafFolderEntity)

    @Query("DELETE FROM saf_folders WHERE treeUri = :treeUri")
    suspend fun deleteByUri(treeUri: String)
}

@Dao
interface SavedStreamDao {
    @Query("SELECT * FROM saved_streams ORDER BY lastPlayedAtMs DESC")
    fun observeStreams(): Flow<List<SavedStreamEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(stream: SavedStreamEntity)

    @Query("DELETE FROM saved_streams WHERE url = :url")
    suspend fun deleteByUrl(url: String)

    @Query("DELETE FROM saved_streams")
    suspend fun clearAll()
}

@Dao
interface FavouriteTrackDao {
    @Query("SELECT uri FROM favourite_tracks ORDER BY addedAtMs DESC")
    fun observeFavouriteUris(): Flow<List<String>>

    @Query("SELECT EXISTS(SELECT 1 FROM favourite_tracks WHERE uri = :uri)")
    suspend fun isFavourite(uri: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: FavouriteTrackEntity)

    @Query("DELETE FROM favourite_tracks WHERE uri = :uri")
    suspend fun deleteByUri(uri: String)
}

@Database(
    entities = [
        PlaybackHistoryEntity::class,
        SafFolderEntity::class,
        SavedStreamEntity::class,
        FavouriteTrackEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class VishDatabase : RoomDatabase() {
    abstract fun playbackHistoryDao(): PlaybackHistoryDao
    abstract fun safFolderDao(): SafFolderDao
    abstract fun savedStreamDao(): SavedStreamDao
    abstract fun favouriteTrackDao(): FavouriteTrackDao

    companion object {
        @Volatile
        private var INSTANCE: VishDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE playback_history ADD COLUMN mediaType TEXT NOT NULL DEFAULT 'VIDEO'")
                db.execSQL("ALTER TABLE playback_history ADD COLUMN artist TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE playback_history ADD COLUMN artworkUri TEXT")
                db.execSQL(
                    "UPDATE playback_history SET mediaType = 'STREAM' WHERE isOnline = 1"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS saved_streams (
                        url TEXT NOT NULL PRIMARY KEY,
                        title TEXT NOT NULL,
                        protocol TEXT NOT NULL,
                        lastPlayedAtMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS favourite_tracks (
                        uri TEXT NOT NULL PRIMARY KEY,
                        addedAtMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): VishDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    VishDatabase::class.java,
                    "vish_player.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
