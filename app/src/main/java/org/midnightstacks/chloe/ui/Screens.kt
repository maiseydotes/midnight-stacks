package org.midnightstacks.chloe.ui

import android.content.Intent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import coil.compose.AsyncImage
import org.midnightstacks.chloe.*
import org.midnightstacks.chloe.data.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun PageHeader(title: String, onBack: (() -> Unit)? = null, trailing: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) { Icon(Icons.Outlined.ArrowBack, "Back", tint = MidnightLavender) }
        Text(title, Modifier.weight(1f), color = MidnightLavender, fontSize = 32.sp, fontWeight = FontWeight.Bold, maxLines = 2)
        trailing?.invoke() ?: Text("☾ ✦", color = MidnightLavender, fontSize = 24.sp)
    }
}

@Composable
fun GoldButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(onClick = onClick, modifier = modifier.heightIn(min = 56.dp), enabled = enabled,
        colors = ButtonDefaults.buttonColors(containerColor = MidnightAmber, contentColor = MidnightBlack), shape = RoundedCornerShape(12.dp)) {
        Text(label, fontWeight = FontWeight.Bold, fontSize = 17.sp)
    }
}

@Composable
fun DarkCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val base = modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MidnightCharcoal).border(1.dp, Color(0xFF43404A), RoundedCornerShape(12.dp))
    Column(if (onClick != null) base.clickable(onClick = onClick).padding(16.dp) else base.padding(16.dp), content = content)
}

@Composable
fun Cover(uri: String, title: String, modifier: Modifier = Modifier) {
    var failed by remember(uri) { mutableStateOf(false) }
    Box(modifier.aspectRatio(0.67f).clip(RoundedCornerShape(8.dp)).background(Color(0xFF26202E)).border(1.dp, Color(0xFF4A4053), RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
        if (uri.isNotBlank() && !failed) AsyncImage(model = uri, contentDescription = "Cover of $title", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize(), onError = { failed = true })
        else Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(12.dp)) {
            Text("☾ ✦", color = MidnightAmber, fontSize = 22.sp)
            Spacer(Modifier.height(12.dp))
            Text(title, color = MidnightLavender, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
    }
}

fun BookRow.locationText(): String = borrowerName?.let { "On loan to $it" } ?: if (roomName != null && caseName != null) "$roomName · $caseName" else "Unassigned"
fun BookRow.cover() = coverOverrideUri.ifBlank { coverUri }

@Composable
fun HomeScreen(books: List<BookRow>, loanCount: Int, missingCount: Int, pending: Int, lastSyncAt: String?, syncStatus: String?, onTab: (String) -> Unit, onPreset: (String) -> Unit, onAdd: () -> Unit, onScan: () -> Unit, onSettings: () -> Unit, onLocations: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        item { PageHeader("Chloe’s Library", trailing = { IconButton(onClick = onSettings) { Icon(Icons.Outlined.Settings, "Settings", tint = MidnightLavender) } }) }
        item {
            val time = lastSyncAt?.toLongOrNull()?.let { java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime().format(java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy · h:mm a")) }
            Text(listOfNotNull(time?.let { "Last sync $it" } ?: "Offline library ready", if (pending > 0) "$pending pending" else null, syncStatus?.takeUnless { it == "Synced" }).joinToString(" · "), color = MidnightLavender)
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CountCard(books.size, "Books", Icons.Outlined.AutoStories, Modifier.weight(1f)) { onPreset("all") }
                    CountCard(loanCount, "On loan", Icons.Outlined.SwapHoriz, Modifier.weight(1f)) { onTab("Loans") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CountCard(books.count { it.bookcaseId == null && it.borrowerName == null }, "To shelve", Icons.Outlined.BookmarkBorder, Modifier.weight(1f)) { onPreset("unassigned") }
                    CountCard(missingCount, "Missing volumes", Icons.Outlined.Layers, Modifier.weight(1f)) { onTab("Series") }
                }
            }
        }
        item { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { GoldButton("⌗  Bookstore scan", onScan, Modifier.weight(1f)); GoldButton("＋  Add books", onAdd, Modifier.weight(1f)) } }
        item { TextButton(onClick = onLocations) { Text("Set up a bookcase", color = MidnightLavender) } }
        item { Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text("Recently added", Modifier.weight(1f), color = MidnightLavender, fontSize = 25.sp, fontWeight = FontWeight.Bold); TextButton(onClick = { onTab("Library") }) { Text("View all  ›") } } }
        if (books.isEmpty()) item { DarkCard { Text("Your shelves begin here.", color = MidnightWhite); Text("Add a book or make a bookcase to get started.", color = MidnightLavender) } }
        else item { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { books.take(3).forEach { Cover(it.cover(), it.title, Modifier.weight(1f)) } } }
    }
}

@Composable
private fun CountCard(count: Int, label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) {
    DarkCard(modifier.heightIn(min = 108.dp), onClick) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(icon, null, tint = MidnightLavender, modifier = Modifier.size(32.dp))
            Column { Text(count.toString(), color = MidnightLavender, fontSize = 30.sp, fontWeight = FontWeight.Bold); Text(label, color = MidnightWhite) }
        }
    }
}

