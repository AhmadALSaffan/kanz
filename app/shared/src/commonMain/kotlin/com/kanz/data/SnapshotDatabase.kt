package com.kanz.data

import androidx.room.*

/** One row per screen's data. [payload] is encrypted before it gets here. */
@Entity(tableName = "snapshots")
class SnapshotEntity(@PrimaryKey val name: String, val payload: ByteArray, val savedAt: Long)

@Dao
interface SnapshotDao {
    @Query("SELECT * FROM snapshots WHERE name = :name") suspend fun find(name: String): SnapshotEntity?
    @Upsert suspend fun save(row: SnapshotEntity)
    @Query("DELETE FROM snapshots") suspend fun clear()
}

@Database(entities = [SnapshotEntity::class], version = 1)
@ConstructedBy(SnapshotDatabaseConstructor::class)
abstract class SnapshotDatabase : RoomDatabase() { abstract fun snapshots(): SnapshotDao }

@Suppress("KotlinNoActualForExpect")
expect object SnapshotDatabaseConstructor : RoomDatabaseConstructor<SnapshotDatabase> { override fun initialize(): SnapshotDatabase }
