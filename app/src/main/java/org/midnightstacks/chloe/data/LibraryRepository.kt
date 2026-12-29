package org.midnightstacks.chloe.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.first
import java.util.UUID

class LibraryRepository(private val db: LibraryDb) {
    val dao = db.dao()
    val books = dao.activeBooks()
    val rooms = dao.rooms()
    val bookcases = dao.bookcases()
    val borrowers = dao.borrowers()
    val series = dao.series()
    val seriesRows = dao.seriesRows()
    val works = dao.works()
    val wishlist = dao.wishlist()
    val loans = dao.activeLoans()
    val history = dao.loanHistory()
    val pending = dao.pendingChanges()

    private fun id() = UUID.randomUUID().toString()
    private suspend fun change(type: String, entityId: String, field: String, before: String, after: String) = dao.insertChange(Change(id(), type, entityId, field, before, after))

    suspend fun addManual(title: String, author: String, isbnInput: String, format: String, destination: String?, coverUri: String = "", notes: String = ""): String {
        require(title.isNotBlank())
        val isbn = if (isbnInput.isBlank()) "" else requireNotNull(Isbn.normalize(isbnInput)) { "Invalid ISBN check digit" }
        return db.withTransaction {
            if (destination != null) requireNotNull(dao.bookcase(destination))
            val existing = if (isbn.isNotEmpty()) dao.editionByIsbn(isbn) else null
            val edition = existing ?: run {
                val suggestion = if (isbn.isNotEmpty()) dao.lookupNow(isbn) else null
                val work = Work(id(), title.trim(), author.trim())
                dao.insertWork(work)
                val value = Edition(id(), work.id, isbn13 = isbn, format = format, coverUri = coverUri.ifBlank { suggestion?.coverUrl.orEmpty() }, publisher = suggestion?.publisher.orEmpty(), publicationDate = suggestion?.publicationDate.orEmpty(), pages = suggestion?.pages)
                dao.insertEdition(value)
                dao.insertEditionWork(EditionWork(value.id, work.id))
                change("work", work.id, "created", "", work.title)
                change("edition", value.id, "created", "", isbn)
                value
            }
            val copy = Copy(id(), edition.id, bookcaseId = destination, homeBookcaseId = destination, notes = notes, coverOverrideUri = if (existing != null && coverUri.startsWith("file:")) coverUri else "")
            dao.insertCopy(copy)
            change("copy", copy.id, "created", "", edition.id)
            copy.id
        }
    }

    suspend fun addAnotherCopy(editionId: String, destination: String?): String = db.withTransaction {
        requireNotNull(dao.edition(editionId))
        if (destination != null) requireNotNull(dao.bookcase(destination))
        val copy = Copy(id(), editionId, bookcaseId = destination, homeBookcaseId = destination)
        dao.insertCopy(copy)
        change("copy", copy.id, "created", "", editionId)
        copy.id
    }

    suspend fun linkEditionWork(editionId: String, workId: String) = db.withTransaction {
        requireNotNull(dao.edition(editionId))
        requireNotNull(dao.work(workId))
        require(dao.editionWorks(editionId).first().none { it.workId == workId }) { "This title is already covered by the edition" }
        dao.insertEditionWork(EditionWork(editionId, workId))
        change("editionWork", "$editionId|$workId", "created", "", workId)
    }

    suspend fun createBoxedSet(copyId: String, name: String): String = db.withTransaction {
        require(name.isNotBlank())
        val copy = requireNotNull(dao.copy(copyId))
        require(copy.lifecycle == "ACTIVE" && copy.setId == null)
        val setId = id()
        dao.putPreference(Preference("setName:$setId", name.trim()))
        dao.updateCopy(copy.copy(setId = setId, updatedAt = System.currentTimeMillis()))
        change("copy", copyId, "setId", "", setId)
        setId
    }

    suspend fun assignBoxedSet(copyId: String, setId: String?) = db.withTransaction {
        val copy = requireNotNull(dao.copy(copyId))
        require(copy.lifecycle == "ACTIVE")
        if (setId != null) requireNotNull(dao.preferenceNow("setName:$setId")) { "Boxed set no longer exists" }
        dao.updateCopy(copy.copy(setId = setId, updatedAt = System.currentTimeMillis()))
        change("copy", copyId, "setId", copy.setId.orEmpty(), setId.orEmpty())
    }

    suspend fun createRoom(name: String): String = db.withTransaction {
        require(name.isNotBlank())
        val value = RoomPlace(id(), name.trim())
        dao.insertRoom(value)
        change("room", value.id, "created", "", value.name)
        value.id
    }

    suspend fun createBookcase(roomId: String, name: String): String = db.withTransaction {
        require(name.isNotBlank())
        val value = Bookcase(id(), roomId, name.trim())
        dao.insertBookcase(value)
        change("bookcase", value.id, "created", "", value.name)
        value.id
    }