@Composable
fun LibraryScreen(books: List<BookRow>, rooms: List<RoomPlace>, cases: List<Bookcase>, series: List<BookSeries>, seriesRows: List<SeriesRow>, preset: String, onPresetConsumed: () -> Unit, onBook: (BookRow) -> Unit, onAdd: () -> Unit, onScan: () -> Unit, onLocations: () -> Unit, dao: LibraryDao) {
    var query by rememberSaveable { mutableStateOf("") }
    var status by rememberSaveable { mutableStateOf("All") }
    var room by rememberSaveable { mutableStateOf("All rooms") }
    var case by rememberSaveable { mutableStateOf("All cases") }
    var format by rememberSaveable { mutableStateOf("All formats") }
    var tag by rememberSaveable { mutableStateOf("All tags") }
    var sort by rememberSaveable { mutableStateOf("Recently added") }
    var descending by rememberSaveable { mutableStateOf(false) }
    var columns by rememberSaveable { mutableIntStateOf(2) }
    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()
    var filtersOpen by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val pref by dao.preference("libraryColumns").collectAsStateWithLifecycle(initialValue = null)
    LaunchedEffect(pref) { pref?.value?.toIntOrNull()?.let { columns = it } }
    LaunchedEffect(preset) { if (preset == "unassigned") { status = "Unassigned"; onPresetConsumed() } }
    val duplicates = books.groupingBy { it.editionId }.eachCount()
    val seriesNames = seriesRows.groupBy { it.workId }.mapValues { (_, memberships) -> memberships.mapNotNull { membership -> series.firstOrNull { it.id == membership.seriesId }?.name }.joinToString(" ") }
    val seriesOrder = seriesRows.groupBy { it.workId }.mapValues { (_, memberships) -> memberships.mapNotNull { it.orderNumber }.minOrNull() ?: Double.MAX_VALUE }
    val shown = books.filter { book ->
        val text = "${book.title} ${book.author} ${seriesNames[book.workId].orEmpty()} ${book.isbn13} ${book.roomName.orEmpty()} ${book.caseName.orEmpty()} ${book.attributes}"
        text.contains(query, true) &&
            (status == "All" || when (status) { "On loan" -> book.borrowerName != null; "Unassigned" -> book.bookcaseId == null && book.borrowerName == null; "Duplicates" -> (duplicates[book.editionId] ?: 0) > 1; else -> book.borrowerName == null && book.bookcaseId != null }) &&
            (room == "All rooms" || book.roomName == room) && (case == "All cases" || book.caseName == case) && (format == "All formats" || book.format == format) && (tag == "All tags" || tag in book.attributes.split('|'))
    }.let { list ->
        val sorted = when (sort) {
            "Title" -> list.sortedBy { it.title.lowercase() }
            "Author" -> list.sortedBy { it.author.substringAfterLast(' ').lowercase() }
            "Series order" -> list.sortedWith(compareBy<BookRow> { seriesNames[it.workId].orEmpty() }.thenBy { seriesOrder[it.workId] ?: Double.MAX_VALUE })
            "Acquired" -> list.sortedBy { it.acquiredAt ?: Long.MAX_VALUE }
            "Publication" -> list.sortedBy { it.publicationDate }
            "Location" -> list.sortedBy { it.locationText() }
            "Genre" -> list.sortedBy { it.genre }
            "Edition" -> list.sortedBy { it.editionName.ifBlank { it.format } }
            "Format" -> list.sortedBy { it.format }
            else -> list.sortedByDescending { it.addedAt }
        }
        if (descending) sorted.reversed() else sorted
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        PageHeader("Library", trailing = { IconButton(onClick = onLocations) { Icon(Icons.Outlined.Place, "Manage rooms and bookcases", tint = MidnightLavender) } })
        OutlinedTextField(value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Title, author, series, ISBN or location") }, leadingIcon = { Icon(Icons.Outlined.Search, null) })
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { filtersOpen = !filtersOpen }) { Icon(Icons.Outlined.FilterList, null); Text("Filters") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { descending = !descending }) { Icon(Icons.Outlined.Sort, null); Text(if (descending) "Reverse" else "Sort") }
            TextButton(onClick = { columns = when (columns) { 2 -> 3; 3 -> 4; 4 -> 1; else -> 2 }; scope.launch { dao.putPreference(Preference("libraryColumns", columns.toString())) } }) { Text(if (columns == 1) "List" else "$columns cols") }
        }
        if (filtersOpen) Column {
            OptionChips(listOf("All", "Shelved", "On loan", "Unassigned", "Duplicates"), status) { status = it }
            OptionChips(listOf("All rooms") + rooms.map { it.name }, room) { room = it }
            OptionChips(listOf("All cases") + cases.map { it.name }, case) { case = it }
            OptionChips(listOf("All formats") + books.map { it.format }.distinct(), format) { format = it }
            OptionChips(listOf("All tags") + books.flatMap { it.attributes.split('|') }.filter { it.isNotBlank() }.distinct().sorted(), tag) { tag = it }
            OptionChips(listOf("Recently added", "Title", "Author", "Series order", "Acquired", "Publication", "Location", "Genre", "Edition", "Format"), sort) { sort = it }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { GoldButton("＋ Add", onAdd, Modifier.weight(1f)); GoldButton("⌗ Scan", onScan, Modifier.weight(1f)) }
        Spacer(Modifier.height(12.dp))
        if (shown.isEmpty()) DarkCard { Text(if (books.isEmpty()) "No books yet. Add your first copy." else "No books match these filters.", color = MidnightLavender) }
        else if (columns == 1) LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(12.dp)) { items(shown, key = { it.copyId }) { book -> BookListItem(book, onBook) } }
        else LazyVerticalGrid(columns = GridCells.Fixed(columns), state = gridState, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            items(shown, key = { it.copyId }) { book -> Column(Modifier.clickable { onBook(book) }) { Cover(book.cover(), book.title, Modifier.fillMaxWidth()); Spacer(Modifier.height(6.dp)); Text(book.title, color = MidnightWhite, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(book.locationText(), color = MidnightLavender, fontSize = 13.sp, maxLines = 2) } }
        }
    }
}

