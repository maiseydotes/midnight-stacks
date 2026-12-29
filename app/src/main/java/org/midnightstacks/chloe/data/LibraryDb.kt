package org.midnightstacks.chloe.data

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "works", indices = [Index("title"), Index("author")])
data class Work(@PrimaryKey val id: String, val title: String, val author: String, val genre: String = "", val synopsis: String = "", val createdAt: Long = System.currentTimeMillis(), val updatedAt: Long = createdAt)

@Entity(tableName = "editions", indices = [Index("isbn13"), Index("workId")], foreignKeys = [ForeignKey(entity = Work::class, parentColumns = ["id"], childColumns = ["workId"])])
data class Edition(@PrimaryKey val id: String, val workId: String, val isbn13: String = "", val isbn10: String = "", val format: String = "Unknown", val publisher: String = "", val publicationDate: String = "", val language: String = "", val pages: Int? = null, val coverUri: String = "", val editionName: String = "", val updatedAt: Long = System.currentTimeMillis())

@Entity(tableName = "edition_works", primaryKeys = ["editionId", "workId"], indices = [Index("workId")], foreignKeys = [ForeignKey(entity = Edition::class, parentColumns = ["id"], childColumns = ["editionId"], onDelete = ForeignKey.CASCADE), ForeignKey(entity = Work::class, parentColumns = ["id"], childColumns = ["workId"])])
data class EditionWork(val editionId: String, val workId: String)

@Entity(tableName = "rooms", indices = [Index(value = ["name"], unique = true)])
data class RoomPlace(@PrimaryKey val id: String, val name: String, val updatedAt: Long = System.currentTimeMillis())

@Entity(tableName = "bookcases", indices = [Index("roomId"), Index(value = ["roomId", "name"], unique = true)], foreignKeys = [ForeignKey(entity = RoomPlace::class, parentColumns = ["id"], childColumns = ["roomId"])])
data class Bookcase(@PrimaryKey val id: String, val roomId: String, val name: String, val updatedAt: Long = System.currentTimeMillis(), @ColumnInfo(defaultValue = "0") val retired: Boolean = false)

@Entity(tableName = "copies", indices = [Index("editionId"), Index("bookcaseId"), Index("setId"), Index("lifecycle")], foreignKeys = [ForeignKey(entity = Edition::class, parentColumns = ["id"], childColumns = ["editionId"]), ForeignKey(entity = Bookcase::class, parentColumns = ["id"], childColumns = ["bookcaseId"])])
data class Copy(@PrimaryKey val id: String, val editionId: String, val bookcaseId: String? = null, val homeBookcaseId: String? = null, val setId: String? = null, val acquiredAt: Long? = null, val addedAt: Long = System.currentTimeMillis(), val condition: String = "", val attributes: String = "", val notes: String = "", val coverOverrideUri: String = "", val lifecycle: String = "ACTIVE", val archiveReason: String = "", val deletedAt: Long? = null, val updatedAt: Long = addedAt)

@Entity(tableName = "borrowers")
data class Borrower(@PrimaryKey val id: String, val name: String, val phone: String = "", val email: String = "", val updatedAt: Long = System.currentTimeMillis())

@Entity(tableName = "loans", indices = [Index("copyId"), Index("borrowerId"), Index(value = ["copyId", "returnedAt"])], foreignKeys = [ForeignKey(entity = Copy::class, parentColumns = ["id"], childColumns = ["copyId"]), ForeignKey(entity = Borrower::class, parentColumns = ["id"], childColumns = ["borrowerId"])])
data class Loan(@PrimaryKey val id: String, val copyId: String, val borrowerId: String, val lentAt: Long, val dueAt: Long? = null, val returnedAt: Long? = null, val originalBookcaseId: String? = null, val condition: String = "", val notes: String = "", val updatedAt: Long = System.currentTimeMillis())

@Entity(tableName = "series")
data class BookSeries(@PrimaryKey val id: String, val name: String, val totalCore: Int? = null, val preferredFormat: String = "", val updatedAt: Long = System.currentTimeMillis())