    suspend fun renameBookcase(caseId: String, name: String) = db.withTransaction {
        require(name.isNotBlank())
        val old = requireNotNull(dao.bookcase(caseId))
        dao.updateBookcase(old.copy(name = name.trim(), updatedAt = System.currentTimeMillis()))
        change("bookcase", caseId, "name", old.name, name.trim())
    }

    suspend fun transferBookcase(sourceId: String, destinationId: String?) = db.withTransaction {
        require(sourceId != destinationId)
        if (destinationId != null) requireNotNull(dao.bookcase(destinationId)).also { require(!it.retired) }
        requireNotNull(dao.bookcase(sourceId))
        dao.shelvedAt(sourceId).forEach { copy ->
            dao.updateCopy(copy.copy(bookcaseId = destinationId, homeBookcaseId = destinationId ?: copy.homeBookcaseId, updatedAt = System.currentTimeMillis()))
            change("copy", copy.id, "bookcaseId", sourceId, destinationId.orEmpty())
        }
    }

    suspend fun retireBookcase(sourceId: String, destinationId: String?) = db.withTransaction {
        val source = requireNotNull(dao.bookcase(sourceId))
        require(!source.retired && sourceId != destinationId)
        transferBookcase(sourceId, destinationId)
        dao.updateBookcase(source.copy(retired = true, updatedAt = System.currentTimeMillis()))
        change("bookcase", sourceId, "retired", "false", "true")
    }

    suspend fun move(copyId: String, destination: String?) = db.withTransaction {
        val old = requireNotNull(dao.copy(copyId))
        require(old.lifecycle == "ACTIVE")
        require(dao.openLoan(copyId) == null) { "Return this loan before moving the copy" }
        if (destination != null) requireNotNull(dao.bookcase(destination))
        dao.updateCopy(old.copy(bookcaseId = destination, homeBookcaseId = destination ?: old.homeBookcaseId, updatedAt = System.currentTimeMillis()))
        change("copy", copyId, "bookcaseId", old.bookcaseId.orEmpty(), destination.orEmpty())
    }

    suspend fun updateCopyDetails(copyId: String, condition: String, attributes: String, notes: String, coverOverrideUri: String) = db.withTransaction {
        val old = requireNotNull(dao.copy(copyId))
        require(old.lifecycle == "ACTIVE")
        val now = System.currentTimeMillis()
        dao.updateCopy(old.copy(condition = condition.trim(), attributes = attributes.trim(), notes = notes.trim(), coverOverrideUri = coverOverrideUri, updatedAt = now))
        if (old.condition != condition.trim()) change("copy", copyId, "condition", old.condition, condition.trim())
        if (old.attributes != attributes.trim()) change("copy", copyId, "attributes", old.attributes, attributes.trim())
        if (old.notes != notes.trim()) change("copy", copyId, "notes", old.notes, notes.trim())
        if (old.coverOverrideUri != coverOverrideUri) change("copy", copyId, "coverOverrideUri", old.coverOverrideUri, coverOverrideUri)
    }

    suspend fun lend(copyIds: List<String>, borrowerName: String, phone: String = "", email: String = "", dueAt: Long? = null, notes: String = "", existingBorrowerId: String? = null) = db.withTransaction {
        require(copyIds.isNotEmpty() && copyIds.size == copyIds.distinct().size)
        require(borrowerName.isNotBlank() || existingBorrowerId != null)
        val borrower = if (existingBorrowerId != null) requireNotNull(dao.borrower(existingBorrowerId)) else Borrower(id(), borrowerName.trim(), phone.trim(), email.trim()).also { dao.insertBorrower(it); change("borrower", it.id, "created", "", it.name) }
        val now = System.currentTimeMillis()
        copyIds.forEach { copyId ->
            val copy = requireNotNull(dao.copy(copyId))
            require(copy.lifecycle == "ACTIVE" && dao.openLoan(copyId) == null)
            val loan = Loan(id(), copyId, borrower.id, now, dueAt, originalBookcaseId = copy.bookcaseId, condition = copy.condition, notes = notes)
            dao.insertLoan(loan)
            change("loan", loan.id, "created", "", copyId)
        }
    }

    suspend fun returnCopy(copyId: String) = db.withTransaction {
        val loan = requireNotNull(dao.openLoan(copyId))
        val copy = requireNotNull(dao.copy(copyId))
        val now = System.currentTimeMillis()
        dao.updateLoan(loan.copy(returnedAt = now, updatedAt = now))
        dao.updateCopy(copy.copy(bookcaseId = null, homeBookcaseId = loan.originalBookcaseId ?: copy.homeBookcaseId, updatedAt = now))
        change("loan", loan.id, "returnedAt", "", now.toString())
        change("copy", copyId, "bookcaseId", copy.bookcaseId.orEmpty(), "")
    }

