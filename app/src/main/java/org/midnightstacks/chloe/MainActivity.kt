package org.midnightstacks.chloe

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.midnightstacks.chloe.data.*
import org.midnightstacks.chloe.ui.*

class MainActivity : ComponentActivity() {
    private val database by lazy { LibraryDb.get(this) }
    private val repository by lazy { LibraryRepository(database) }
    private val backup by lazy { PortableBackup(this, database) }
    private val driveBackups by lazy { GoogleDriveBackups(this, database.dao(), backup) }
    private val sheetsSync by lazy { SheetsSync(this, database, backup, driveBackups) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        EnrichmentScheduler.schedule(this)
        MonthlyBackupWorker.schedule(this)
        SheetsSyncWorker.scheduleImmediate(this)
        SheetsSyncWorker.schedulePeriodic(this)
        lifecycleScope.launch { ReminderScheduler.scheduleActive(this@MainActivity, repository.dao) }
        setContent { MidnightApp(repository, backup, driveBackups, sheetsSync) }
    }
}

val MidnightBlack = Color(0xFF000000)
val MidnightCharcoal = Color(0xFF17171C)
val MidnightWhite = Color(0xFFF5F0FA)
val MidnightLavender = Color(0xFFDBC6F5)
val MidnightAmber = Color(0xFFFFBC62)

private val colors = darkColorScheme(
    primary = MidnightAmber, onPrimary = MidnightBlack,
    secondary = MidnightLavender, onSecondary = MidnightBlack,
    background = MidnightBlack, onBackground = MidnightWhite,
    surface = MidnightCharcoal, onSurface = MidnightWhite,
    surfaceVariant = Color(0xFF24242B), onSurfaceVariant = MidnightLavender,
    outline = Color(0xFF55515D), error = Color(0xFFFF8A8A)
)