@Entity(tableName = "series_memberships", primaryKeys = ["seriesId", "workId"], indices = [Index("workId")], foreignKeys = [ForeignKey(entity = BookSeries::class, parentColumns = ["id"], childColumns = ["seriesId"]), ForeignKey(entity = Work::class, parentColumns = ["id"], childColumns = ["workId"])])
data class SeriesMembership(val seriesId: String, val workId: String, val orderNumber: Double?, val core: Boolean = true)

@Entity(tableName = "wishlist", indices = [Index("workId")])
data class Wish(@PrimaryKey val id: String, val workId: String?, val title: String, val author: String = "", val priority: String = "Someday", val preferredEdition: String = "", val isbn: String = "", val notes: String = "", val updatedAt: Long = System.currentTimeMillis())

@Entity(tableName = "scan_sessions")
data class ScanSession(@PrimaryKey val id: String, val mode: String, val destinationId: String? = null, val createdAt: Long = System.currentTimeMillis())

@Entity(tableName = "scan_items", indices = [Index("sessionId"), Index("isbn13")], foreignKeys = [ForeignKey(entity = ScanSession::class, parentColumns = ["id"], childColumns = ["sessionId"], onDelete = ForeignKey.CASCADE)])
data class ScanItem(@PrimaryKey val id: String, val sessionId: String, val isbn13: String, val title: String = "", val author: String = "", val resolution: String = "UNRESOLVED", val selectedCopyId: String? = null, val detectedAt: Long = System.currentTimeMillis())

@Entity(tableName = "changes", indices = [Index("entityId"), Index("syncedAt")])
data class Change(@PrimaryKey val id: String, val entityType: String, val entityId: String, val field: String, val before: String, val after: String, val changedAt: Long = System.currentTimeMillis(), val syncedAt: Long? = null)

@Entity(tableName = "preferences")
data class Preference(@PrimaryKey val key: String, val value: String)

@Entity(tableName = "lookup_suggestions")
data class LookupSuggestion(@PrimaryKey val isbn13: String, val title: String, val author: String, val coverUrl: String, val publisher: String, val publicationDate: String, val pages: Int?, val fetchedAt: Long = System.currentTimeMillis())

@Entity(tableName = "sync_baselines")
data class SyncBaseline(@PrimaryKey val key: String, val json: String, val syncedAt: Long)

@Entity(tableName = "sync_conflicts", indices = [Index("rowId")])
data class SyncConflict(@PrimaryKey val key: String, val tab: String, val rowId: String, val field: String, val localValue: String, val remoteValue: String, val detectedAt: Long = System.currentTimeMillis(), val resolution: String = "")

data class BookRow(val copyId: String, val editionId: String, val workId: String, val title: String, val author: String, val genre: String, val isbn13: String, val format: String, val publicationDate: String, val editionName: String, val pages: Int?, val coverUri: String, val coverOverrideUri: String, val attributes: String, val lifecycle: String, val bookcaseId: String?, val homeBookcaseId: String?, val setId: String?, val roomName: String?, val caseName: String?, val borrowerName: String?, val addedAt: Long, val acquiredAt: Long?)
data class SeriesRow(val seriesId: String, val workId: String, val orderNumber: Double?, val core: Boolean, val title: String, val author: String, val ownedCopies: Int, val matchingCopies: Int)
data class InactiveRow(val copyId: String, val title: String, val author: String, val lifecycle: String, val archiveReason: String, val deletedAt: Long?)

