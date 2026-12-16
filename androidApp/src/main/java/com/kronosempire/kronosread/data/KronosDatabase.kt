package com.kronosempire.kronosread.data

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "documents")
data class DocumentEntity(@PrimaryKey val id: String, val title: String, val localPath: String, val importedAt: Long, @ColumnInfo(defaultValue = "0") val isFavorite: Boolean = false, @ColumnInfo(defaultValue = "''") val collectionName: String = "", @ColumnInfo(defaultValue = "'Pendiente'") val readingStatus: String = "Pendiente", @ColumnInfo(defaultValue = "0") val lastOpenedAt: Long = 0L, @ColumnInfo(defaultValue = "''") val author: String = "")

@Entity(tableName = "reading_progress")
data class ReadingProgressEntity(@PrimaryKey val documentId: String, val position: Int, val updatedAt: Long)

@Entity(tableName = "bookmarks")
data class BookmarkEntity(@PrimaryKey val id: String, val documentId: String, val position: Int, val label: String, val createdAt: Long)

@Dao
interface KronosReadDao {
    @Query("SELECT * FROM documents ORDER BY importedAt DESC")
    fun observeDocuments(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents ORDER BY importedAt DESC")
    suspend fun getAllDocuments(): List<DocumentEntity>

    @Query("SELECT * FROM reading_progress")
    suspend fun getAllProgress(): List<ReadingProgressEntity>

    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    suspend fun getAllBookmarks(): List<BookmarkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDocument(document: DocumentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDocuments(documents: List<DocumentEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProgressItems(progress: List<ReadingProgressEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmarks(bookmarks: List<BookmarkEntity>)

    @Transaction
    suspend fun restoreBackup(documents: List<DocumentEntity>, progress: List<ReadingProgressEntity>, bookmarks: List<BookmarkEntity>) {
        insertDocuments(documents)
        insertProgressItems(progress)
        insertBookmarks(bookmarks)
    }

    @Update
    suspend fun updateDocument(document: DocumentEntity)

    @Query("DELETE FROM documents WHERE id = :documentId")
    suspend fun deleteDocument(documentId: String)

    @Query("DELETE FROM reading_progress WHERE documentId = :documentId")
    suspend fun deleteProgress(documentId: String)

    @Query("DELETE FROM bookmarks WHERE documentId = :documentId")
    suspend fun deleteBookmarks(documentId: String)

    @Query("SELECT * FROM reading_progress WHERE documentId = :documentId LIMIT 1")
    suspend fun getProgress(documentId: String): ReadingProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveProgress(progress: ReadingProgressEntity)

    @Query("SELECT * FROM bookmarks WHERE documentId = :documentId ORDER BY createdAt DESC")
    fun observeBookmarks(documentId: String): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE id = :bookmarkId")
    suspend fun deleteBookmark(bookmarkId: String)
}

@Database(entities = [DocumentEntity::class, ReadingProgressEntity::class, BookmarkEntity::class], version = 4, exportSchema = false)
abstract class KronosReadDatabase : RoomDatabase() {
    abstract fun kronosReadDao(): KronosReadDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE documents ADD COLUMN isFavorite INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE documents ADD COLUMN collectionName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE documents ADD COLUMN readingStatus TEXT NOT NULL DEFAULT 'Pendiente'")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE documents ADD COLUMN lastOpenedAt INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE documents ADD COLUMN author TEXT NOT NULL DEFAULT ''")
            }
        }

        @Volatile private var INSTANCE: KronosReadDatabase? = null
        fun getInstance(context: Context): KronosReadDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(context.applicationContext, KronosReadDatabase::class.java, "kronosread.db")
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build().also { INSTANCE = it }
            }
    }
}