@Composable
private fun OptionChips(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { option -> FilterChip(selected = selected == option, onClick = { onSelect(option) }, label = { Text(option) }) }
    }
}

@Composable
fun BookListItem(book: BookRow, onClick: (BookRow) -> Unit) {
    DarkCard(onClick = { onClick(book) }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Cover(book.cover(), book.title, Modifier.width(70.dp))
            Column(Modifier.weight(1f)) {
                Text(book.title, color = MidnightLavender, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(book.author, color = MidnightWhite)
                Text(book.locationText(), color = MidnightLavender)
            }
            Icon(Icons.Outlined.ChevronRight, null, tint = MidnightLavender)
        }
    }
}

@Composable
fun BookScreen(book: BookRow, books: List<BookRow>, works: List<Work>, cases: List<Bookcase>, rooms: List<RoomPlace>, boxedSets: List<Preference>, dao: LibraryDao, onLinkWork: (String) -> Unit, onCreateSet: (String) -> Unit, onAssignSet: (String?) -> Unit, onBack: () -> Unit, onLend: () -> Unit, onMove: () -> Unit, onEdit: () -> Unit, onArchive: (String) -> Unit, onTrash: () -> Unit) {
    val linked by dao.editionWorks(book.editionId).collectAsStateWithLifecycle(initialValue = emptyList())
    var addingCoveredTitle by remember { mutableStateOf(false) }
    var selectedCoveredTitle by remember { mutableStateOf<String?>(null) }
    var creatingSet by remember { mutableStateOf(false) }
    var joiningSet by remember { mutableStateOf(false) }
    var setName by remember { mutableStateOf("") }
    var selectedSet by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var archiveDialog by remember { mutableStateOf(false) }
    var trashDialog by remember { mutableStateOf(false) }
    var reason by remember { mutableStateOf("Lost") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        PageHeader("Book details", onBack, trailing = { Box { IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "More options") }; DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) { DropdownMenuItem(text = { Text("Archive") }, onClick = { menu = false; archiveDialog = true }); DropdownMenuItem(text = { Text("Move to trash") }, onClick = { menu = false; trashDialog = true }) } } })
        Text(book.title, Modifier.fillMaxWidth(), color = MidnightLavender, fontSize = 27.sp, fontWeight = FontWeight.Bold)
        Text(book.author, color = MidnightLavender, fontSize = 20.sp)
        Spacer(Modifier.height(16.dp))
        Cover(book.cover(), book.title, Modifier.fillMaxWidth(0.72f).align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(22.dp))
        Text("1 physical copy", color = MidnightLavender, fontSize = 23.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        DarkCard {
            Text(book.format + if (book.attributes.isNotBlank()) " · ${book.attributes.replace("|", " · ")}" else "", color = MidnightLavender, fontWeight = FontWeight.Bold)
            Text(book.locationText(), color = MidnightWhite)
            if (book.bookcaseId == null && book.homeBookcaseId != null) {
                val oldCase = cases.firstOrNull { it.id == book.homeBookcaseId }
                val oldRoom = rooms.firstOrNull { it.id == oldCase?.roomId }
                Text("Previous home: ${oldRoom?.name?.let { "$it · " }.orEmpty()}${oldCase?.name ?: "Bookcase no longer active"}", color = MidnightLavender)
            }
            if (book.isbn13.isNotBlank()) Text("ISBN ${book.isbn13}", color = MidnightLavender)
        }
        if (linked.size > 1) {
            Spacer(Modifier.height(12.dp))
            DarkCard { Text("Titles covered by this edition", color = MidnightLavender, fontWeight = FontWeight.Bold); linked.forEach { relation -> Text(works.firstOrNull { it.id == relation.workId }?.title ?: relation.workId, color = MidnightWhite) }; Text("One physical item is counted, even when it covers several works.", color = MidnightLavender) }
        }
        if (works.any { candidate -> linked.none { it.workId == candidate.id } }) TextButton(onClick = { addingCoveredTitle = true }) { Text("Link another title covered by this edition") }
        Spacer(Modifier.height(12.dp))
        book.setId?.let { id ->
            DarkCard {
                Text(boxedSets.firstOrNull { it.key == "setName:$id" }?.value ?: "Boxed set", color = MidnightLavender, fontWeight = FontWeight.Bold)
                Text("${books.count { it.setId == id }} separate physical copies in this set", color = MidnightWhite)
                books.filter { it.setId == id && it.copyId != book.copyId }.forEach { Text(it.title, color = MidnightLavender) }
            }
            TextButton(onClick = { onAssignSet(null) }) { Text("Remove this copy from set") }
        } ?: run {
            TextButton(onClick = { creatingSet = true }) { Text("Start a boxed set with this copy") }
            if (boxedSets.isNotEmpty()) TextButton(onClick = { joiningSet = true }) { Text("Add this copy to an existing set") }
        }
        Spacer(Modifier.height(18.dp))
        OutlinedButton(onClick = onEdit, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Outlined.Edit, null); Text("Edit copy details") }
        Spacer(Modifier.height(8.dp))
        if (book.borrowerName == null) { GoldButton("Lend this copy", onLend, Modifier.fillMaxWidth()); Spacer(Modifier.height(8.dp)); OutlinedButton(onClick = onMove, modifier = Modifier.fillMaxWidth()) { Text("Move copy") } }
        else Text("Return this copy from Loans.", color = MidnightLavender)
        Spacer(Modifier.height(24.dp))
    }
    if (archiveDialog) AlertDialog(onDismissRequest = { archiveDialog = false }, title = { Text("Archive this copy?") }, text = { Column { Text("It will leave active ownership. Resolve any open loan first."); OptionChips(listOf("Lost", "Damaged", "Never returned", "Gifted", "Donated", "Sold"), reason) { reason = it } } }, confirmButton = { TextButton(onClick = { onArchive(reason); archiveDialog = false }) { Text("Archive") } }, dismissButton = { TextButton(onClick = { archiveDialog = false }) { Text("Cancel") } })
    if (trashDialog) AlertDialog(onDismissRequest = { trashDialog = false }, title = { Text("Move to trash?") }, text = { Text("This copy can be restored for 30 days. Resolve any open loan first.") }, confirmButton = { TextButton(onClick = { onTrash(); trashDialog = false }) { Text("Move to trash") } }, dismissButton = { TextButton(onClick = { trashDialog = false }) { Text("Cancel") } })
    if (addingCoveredTitle) AlertDialog(onDismissRequest = { addingCoveredTitle = false }, title = { Text("Link a title") }, text = { Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) { Text("Use this for an omnibus that physically covers another work. It remains one copy.", color = MidnightWhite); works.filter { candidate -> linked.none { it.workId == candidate.id } }.forEach { candidate -> FilterChip(selectedCoveredTitle == candidate.id, onClick = { selectedCoveredTitle = candidate.id }, label = { Text(candidate.title) }) } } }, confirmButton = { TextButton(onClick = { selectedCoveredTitle?.let(onLinkWork); addingCoveredTitle = false; selectedCoveredTitle = null }, enabled = selectedCoveredTitle != null) { Text("Link title") } }, dismissButton = { TextButton(onClick = { addingCoveredTitle = false }) { Text("Cancel") } })
    if (creatingSet) AlertDialog(onDismissRequest = { creatingSet = false }, title = { Text("Create boxed set") }, text = { Column { Text("The wrapper is not counted as another book."); OutlinedTextField(setName, { setName = it }, label = { Text("Set name") }) } }, confirmButton = { TextButton(onClick = { onCreateSet(setName); setName = ""; creatingSet = false }, enabled = setName.isNotBlank()) { Text("Create set") } }, dismissButton = { TextButton(onClick = { creatingSet = false }) { Text("Cancel") } })
    if (joiningSet) AlertDialog(onDismissRequest = { joiningSet = false }, title = { Text("Add to boxed set") }, text = { Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) { boxedSets.forEach { entry -> FilterChip(selectedSet == entry.key.removePrefix("setName:"), onClick = { selectedSet = entry.key.removePrefix("setName:") }, label = { Text(entry.value) }) } } }, confirmButton = { TextButton(onClick = { onAssignSet(selectedSet); selectedSet = null; joiningSet = false }, enabled = selectedSet != null) { Text("Add copy") } }, dismissButton = { TextButton(onClick = { joiningSet = false }) { Text("Cancel") } })
}