@Dao
interface LibraryDao {
    @Insert suspend fun insertWork(value: Work)
    @Insert suspend fun insertEdition(value: Edition)
    @Insert suspend fun insertEditionWork(value: EditionWork)
    @Insert suspend fun insertCopy(value: Copy)
    @Insert suspend fun insertRoom(value: RoomPlace)
    @Insert suspend fun insertBookcase(value: Bookcase)
    @Insert suspend fun insertBorrower(value: Borrower)
    @Insert suspend fun insertLoan(value: Loan)
    @Insert suspend fun insertSeries(value: BookSeries)
    @Insert suspend fun insertMembership(value: SeriesMembership)
    @Insert suspend fun insertWish(value: Wish)
    @Insert suspend fun insertSession(value: ScanSession)
    @Insert suspend fun insertScanItem(value: ScanItem)
    @Insert suspend fun insertChange(value: Change)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putLookup(value: LookupSuggestion)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putBaseline(value: SyncBaseline)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putConflict(value: SyncConflict)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putPreference(value: Preference)
    @Update suspend fun updateCopy(value: Copy)
    @Update suspend fun updateLoan(value: Loan)
    @Update suspend fun updateBookcase(value: Bookcase)
    @Update suspend fun updateScanItem(value: ScanItem)
    @Update suspend fun updateSession(value: ScanSession)
    @Query("SELECT * FROM copies WHERE id = :id") suspend fun copy(id: String): Copy?
    @Query("SELECT * FROM loans WHERE copyId = :copyId AND returnedAt IS NULL LIMIT 1") suspend fun openLoan(copyId: String): Loan?
    @Query("SELECT w.title FROM copies c JOIN editions e ON e.id = c.editionId JOIN works w ON w.id = e.workId WHERE c.id = :copyId") suspend fun titleForCopy(copyId: String): String?
    @Query("SELECT * FROM bookcases WHERE id = :id") suspend fun bookcase(id: String): Bookcase?
    @Query("SELECT c.* FROM copies c WHERE c.bookcaseId = :id AND c.lifecycle = 'ACTIVE' AND NOT EXISTS (SELECT 1 FROM loans l WHERE l.copyId = c.id AND l.returnedAt IS NULL)") suspend fun shelvedAt(id: String): List<Copy>
    @Query("SELECT * FROM borrowers WHERE id = :id") suspend fun borrower(id: String): Borrower?
    @Query("SELECT * FROM rooms ORDER BY name") fun rooms(): Flow<List<RoomPlace>>
    @Query("SELECT * FROM bookcases WHERE retired = 0 ORDER BY name") fun bookcases(): Flow<List<Bookcase>>
    @Query("SELECT * FROM bookcases WHERE roomId = :roomId AND retired = 0 ORDER BY name") fun bookcasesIn(roomId: String): Flow<List<Bookcase>>
    @Query("SELECT * FROM borrowers ORDER BY name") fun borrowers(): Flow<List<Borrower>>
    @Query("SELECT * FROM series ORDER BY name") fun series(): Flow<List<BookSeries>>
    @Query("SELECT * FROM series_memberships WHERE seriesId = :id ORDER BY orderNumber") fun memberships(id: String): Flow<List<SeriesMembership>>
    @Query("SELECT m.seriesId, m.workId, m.orderNumber, m.core, w.title, w.author, COUNT(DISTINCT c.id) AS ownedCopies, COUNT(DISTINCT CASE WHEN s.preferredFormat != '' AND e.format = s.preferredFormat THEN c.id END) AS matchingCopies FROM series_memberships m JOIN works w ON w.id = m.workId JOIN series s ON s.id = m.seriesId LEFT JOIN edition_works ew ON ew.workId = w.id LEFT JOIN editions e ON e.id = ew.editionId LEFT JOIN copies c ON c.editionId = e.id AND c.lifecycle = 'ACTIVE' GROUP BY m.seriesId, m.workId ORDER BY s.name, m.orderNumber") fun seriesRows(): Flow<List<SeriesRow>>
    @Query("SELECT * FROM works ORDER BY title") fun works(): Flow<List<Work>>
    @Query("SELECT * FROM edition_works WHERE editionId = :editionId") fun editionWorks(editionId: String): Flow<List<EditionWork>>
    @Query("SELECT * FROM wishlist ORDER BY CASE priority WHEN 'High' THEN 0 WHEN 'Medium' THEN 1 ELSE 2 END, title") fun wishlist(): Flow<List<Wish>>
    @Query("SELECT * FROM scan_sessions WHERE id = :id") fun session(id: String): Flow<ScanSession?>
    @Query("SELECT * FROM scan_sessions WHERE id = :id") suspend fun sessionNow(id: String): ScanSession?
    @Query("SELECT * FROM scan_items WHERE sessionId = :id ORDER BY detectedAt") fun scanItems(id: String): Flow<List<ScanItem>>
    @Query("SELECT * FROM scan_items WHERE sessionId = :id") suspend fun scanItemsNow(id: String): List<ScanItem>
    @Query("SELECT * FROM preferences WHERE `key` = :key") fun preference(key: String): Flow<Preference?>
    @Query("SELECT * FROM preferences WHERE `key` LIKE 'setName:%' ORDER BY `key`") fun setNames(): Flow<List<Preference>>
    @Query("SELECT * FROM preferences WHERE `key` = :key") suspend fun preferenceNow(key: String): Preference?
    @Query("SELECT * FROM sync_baselines") suspend fun baselinesNow(): List<SyncBaseline>
    @Query("SELECT * FROM sync_conflicts ORDER BY detectedAt DESC") fun conflicts(): Flow<List<SyncConflict>>
    @Query("DELETE FROM sync_conflicts WHERE `key` = :key") suspend fun removeConflict(key: String)
    @Query("UPDATE sync_conflicts SET resolution = :choice WHERE `key` = :key") suspend fun resolveConflict(key: String, choice: String)
    @Query("UPDATE changes SET syncedAt = :at WHERE syncedAt IS NULL") suspend fun markChangesSynced(at: Long)
    @Query("SELECT * FROM works WHERE id = :id") suspend fun work(id: String): Work?
    @Query("SELECT * FROM editions WHERE id = :id") suspend fun edition(id: String): Edition?
    @Query("SELECT * FROM editions WHERE isbn13 = :isbn LIMIT 1") suspend fun editionByIsbn(isbn: String): Edition?
    @Query("SELECT * FROM lookup_suggestions WHERE isbn13 = :isbn") fun lookup(isbn: String): Flow<LookupSuggestion?>
    @Query("SELECT * FROM lookup_suggestions WHERE isbn13 = :isbn") suspend fun lookupNow(isbn: String): LookupSuggestion?
    @Query("SELECT COUNT(*) FROM copies c JOIN editions e ON e.id = c.editionId WHERE e.isbn13 = :isbn AND c.lifecycle = 'ARCHIVED'") suspend fun archivedCount(isbn: String): Int
    @Query("SELECT DISTINCT isbn13 FROM scan_items WHERE isbn13 NOT IN (SELECT isbn13 FROM lookup_suggestions) LIMIT 20") suspend fun pendingLookups(): List<String>
    @Query("SELECT * FROM scan_items WHERE isbn13 = :isbn") suspend fun scanItemsByIsbn(isbn: String): List<ScanItem>
    @Query("UPDATE scan_items SET title = CASE WHEN title = '' THEN :title ELSE title END, author = CASE WHEN author = '' THEN :author ELSE author END WHERE isbn13 = :isbn") suspend fun applyCatalogToScans(isbn: String, title: String, author: String)
    @Query("SELECT * FROM works WHERE title LIKE :query OR author LIKE :query ORDER BY title LIMIT 20") suspend fun findWorks(query: String): List<Work>
    @Query("SELECT * FROM loans WHERE returnedAt IS NULL ORDER BY dueAt, lentAt") fun activeLoans(): Flow<List<Loan>>
    @Query("SELECT * FROM loans WHERE returnedAt IS NOT NULL ORDER BY returnedAt DESC") fun loanHistory(): Flow<List<Loan>>
    @Query("SELECT COUNT(*) FROM changes WHERE syncedAt IS NULL") fun pendingChanges(): Flow<Int>
    @Query("SELECT c.id AS copyId, w.title, w.author, c.lifecycle, c.archiveReason, c.deletedAt FROM copies c JOIN editions e ON e.id = c.editionId JOIN works w ON w.id = e.workId WHERE c.lifecycle != 'ACTIVE' ORDER BY c.updatedAt DESC") fun inactiveBooks(): Flow<List<InactiveRow>>
    @Query("SELECT c.id AS copyId, e.id AS editionId, w.id AS workId, w.title, w.author, w.genre, e.isbn13, e.format, e.publicationDate, e.editionName, e.pages, e.coverUri, c.coverOverrideUri, c.attributes, c.lifecycle, c.bookcaseId, c.homeBookcaseId, c.setId, r.name AS roomName, b.name AS caseName, br.name AS borrowerName, c.addedAt, c.acquiredAt FROM copies c JOIN editions e ON c.editionId = e.id JOIN works w ON e.workId = w.id LEFT JOIN bookcases b ON c.bookcaseId = b.id LEFT JOIN rooms r ON b.roomId = r.id LEFT JOIN loans l ON l.copyId = c.id AND l.returnedAt IS NULL LEFT JOIN borrowers br ON l.borrowerId = br.id WHERE c.lifecycle = 'ACTIVE' ORDER BY c.addedAt DESC") fun activeBooks(): Flow<List<BookRow>>
    @Query("SELECT c.id AS copyId, e.id AS editionId, w.id AS workId, w.title, w.author, w.genre, e.isbn13, e.format, e.publicationDate, e.editionName, e.pages, e.coverUri, c.coverOverrideUri, c.attributes, c.lifecycle, c.bookcaseId, c.homeBookcaseId, c.setId, r.name AS roomName, b.name AS caseName, br.name AS borrowerName, c.addedAt, c.acquiredAt FROM copies c JOIN editions e ON c.editionId = e.id JOIN works w ON e.workId = w.id LEFT JOIN bookcases b ON c.bookcaseId = b.id LEFT JOIN rooms r ON b.roomId = r.id LEFT JOIN loans l ON l.copyId = c.id AND l.returnedAt IS NULL LEFT JOIN borrowers br ON l.borrowerId = br.id WHERE e.isbn13 = :isbn AND c.lifecycle = 'ACTIVE'") suspend fun activeByIsbn(isbn: String): List<BookRow>
    @Query("SELECT c.id AS copyId, e.id AS editionId, w.id AS workId, w.title, w.author, w.genre, e.isbn13, e.format, e.publicationDate, e.editionName, e.pages, e.coverUri, c.coverOverrideUri, c.attributes, c.lifecycle, c.bookcaseId, c.homeBookcaseId, c.setId, r.name AS roomName, b.name AS caseName, br.name AS borrowerName, c.addedAt, c.acquiredAt FROM copies c JOIN editions e ON c.editionId = e.id JOIN works w ON e.workId = w.id LEFT JOIN bookcases b ON c.bookcaseId = b.id LEFT JOIN rooms r ON b.roomId = r.id LEFT JOIN loans l ON l.copyId = c.id AND l.returnedAt IS NULL LEFT JOIN borrowers br ON l.borrowerId = br.id WHERE w.id = :workId AND c.lifecycle = 'ACTIVE'") suspend fun activeByWork(workId: String): List<BookRow>
}