@Composable
fun MidnightApp(repo: LibraryRepository, backup: PortableBackup, driveBackups: GoogleDriveBackups, sheetsSync: SheetsSync) {
    MaterialTheme(colorScheme = colors) {
        val context = LocalContext.current
        val books by repo.books.collectAsStateWithLifecycle(initialValue = emptyList())
        val rooms by repo.rooms.collectAsStateWithLifecycle(initialValue = emptyList())
        val cases by repo.bookcases.collectAsStateWithLifecycle(initialValue = emptyList())
        val loans by repo.loans.collectAsStateWithLifecycle(initialValue = emptyList())
        val borrowers by repo.borrowers.collectAsStateWithLifecycle(initialValue = emptyList())
        val series by repo.series.collectAsStateWithLifecycle(initialValue = emptyList())
        val seriesRows by repo.seriesRows.collectAsStateWithLifecycle(initialValue = emptyList())
        val works by repo.works.collectAsStateWithLifecycle(initialValue = emptyList())
        val boxedSets by repo.dao.setNames().collectAsStateWithLifecycle(initialValue = emptyList())
        val wishlist by repo.wishlist.collectAsStateWithLifecycle(initialValue = emptyList())
        val pending by repo.pending.collectAsStateWithLifecycle(initialValue = 0)
        val lastSync by repo.dao.preference("lastSyncAt").collectAsStateWithLifecycle(initialValue = null)
        val syncStatus by repo.dao.preference("lastSyncStatus").collectAsStateWithLifecycle(initialValue = null)
        val inactive by repo.dao.inactiveBooks().collectAsStateWithLifecycle(initialValue = emptyList())
        val scope = rememberCoroutineScope()
        val snackbar = remember { SnackbarHostState() }
        var screen by rememberSaveable { mutableStateOf("Home") }
        var selectedCopyId by rememberSaveable { mutableStateOf<String?>(null) }
        val selectedBook = books.firstOrNull { it.copyId == selectedCopyId }
        val stateHolder = rememberSaveableStateHolder()
        var scanMode by rememberSaveable { mutableStateOf("ADD") }
        var libraryPreset by rememberSaveable { mutableStateOf("") }
        var addIsbn by rememberSaveable { mutableStateOf("") }
        var addTitle by rememberSaveable { mutableStateOf("") }
        var addAuthor by rememberSaveable { mutableStateOf("") }
        var addCover by rememberSaveable { mutableStateOf("") }
        fun openManualAdd(isbn: String = "", title: String = "", author: String = "", cover: String = "") {
            addIsbn = isbn; addTitle = title; addAuthor = author; addCover = cover; screen = "Add"
        }

        fun action(block: suspend () -> Unit) {
            scope.launch {
                try { block(); SheetsSyncWorker.scheduleImmediate(context) } catch (error: Exception) {
                    snackbar.showSnackbar(error.message ?: "That change could not be saved")
                }
            }
        }

        val destinations = listOf("Home", "Library", "Series", "Loans", "Wishlist")
        Scaffold(
            containerColor = MidnightBlack,
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                if (screen in destinations) NavigationBar(containerColor = MidnightBlack, tonalElevation = 0.dp) {
                    destinations.forEach { destination ->
                        val icon = when (destination) {
                            "Home" -> Icons.Outlined.Home
                            "Library" -> Icons.Outlined.MenuBook
                            "Series" -> Icons.Outlined.Layers
                            "Loans" -> Icons.Outlined.SwapHoriz
                            else -> Icons.Outlined.FavoriteBorder
                        }
                        NavigationBarItem(selected = screen == destination, onClick = { screen = destination }, icon = { Icon(icon, destination) }, label = { Text(destination) }, alwaysShowLabel = true,
                            colors = NavigationBarItemDefaults.colors(selectedIconColor = MidnightAmber, selectedTextColor = MidnightAmber, unselectedIconColor = MidnightLavender, unselectedTextColor = MidnightLavender, indicatorColor = MidnightCharcoal))
                    }
                }
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding).background(MidnightBlack)) {
                when (screen) {
                    "Home" -> HomeScreen(books, loans.size, series.sumOf { entry ->
                        val core = seriesRows.filter { it.seriesId == entry.id && it.core }
                        val owned = core.count { it.ownedCopies > 0 }
                        if (entry.totalCore == null) core.size - owned else (entry.totalCore - owned).coerceAtLeast(0)
                    }, pending, lastSync?.value, syncStatus?.value, onTab = { screen = it }, onPreset = { libraryPreset = it; screen = "Library" }, onAdd = { openManualAdd() }, onScan = { scanMode = "LOOKUP"; screen = "Scan" }, onSettings = { screen = "Settings" }, onLocations = { screen = "Locations" })
                    "Library" -> stateHolder.SaveableStateProvider("Library") { LibraryScreen(books, rooms, cases, series, seriesRows, libraryPreset, onPresetConsumed = { libraryPreset = "" }, onBook = { selectedCopyId = it.copyId; screen = "Book" }, onAdd = { openManualAdd() }, onScan = { scanMode = "ADD"; screen = "Scan" }, onLocations = { screen = "Locations" }, dao = repo.dao) }
                    "Series" -> SeriesScreen(series, seriesRows, works, onCreate = { name, total, format -> action { repo.createSeries(name, total, format) } }, onAddWork = { seriesId, title, author, order, core, existingId -> action { repo.addSeriesWork(seriesId, title, author, order, core, existingId) } }, onWishlist = { title, author -> action { repo.addWishlist(title, author, "Medium", "", "") } })
                    "Loans" -> LoansScreen(loans, books, repo.dao, onReturn = { id -> action { repo.returnCopy(id); ReminderScheduler.cancel(context, id) } }, onLend = { screen = "Lend" })
                    "Wishlist" -> WishlistScreen(wishlist, onAdd = { title, author, priority, edition, isbn -> action { repo.addWishlist(title, author, priority, edition, isbn) } })
                    "Book" -> selectedBook?.let { book -> BookScreen(book, books, works, cases, rooms, boxedSets, repo.dao, onLinkWork = { workId -> action { repo.linkEditionWork(book.editionId, workId) } }, onCreateSet = { name -> action { repo.createBoxedSet(book.copyId, name) } }, onAssignSet = { id -> action { repo.assignBoxedSet(book.copyId, id) } }, onBack = { screen = "Library" }, onLend = { screen = "Lend" }, onMove = { screen = "Move" }, onEdit = { screen = "EditCopy" }, onArchive = { reason -> action { repo.setLifecycle(book.copyId, "ARCHIVED", reason); screen = "Library" } }, onTrash = { action { repo.setLifecycle(book.copyId, "TRASH"); screen = "Library" } }) }
                    "EditCopy" -> selectedBook?.let { book -> EditCopyScreen(book, repo.dao, onBack = { screen = "Book" }, onSave = { condition, attributes, notes, cover -> action { repo.updateCopyDetails(book.copyId, condition, attributes, notes, cover); screen = "Library" } }) }
                    "Add" -> AddScreen(cases, rooms, books, addIsbn, addTitle, addAuthor, addCover, onBack = { screen = "Library" }, onSave = { title, author, isbn, format, destination, coverUri, notes -> action { repo.addManual(title, author, isbn, format, destination, coverUri, notes); screen = "Library" } }, onScan = { scanMode = "ADD"; screen = "Scan" })
                    "Locations" -> LocationsScreen(rooms, cases, books, onBack = { screen = "Library" }, onRoom = { name -> action { repo.createRoom(name) } }, onCase = { room, name -> action { repo.createBookcase(room, name) } }, onRename = { id, name -> action { repo.renameBookcase(id, name) } }, onTransfer = { source, target -> action { repo.transferBookcase(source, target) } }, onRetire = { source, target -> action { repo.retireBookcase(source, target) } })
                    "Move" -> selectedBook?.let { book -> MoveScreen(book, cases, rooms, onBack = { screen = "Book" }, onMove = { destination -> action { repo.move(book.copyId, destination); screen = "Library" } }) }
                    "Lend" -> LendScreen(books, borrowers, selectedBook?.copyId, onBack = { screen = "Loans" }, onConfirm = { ids, name, phone, email, due, notes, borrowerId -> action { repo.lend(ids, name, phone, email, due, notes, borrowerId); ReminderScheduler.scheduleActive(context, repo.dao); screen = "Loans" } })
                    "Scan" -> ScanScreen(repo, scanMode, cases, rooms, books, wishlist, seriesRows, onBack = { screen = if (scanMode == "LOOKUP") "Home" else "Library" }, onReview = { sessionId -> libraryPreset = sessionId; screen = "ReviewScan" }, onAddManual = { isbn, title, author, cover -> openManualAdd(isbn, title, author, cover) })
                    "ReviewScan" -> ReviewScanScreen(repo, libraryPreset, books, onBack = { screen = "Library" }, onCommitted = { screen = "Library" })
                    "Settings" -> SettingsScreen(pending, inactive, books, series, seriesRows, backup, driveBackups, sheetsSync, repo.dao, onBack = { screen = "Home" }, onRestore = { action { repo.setLifecycle(it, "ACTIVE") } })
                }
            }
        }
    }
}
