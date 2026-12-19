
package com.workineh.zippeek.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "archive")
data class ArchiveEntity(
    @PrimaryKey val uri: String,
    val name: String,
    val size: Long,
    val modified: Long,
    val location: String,
    val favorite: Boolean = false,
    val lastOpened: Long = 0,
    val lastExtracted: Long = 0,
)

@Entity(tableName = "folder")
data class FolderEntity(
    @PrimaryKey val uri: String,
    val name: String
)

@Dao
interface ArchiveDao {

    @Query("SELECT * FROM archive")
    fun all(): Flow<List<ArchiveEntity>>

    @Query("SELECT uri FROM archive")
    suspend fun allUris(): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(e: ArchiveEntity): Long

    @Query("""
        UPDATE archive
        SET name = :n, size = :s, modified = :m, location = :l
        WHERE uri = :u
    """)
    suspend fun meta(
        u: String,
        n: String,
        s: Long,
        m: Long,
        l: String
    )

    @Query("DELETE FROM archive WHERE uri = :uri")
    suspend fun delete(uri: String)

    @Query("UPDATE archive SET favorite = :f WHERE uri = :u")
    suspend fun favorite(u: String, f: Boolean)

    @Query("UPDATE archive SET lastOpened = :t WHERE uri = :u")
    suspend fun opened(u: String, t: Long)

    @Query("UPDATE archive SET lastExtracted = :t WHERE uri = :u")
    suspend fun extracted(u: String, t: Long)

    @Query("UPDATE archive SET lastOpened = 0, lastExtracted = 0")
    suspend fun clearHistory()
}

@Dao
interface FolderDao {

    @Query("SELECT * FROM folder")
    fun all(): Flow<List<FolderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun add(f: FolderEntity)

    @Delete
    suspend fun remove(f: FolderEntity)
}

@Database(
    entities = [ArchiveEntity::class, FolderEntity::class],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun archives(): ArchiveDao

    abstract fun folders(): FolderDao
}