@Database(entities = [Work::class, Edition::class, EditionWork::class, RoomPlace::class, Bookcase::class, Copy::class, Borrower::class, Loan::class, BookSeries::class, SeriesMembership::class, Wish::class, ScanSession::class, ScanItem::class, Change::class, Preference::class, LookupSuggestion::class, SyncBaseline::class, SyncConflict::class], version = 3, exportSchema = true)
abstract class LibraryDb : RoomDatabase() {
    abstract fun dao(): LibraryDao
    companion object {
        @Volatile private var instance: LibraryDb? = null
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val columns = mutableSetOf<String>()
                db.query("PRAGMA table_info(bookcases)").use { cursor -> while (cursor.moveToNext()) columns += cursor.getString(1) }
                if ("retired" !in columns) db.execSQL("ALTER TABLE bookcases ADD COLUMN retired INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE TABLE IF NOT EXISTS lookup_suggestions (isbn13 TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, author TEXT NOT NULL, coverUrl TEXT NOT NULL, publisher TEXT NOT NULL, publicationDate TEXT NOT NULL, pages INTEGER, fetchedAt INTEGER NOT NULL)")
            }
        }
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS sync_baselines (`key` TEXT NOT NULL PRIMARY KEY, json TEXT NOT NULL, syncedAt INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS sync_conflicts (`key` TEXT NOT NULL PRIMARY KEY, tab TEXT NOT NULL, rowId TEXT NOT NULL, field TEXT NOT NULL, localValue TEXT NOT NULL, remoteValue TEXT NOT NULL, detectedAt INTEGER NOT NULL, resolution TEXT NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_sync_conflicts_rowId ON sync_conflicts(rowId)")
            }
        }
        fun get(context: Context): LibraryDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, LibraryDb::class.java, "midnight-stacks.db").addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { instance = it }
        }
    }
}
