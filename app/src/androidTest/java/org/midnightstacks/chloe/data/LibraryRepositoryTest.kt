package org.midnightstacks.chloe.data

import androidx.room.Room
import androidx.room.withTransaction
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class LibraryRepositoryTest {
    private lateinit var db: LibraryDb
    private lateinit var repo: LibraryRepository

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), LibraryDb::class.java).build()
        repo = LibraryRepository(db)
    }

    @After fun tearDown() = db.close()

    @Test fun copiesAreIndependentAndLoanReturnPreservesHistory() = runBlocking {
        val room = repo.createRoom("Office")
        val case = repo.createBookcase(room, "Case 2")
        val first = repo.addManual("Sample title", "Sample author", "9780306406157", "Hardcover", case)
        val edition = requireNotNull(db.dao().editionByIsbn("9780306406157"))
        val second = repo.addAnotherCopy(edition.id, case)
        assertEquals(2, repo.books.first().size)
        repo.lend(listOf(first, second), "Test borrower")
        assertEquals(2, repo.loans.first().size)
        repo.returnCopy(first)
        assertNull(db.dao().copy(first)?.bookcaseId)
        assertEquals(case, db.dao().copy(first)?.homeBookcaseId)
        assertEquals(1, repo.loans.first().size)
        assertEquals(1, repo.history.first().size)
        assertEquals(2, repo.books.first().size)
    }

    @Test fun cameraFramesCannotDuplicateAndBatchCancelLeavesInventoryUnchanged() = runBlocking {
        val session = repo.startScan("ADD", null)
        assertTrue(repo.recordScan(session, "9780306406157"))
        assertFalse(repo.recordScan(session, "9780306406157"))
        assertEquals(1, db.dao().scanItemsNow(session).size)
        assertEquals(0, repo.books.first().size)
        // Leaving a draft without committing is a cancel, and the draft survives process recreation.
        assertEquals(1, db.dao().scanItemsNow(session).size)
        val item = db.dao().scanItemsNow(session).single()
        repo.updateScanItem(item.copy(title = "Sample title", resolution = "ADD"))
        repo.commitScanBatch(session)
        assertEquals(1, repo.books.first().size)
        val second = repo.startScan("ADD", null)
        assertTrue(repo.recordScan(second, "9780306406157"))
        val duplicate = db.dao().scanItemsNow(second).single()
        repo.updateScanItem(duplicate.copy(resolution = "ADD"))
        repo.commitScanBatch(second)
        assertEquals(2, repo.books.first().size)
    }

    @Test fun catalogFillsRapidScansWithoutOverwritingReviewEdits() = runBlocking {
        val session = repo.startScan("ADD", null)
        assertTrue(repo.recordScan(session, "9780898153880"))
        repo.intentionalRescan(session, "9780898153880")
        val first = db.dao().scanItemsNow(session).first()
        repo.updateScanItem(first.copy(title = "My edition title", resolution = "SKIP"))
        val cover = "https://covers.openlibrary.org/b/id/9317350-M.jpg"
        db.dao().putLookup(LookupSuggestion("9780898153880", "Catalog title", "Catalog author", cover, "Publisher", "1991", 261))
        db.dao().applyCatalogToScans("9780898153880", "Catalog title", "Catalog author")
        val updated = db.dao().scanItemsNow(session)
        assertEquals("My edition title", updated.first { it.id == first.id }.title)
        assertEquals("Catalog title", updated.first { it.id != first.id }.title)
        assertTrue(updated.all { it.author == "Catalog author" })
        assertEquals("SKIP", updated.first { it.id == first.id }.resolution)
        repo.updateScanItem(updated.first { it.id != first.id }.copy(resolution = "ADD"))
        repo.commitScanBatch(session)
        assertEquals("Catalog title", repo.books.first().single().title)
        assertEquals(cover, repo.books.first().single().coverUri)
    }

    @Test fun archivedAndTrashedCopiesAreExcludedFromOwnership() = runBlocking {
        val copy = repo.addManual("Another title", "Writer", "", "Paperback", null)
        repo.setLifecycle(copy, "TRASH")
        assertTrue(repo.books.first().isEmpty())
        repo.setLifecycle(copy, "ACTIVE")
        assertEquals(1, repo.books.first().size)
        repo.setLifecycle(copy, "ARCHIVED", "Gifted")
        assertTrue(repo.books.first().isEmpty())
        assertEquals("Gifted", db.dao().copy(copy)?.archiveReason)
    }

    @Test fun backupRestoresCopiesLoansAndCoverBytes() = runBlocking {
        val root = File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "backup-test-${UUID.randomUUID()}").also { it.mkdirs() }
        val isolated = object : ContextWrapper(ApplicationProvider.getApplicationContext()) {
            override fun getFilesDir() = File(root, "files").also { it.mkdirs() }
            override fun getCacheDir() = File(root, "cache").also { it.mkdirs() }
        }
        try {
            val cover = File(isolated.filesDir, "covers/fixture.jpg").also { it.parentFile?.mkdirs(); it.writeBytes(byteArrayOf(1, 2, 3, 4)) }
            val copy = repo.addManual("Backup title", "Writer", "", "Hardcover", null, cover.toURI().toString())
            repo.lend(listOf(copy), "Borrower")
            val manager = PortableBackup(isolated, db)
            val bytes = ByteArrayOutputStream().also { manager.write(it) }.toByteArray()
            repo.returnCopy(copy)
            repo.setLifecycle(copy, "TRASH")
            cover.delete()
            val preview = manager.prepare(ByteArrayInputStream(bytes))
            assertEquals(1, preview.copies)
            assertEquals(1, preview.loans)
            assertEquals(1, preview.images)
            manager.restore(preview)
            assertEquals(1, repo.books.first().size)
            assertEquals(1, repo.loans.first().size)
            assertArrayEquals(byteArrayOf(1, 2, 3, 4), cover.readBytes())
        } finally { root.deleteRecursively() }
    }

    @Test fun bookcaseCodeSurvivesRename() = runBlocking {
        val room = repo.createRoom("Study")
        val caseId = repo.createBookcase(room, "Old name")
        val printed = BookcaseLabels.code(caseId)
        repo.renameBookcase(caseId, "New name")
        assertEquals(caseId, BookcaseLabels.parse(printed))
        assertEquals("New name", db.dao().bookcase(caseId)?.name)
        assertNull(BookcaseLabels.parse("https://example.com/bookcase/$caseId"))
    }

    @Test fun corruptBackupCannotChangeInventory() = runBlocking {
        val copy = repo.addManual("Safe title", "Writer", "", "Paperback", null)
        val root = File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "corrupt-test-${UUID.randomUUID()}").also { it.mkdirs() }
        val isolated = object : ContextWrapper(ApplicationProvider.getApplicationContext()) {
            override fun getFilesDir() = File(root, "files").also { it.mkdirs() }
            override fun getCacheDir() = File(root, "cache").also { it.mkdirs() }
        }
        try {
            val manager = PortableBackup(isolated, db)
            val bytes = ByteArrayOutputStream().also { manager.write(it) }.toByteArray()
            bytes[bytes.size / 2] = (bytes[bytes.size / 2].toInt() xor 0x7F).toByte()
            assertTrue(runCatching { manager.prepare(ByteArrayInputStream(bytes)) }.isFailure)
            assertEquals(copy, repo.books.first().single().copyId)
        } finally { root.deleteRecursively() }
    }

    @Test fun thousandPhysicalCopiesRemainQueryable() = runBlocking {
        db.withTransaction {
            db.dao().insertWork(Work("load-work", "Load test title", "Writer"))
            db.dao().insertEdition(Edition("load-edition", "load-work"))
            db.dao().insertEditionWork(EditionWork("load-edition", "load-work"))
            repeat(1_000) { index -> db.dao().insertCopy(Copy("load-copy-$index", "load-edition")) }
        }
        val rows = repo.books.first()
        assertEquals(1_000, rows.size)
        assertEquals(1_000, rows.map { it.copyId }.distinct().size)
        assertEquals(1, rows.map { it.workId }.distinct().size)
    }

    @Test fun omnibusCoversTwoTitlesButCountsAsOneCopy() = runBlocking {
        repo.addManual("First work", "Writer", "", "Hardcover", null)
        val first = repo.works.first().single()
        repo.createSeries("Test cycle", 2, "Hardcover")
        val series = repo.series.first().single()
        repo.addSeriesWork(series.id, "", "", 1.0, true, first.id)
        repo.addSeriesWork(series.id, "Second work", "Writer", 2.0, true)
        val second = repo.works.first().single { it.title == "Second work" }
        val edition = repo.books.first().single().editionId
        repo.linkEditionWork(edition, second.id)
        assertEquals(1, repo.books.first().size)
        assertEquals(2, repo.seriesRows.first().count { it.ownedCopies > 0 })
    }

    @Test fun boxedSetGroupsSeparateCopiesWithoutWrapper() = runBlocking {
        val first = repo.addManual("Volume one", "Writer", "", "Hardcover", null)
        val second = repo.addManual("Volume two", "Writer", "", "Hardcover", null)
        val setId = repo.createBoxedSet(first, "Test box")
        repo.assignBoxedSet(second, setId)
        assertEquals(2, repo.books.first().size)
        assertEquals(2, repo.books.first().count { it.setId == setId })
        assertEquals("Test box", db.dao().preferenceNow("setName:$setId")?.value)
    }
}