    suspend fun setLifecycle(copyId: String, lifecycle: String, reason: String = "") = db.withTransaction {
        require(lifecycle in listOf("ACTIVE", "ARCHIVED", "TRASH"))
        val copy = requireNotNull(dao.copy(copyId))
        require(dao.openLoan(copyId) == null) { "Resolve the open loan first" }
        val now = System.currentTimeMillis()
        dao.updateCopy(copy.copy(lifecycle = lifecycle, archiveReason = reason, deletedAt = if (lifecycle == "TRASH") now else null, updatedAt = now))
        change("copy", copyId, "lifecycle", copy.lifecycle, lifecycle)
    }

    suspend fun addWishlist(title: String, author: String, priority: String, edition: String, isbn: String) = db.withTransaction {
        require(title.isNotBlank())
        val value = Wish(id(), null, title.trim(), author.trim(), priority, edition, if (isbn.isBlank()) "" else requireNotNull(Isbn.normalize(isbn)))
        dao.insertWish(value)
        change("wishlist", value.id, "created", "", value.title)
    }

    suspend fun createSeries(name: String, total: Int?, format: String) = db.withTransaction {
        require(name.isNotBlank() && (total == null || total > 0))
        val value = BookSeries(id(), name.trim(), total, format.trim())
        dao.insertSeries(value)
        change("series", value.id, "created", "", value.name)
    }

    suspend fun addSeriesWork(seriesId: String, title: String, author: String, order: Double?, core: Boolean, existingWorkId: String? = null) = db.withTransaction {
        val workId = if (existingWorkId != null) { requireNotNull(dao.work(existingWorkId)); existingWorkId } else {
            require(title.isNotBlank())
            Work(id(), title.trim(), author.trim()).also { dao.insertWork(it); change("work", it.id, "created", "", it.title) }.id
        }
        dao.insertMembership(SeriesMembership(seriesId, workId, order, core))
        change("seriesMembership", "$seriesId:$workId", "created", "", order?.toString().orEmpty())
    }

    suspend fun startScan(mode: String, destination: String?): String = db.withTransaction {
        if (destination != null) requireNotNull(dao.bookcase(destination))
        val session = ScanSession(id(), mode, destination)
        dao.insertSession(session)
        session.id
    }

    suspend fun recordScan(sessionId: String, raw: String): Boolean = db.withTransaction {
        val isbn = Isbn.normalize(raw) ?: return@withTransaction false
        requireNotNull(dao.sessionNow(sessionId))
        // Camera frames are debounced by the scanner; this also protects a process restart.
        if (dao.scanItemsNow(sessionId).any { it.isbn13 == isbn }) return@withTransaction false
        dao.insertScanItem(ScanItem(id(), sessionId, isbn))
        true
    }

    suspend fun intentionalRescan(sessionId: String, raw: String) = db.withTransaction {
        val isbn = requireNotNull(Isbn.normalize(raw))
        requireNotNull(dao.sessionNow(sessionId))
        dao.insertScanItem(ScanItem(id(), sessionId, isbn))
    }

    suspend fun setScanDestination(sessionId: String, caseId: String?) = db.withTransaction {
        val session = requireNotNull(dao.sessionNow(sessionId))
        if (caseId != null) requireNotNull(dao.bookcase(caseId))
        dao.updateSession(session.copy(destinationId = caseId))
    }

    suspend fun updateScanItem(value: ScanItem) = dao.updateScanItem(value)

    suspend fun commitScanBatch(sessionId: String) = db.withTransaction {
        val session = requireNotNull(dao.sessionNow(sessionId))
        require(session.mode == "ADD")
        val items = dao.scanItemsNow(sessionId)
        require(items.isNotEmpty() && items.all { it.resolution in listOf("ADD", "MOVE", "SKIP") }) { "Resolve every scan first" }
        items.filter { it.resolution == "ADD" }.forEach { item ->
            val edition = dao.editionByIsbn(item.isbn13)
            require(edition != null || item.title.isNotBlank()) { "A title is required for ${item.isbn13}" }
        }
        items.filter { it.resolution == "MOVE" }.forEach { item ->
            val copy = requireNotNull(item.selectedCopyId?.let { dao.copy(it) })
            require(dao.openLoan(copy.id) == null && copy.lifecycle == "ACTIVE")
            requireNotNull(session.destinationId) { "Choose a destination for moves" }
        }
        items.forEach { item ->
            when (item.resolution) {
                "ADD" -> {
                    val edition = dao.editionByIsbn(item.isbn13)
                    if (edition == null) addManual(item.title, item.author, item.isbn13, "Unknown", session.destinationId)
                    else addAnotherCopy(edition.id, session.destinationId)
                }
                "MOVE" -> move(requireNotNull(item.selectedCopyId), session.destinationId)
            }
        }
    }
}
