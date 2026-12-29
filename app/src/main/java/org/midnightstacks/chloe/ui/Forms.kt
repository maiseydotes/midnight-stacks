package org.midnightstacks.chloe.ui

import android.content.Intent
import android.app.Activity
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.provider.ContactsContract
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.IntentSenderRequest
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.midnightstacks.chloe.*
import org.midnightstacks.chloe.data.*
import java.time.LocalDate
import java.time.ZoneId
import java.io.File
import java.util.UUID
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.mlkit.vision.common.InputImage
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope

@Composable
fun AddScreen(cases: List<Bookcase>, rooms: List<RoomPlace>, books: List<BookRow>, initialIsbn: String, initialTitle: String, initialAuthor: String, initialCover: String, onBack: () -> Unit, onSave: (String, String, String, String, String?, String, String) -> Unit, onScan: () -> Unit) {
    var title by rememberSaveable(initialIsbn) { mutableStateOf(initialTitle) }
    var author by rememberSaveable(initialIsbn) { mutableStateOf(initialAuthor) }
    var isbn by rememberSaveable(initialIsbn) { mutableStateOf(initialIsbn) }
    var format by rememberSaveable { mutableStateOf("Unknown") }
    var destination by rememberSaveable { mutableStateOf<String?>(null) }
    var notes by rememberSaveable { mutableStateOf("") }
    var coverUri by rememberSaveable(initialIsbn) { mutableStateOf(initialCover) }
    var lookupCover by remember { mutableStateOf("") }
    var isbnResult by remember { mutableStateOf<LookupSuggestion?>(null) }
    var isbnSearching by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var review by remember { mutableStateOf(false) }
    var ocrLines by remember { mutableStateOf<List<String>>(emptyList()) }
    var suggestions by remember { mutableStateOf<List<CatalogSuggestion>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val normalizedIsbn = Isbn.normalize(isbn)
    LaunchedEffect(normalizedIsbn) {
        if (coverUri == lookupCover) coverUri = ""
        lookupCover = ""
        isbnResult = null
        if (normalizedIsbn != null) {
            kotlinx.coroutines.delay(600)
            runCatching { OpenLibrarySearch.lookupIsbn(normalizedIsbn) }.onSuccess { suggestion ->
                isbnResult = suggestion
                lookupCover = suggestion.coverUrl
                if (coverUri.isBlank()) coverUri = suggestion.coverUrl
            }
        }
    }
    val recognizer = remember { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    DisposableEffect(Unit) { onDispose { recognizer.close() } }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) runCatching {
            val directory = File(context.filesDir, "covers").also { it.mkdirs() }
            val target = File(directory, "${UUID.randomUUID()}.jpg")
            context.contentResolver.openInputStream(uri)?.use { input -> target.outputStream().use { output -> input.copyTo(output) } }
            coverUri = target.toURI().toString()
            recognizer.process(InputImage.fromFilePath(context, Uri.fromFile(target))).addOnSuccessListener { result -> ocrLines = result.textBlocks.flatMap { block -> block.lines.map { it.text.trim() } }.filter { it.isNotBlank() }.take(8) }.addOnFailureListener { error = "Text could not be read. Enter title and author manually." }
        }.onFailure { error = "Could not save the cover photo" }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        PageHeader("Add a book", onBack)
        Text("Enter what you know. You can leave the ISBN blank.", color = MidnightLavender)
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Title *") }, singleLine = true)
        OutlinedTextField(author, { author = it }, Modifier.fillMaxWidth(), label = { Text("Author") }, singleLine = true)
        OutlinedTextField(isbn, { isbn = it }, Modifier.fillMaxWidth(), label = { Text("ISBN-10 or ISBN-13") }, singleLine = true)
        TextButton(onClick = {
            val value = normalizedIsbn
            if (value == null) error = "Enter a valid ISBN first"
            else context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.amazon.com/s?k=${Uri.encode(value)}&i=stripbooks")))
        }) { Text("1 · Search Amazon for this ISBN") }
        Text("To use an Amazon cover, save its image from the product page, then choose it below.", color = MidnightLavender)
        TextButton(onClick = {
            val value = normalizedIsbn
            if (value == null) error = "Enter a valid ISBN first"
            else scope.launch {
                isbnSearching = true
                runCatching { OpenLibrarySearch.lookupIsbn(value) }.onSuccess { suggestion ->
                    isbnResult = suggestion
                    lookupCover = suggestion.coverUrl
                    if (coverUri.isBlank()) coverUri = suggestion.coverUrl
                    if (suggestion.title.isBlank() && suggestion.coverUrl.isBlank()) error = "No free catalog match or cover found. Enter details manually."
                }.onFailure { error = "Free catalog lookup unavailable. You can still add manually." }
                isbnSearching = false
            }
        }) { Text(if (isbnSearching) "Looking up ISBN…" else "2 · Import ISBN details and cover") }
        isbnResult?.let { candidate ->
            if (candidate.title.isNotBlank() || candidate.coverUrl.isNotBlank()) DarkCard {
                if (candidate.coverUrl.isNotBlank()) Cover(candidate.coverUrl, candidate.title.ifBlank { "ISBN cover" }, Modifier.width(100.dp))
                Text(candidate.title.ifBlank { "Cover found; title not listed" }, color = MidnightLavender)
                if (candidate.author.isNotBlank()) Text(candidate.author, color = MidnightWhite)
                if (candidate.publisher.isNotBlank()) Text("${candidate.publisher} · ${candidate.publicationDate}", color = MidnightLavender)
                Text("Source: Open Library. Check the edition before using.", color = MidnightLavender)
                TextButton(onClick = { if (candidate.title.isNotBlank()) title = candidate.title; if (candidate.author.isNotBlank()) author = candidate.author; if (candidate.coverUrl.isNotBlank() && (coverUri.isBlank() || coverUri == lookupCover)) coverUri = candidate.coverUrl }) { Text("Use these catalog details") }
            }
        }
        TextButton(onClick = { if (title.isNotBlank() || author.isNotBlank()) scope.launch { searching = true; runCatching { OpenLibrarySearch.search(title, author) }.onSuccess { suggestions = it; if (it.isEmpty()) error = "No catalog match found" }.onFailure { error = "Catalog search unavailable. You can still add manually." }; searching = false } }) { Text(if (searching) "Searching…" else "Search free catalog") }
        suggestions.forEach { candidate -> DarkCard(onClick = { title = candidate.title; author = candidate.author; if (coverUri.isBlank()) coverUri = candidate.coverUrl; suggestions = emptyList() }) { Text(candidate.title, color = MidnightLavender); Text(candidate.author, color = MidnightWhite); Text("Use title and author; verify this edition’s ISBN yourself", color = MidnightLavender) }; Spacer(Modifier.height(6.dp)) }
        if (ocrLines.isNotEmpty()) DarkCard { Text("Text found on photo — check before using", color = MidnightLavender); ocrLines.forEachIndexed { index, line -> Row { Text(line, Modifier.weight(1f), color = MidnightWhite); TextButton(onClick = { if (index == 0) title = line else author = line }) { Text(if (index == 0) "Use as title" else "Use as author") } } } }
        Text("Format", color = MidnightLavender, modifier = Modifier.padding(top = 16.dp))
        ChoiceRow(listOf("Unknown", "Hardcover", "Paperback", "Other"), format) { format = it }
        Text("Bookcase", color = MidnightLavender, modifier = Modifier.padding(top = 16.dp))
        ChoiceRow(listOf("Unassigned") + cases.map { place -> "${rooms.firstOrNull { it.id == place.roomId }?.name ?: "Room"} · ${place.name}" },
            destination?.let { id -> cases.indexOfFirst { it.id == id }.takeIf { it >= 0 }?.let { index -> "${rooms.firstOrNull { it.id == cases[index].roomId }?.name ?: "Room"} · ${cases[index].name}" } } ?: "Unassigned") { selected ->
            destination = if (selected == "Unassigned") null else cases.firstOrNull { place -> selected.endsWith("· ${place.name}") }?.id
        }
        OutlinedTextField(notes, { notes = it }, Modifier.fillMaxWidth(), label = { Text("Personal notes") }, minLines = 2)
        TextButton(onClick = { photoPicker.launch("image/*") }) { Text(if (coverUri.isEmpty()) "Choose saved edition cover or take photo" else "Replace edition cover with saved image or photo") }
        if (coverUri.isNotEmpty()) Cover(coverUri, title.ifBlank { "Cover preview" }, Modifier.width(120.dp))
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        Spacer(Modifier.height(20.dp))
        GoldButton("Review and add copy", onClick = {
            error = when { title.isBlank() -> "Enter a title"; isbn.isNotBlank() && Isbn.normalize(isbn) == null -> "Invalid ISBN check digit"; else -> "" }
            if (error.isEmpty()) review = true
        }, modifier = Modifier.fillMaxWidth())
        TextButton(onClick = onScan) { Text("Scan several books instead") }
    }
    if (review) {
        val normalized = Isbn.normalize(isbn).orEmpty()
        val exact = books.filter { normalized.isNotEmpty() && it.isbn13 == normalized }
        val alternate = books.filter { it.title.equals(title, true) && it.isbn13 != normalized }
        AlertDialog(onDismissRequest = { review = false }, title = { Text("Add this physical copy?") }, text = { Text("$title · $format\nISBN: ${normalized.ifBlank { "Not recorded" }}\nLocation: ${cases.firstOrNull { it.id == destination }?.name ?: "Unassigned"}\n${exact.size} exact ${if (exact.size == 1) "copy" else "copies"} owned; ${alternate.size} other edition ${if (alternate.size == 1) "copy" else "copies"} owned.\nQuantity after: ${exact.size + 1} exact copies.") }, confirmButton = { TextButton(onClick = { onSave(title, author, isbn, format, destination, coverUri, notes); review = false }) { Text("Add copy") } }, dismissButton = { TextButton(onClick = { review = false }) { Text("Cancel") } })
    }
}

@Composable
private fun ChoiceRow(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { value -> FilterChip(selected = selected == value, onClick = { onSelect(value) }, label = { Text(value) }) }
    }
}

@Composable
fun LocationsScreen(rooms: List<RoomPlace>, cases: List<Bookcase>, books: List<BookRow>, onBack: () -> Unit, onRoom: (String) -> Unit, onCase: (String, String) -> Unit, onRename: (String, String) -> Unit, onTransfer: (String, String?) -> Unit, onRetire: (String, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var printCases by remember { mutableStateOf<List<Bookcase>>(emptyList()) }
    var printMessage by remember { mutableStateOf("") }
    val createPdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) scope.launch { runCatching { withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.use { BookcaseLabels.writePdf(printCases, rooms, it) } ?: error("Unable to create PDF") } }.onSuccess { printMessage = "QR labels saved" }.onFailure { printMessage = it.message ?: "Could not save labels" } }
    }
    var roomName by rememberSaveable { mutableStateOf("") }
    var caseName by rememberSaveable { mutableStateOf("") }
    var selectedRoom by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<Bookcase?>(null) }
    var changing by remember { mutableStateOf<Pair<Bookcase, Boolean>?>(null) }
    var newDestination by remember { mutableStateOf<String?>(null) }
    var rename by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        PageHeader("Rooms & bookcases", onBack)
        Text("Give every bookcase a stable home.", color = MidnightLavender)
        if (cases.isNotEmpty()) OutlinedButton(onClick = { printCases = cases; createPdf.launch("midnight-stacks-bookcases.pdf") }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Outlined.QrCode, null); Text("Print all QR labels") }
        if (printMessage.isNotBlank()) Text(printMessage, color = MidnightLavender)
        OutlinedTextField(roomName, { roomName = it }, Modifier.fillMaxWidth(), label = { Text("New room") }, singleLine = true)
        GoldButton("Create room", { if (roomName.isNotBlank()) { onRoom(roomName); roomName = "" } }, Modifier.fillMaxWidth(), roomName.isNotBlank())
        Spacer(Modifier.height(16.dp))
        if (rooms.isNotEmpty()) {
            Text("Choose a room", color = MidnightLavender)
            ChoiceRow(rooms.map { it.name }, rooms.firstOrNull { it.id == selectedRoom }?.name ?: "") { name -> selectedRoom = rooms.firstOrNull { it.name == name }?.id }
            OutlinedTextField(caseName, { caseName = it }, Modifier.fillMaxWidth(), label = { Text("New bookcase") }, singleLine = true)
            GoldButton("Create bookcase", { selectedRoom?.let { onCase(it, caseName); caseName = "" } }, Modifier.fillMaxWidth(), selectedRoom != null && caseName.isNotBlank())
        }
        Spacer(Modifier.height(18.dp))
        rooms.forEach { room ->
            Text(room.name, color = MidnightLavender, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 8.dp))
            cases.filter { it.roomId == room.id }.forEach { place ->
                DarkCard { Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Outlined.AutoStories, null, tint = MidnightLavender); Spacer(Modifier.width(10.dp)); Text(place.name, Modifier.weight(1f), color = MidnightWhite); IconButton(onClick = { printCases = listOf(place); createPdf.launch("${room.name}-${place.name}.pdf") }) { Icon(Icons.Outlined.QrCode, "Save QR label", tint = MidnightLavender) }; IconButton(onClick = { editing = place; rename = place.name }) { Icon(Icons.Outlined.Edit, "Rename", tint = MidnightLavender) } }; Row { TextButton(onClick = { changing = place to false; newDestination = null }) { Text("Transfer contents") }; TextButton(onClick = { changing = place to true; newDestination = null }) { Text("Remove case") } } }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
    editing?.let { place -> AlertDialog(onDismissRequest = { editing = null }, title = { Text("Rename bookcase") }, text = { OutlinedTextField(rename, { rename = it }, label = { Text("Name") }) }, confirmButton = { TextButton(onClick = { if (rename.isNotBlank()) { onRename(place.id, rename); editing = null } }) { Text("Save") } }, dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } }) }
    changing?.let { (source, remove) ->
        val affected = books.count { it.bookcaseId == source.id && it.borrowerName == null }
        val choices = cases.filter { it.id != source.id }
        AlertDialog(onDismissRequest = { changing = null }, title = { Text(if (remove) "Remove bookcase?" else "Transfer contents?") }, text = { Column { Text("$affected shelved ${if (affected == 1) "copy" else "copies"} will move from ${source.name}. Loaned copies stay in loan history."); ChoiceRow(listOf("Unassigned") + choices.map { "${rooms.firstOrNull { room -> room.id == it.roomId }?.name} · ${it.name}" }, newDestination?.let { id -> choices.firstOrNull { it.id == id }?.let { "${rooms.firstOrNull { room -> room.id == it.roomId }?.name} · ${it.name}" } } ?: "Unassigned") { choice -> newDestination = if (choice == "Unassigned") null else choices.firstOrNull { choice.endsWith("· ${it.name}") }?.id } } }, confirmButton = { TextButton(onClick = { if (remove) onRetire(source.id, newDestination) else onTransfer(source.id, newDestination); changing = null }) { Text(if (remove) "Remove" else "Transfer") } }, dismissButton = { TextButton(onClick = { changing = null }) { Text("Cancel") } })
    }
}

@Composable
fun MoveScreen(book: BookRow, cases: List<Bookcase>, rooms: List<RoomPlace>, onBack: () -> Unit, onMove: (String?) -> Unit) {
    var destination by rememberSaveable { mutableStateOf<String?>(book.bookcaseId) }
    var review by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        PageHeader("Move a copy", onBack)
        Text(book.title, color = MidnightLavender, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("Current: ${book.locationText()}", color = MidnightWhite)
        Spacer(Modifier.height(16.dp))
        Text("Destination", color = MidnightLavender)
        ChoiceRow(listOf("Unassigned") + cases.map { place -> "${rooms.firstOrNull { it.id == place.roomId }?.name} · ${place.name}" }, destination?.let { id -> cases.firstOrNull { it.id == id }?.let { "${rooms.firstOrNull { room -> room.id == it.roomId }?.name} · ${it.name}" } } ?: "Unassigned") { choice ->
            destination = if (choice == "Unassigned") null else cases.firstOrNull { choice.endsWith("· ${it.name}") }?.id
        }
        Spacer(Modifier.height(24.dp))
        GoldButton("Review move", { review = true }, Modifier.fillMaxWidth(), book.borrowerName == null)
        if (book.borrowerName != null) Text("Return this loan before moving the copy.", color = MaterialTheme.colorScheme.error)
    }
    if (review) AlertDialog(onDismissRequest = { review = false }, title = { Text("Move this copy?") }, text = { Text("${book.title}\nFrom: ${book.locationText()}\nTo: ${cases.firstOrNull { it.id == destination }?.name ?: "Unassigned"}") }, confirmButton = { TextButton(onClick = { onMove(destination); review = false }) { Text("Move") } }, dismissButton = { TextButton(onClick = { review = false }) { Text("Cancel") } })
}

@Composable
fun LoansScreen(loans: List<Loan>, books: List<BookRow>, dao: LibraryDao, onReturn: (String) -> Unit, onLend: () -> Unit) {
    val borrowers by dao.borrowers().collectAsStateWithLifecycle(initialValue = emptyList())
    val history by dao.loanHistory().collectAsStateWithLifecycle(initialValue = emptyList())
    var returning by remember { mutableStateOf<Loan?>(null) }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        PageHeader("Loans")
        GoldButton("Lend books", onLend, Modifier.fillMaxWidth())
        Spacer(Modifier.height(16.dp))
        if (loans.isEmpty()) DarkCard { Text("No books are on loan.", color = MidnightLavender) }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(loans, key = { it.id }) { loan ->
                val book = books.firstOrNull { it.copyId == loan.copyId }
                DarkCard(onClick = { returning = loan }) {
                    Text(book?.title ?: "Copy ${loan.copyId.take(8)}", color = MidnightLavender, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text("Lent to ${borrowers.firstOrNull { it.id == loan.borrowerId }?.name ?: "Borrower"}", color = MidnightWhite)
                    Text(loan.dueAt?.let { "Due ${LocalDate.ofEpochDay(it / 86400000)}" } ?: "No due date", color = MidnightLavender)
                    Text("Tap to return", color = MidnightAmber)
                }
            }
            if (history.isNotEmpty()) item { Text("Loan history", color = MidnightLavender, fontSize = 22.sp, modifier = Modifier.padding(top = 18.dp)) }
            items(history, key = { it.id }) { loan -> DarkCard { Text("Copy ${loan.copyId.take(8)} · returned", color = MidnightWhite) } }
        }
    }
    returning?.let { loan -> AlertDialog(onDismissRequest = { returning = null }, title = { Text("Return this copy?") }, text = { Text("Its placement will become Unassigned. The previous bookcase stays in loan history.") }, confirmButton = { TextButton(onClick = { onReturn(loan.copyId); returning = null }) { Text("Return") } }, dismissButton = { TextButton(onClick = { returning = null }) { Text("Cancel") } }) }
}

@Composable
fun LendScreen(books: List<BookRow>, borrowers: List<Borrower>, initialCopyId: String?, onBack: () -> Unit, onConfirm: (List<String>, String, String, String, Long?, String, String?) -> Unit) {
    var selected by remember { mutableStateOf(initialCopyId?.let { setOf(it) } ?: emptySet()) }
    var borrower by rememberSaveable { mutableStateOf("") }
    var existingBorrowerId by rememberSaveable { mutableStateOf<String?>(null) }
    var phone by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var due by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    var review by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val context = LocalContext.current
    var notificationsAllowed by remember { mutableStateOf(Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notificationsAllowed = it }
    val pickContact = rememberLauncherForActivityResult(ActivityResultContracts.PickContact()) { uri ->
        if (uri != null) runCatching {
            context.contentResolver.query(uri, arrayOf(ContactsContract.Contacts.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) { borrower = cursor.getString(0).orEmpty(); existingBorrowerId = null }
            }
        }.onFailure { error = "Could not read the selected contact. Enter a name manually." }
    }
    val available = books.filter { it.borrowerName == null }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        PageHeader("Review loan", onBack)
        if (borrowers.isNotEmpty()) { Text("Saved borrowers", color = MidnightLavender); ChoiceRow(listOf("New borrower") + borrowers.map { it.name }, borrowers.firstOrNull { it.id == existingBorrowerId }?.name ?: "New borrower") { choice -> val found = borrowers.firstOrNull { it.name == choice }; existingBorrowerId = found?.id; borrower = found?.name.orEmpty(); phone = found?.phone.orEmpty(); email = found?.email.orEmpty() } }
        OutlinedTextField(borrower, { borrower = it; existingBorrowerId = null }, Modifier.fillMaxWidth(), label = { Text("Borrower *") })
        Row { TextButton(onClick = { pickContact.launch(null) }) { Text("Choose one contact") } }
        OutlinedTextField(phone, { phone = it; existingBorrowerId = null }, Modifier.fillMaxWidth(), label = { Text("Phone (optional)") })
        OutlinedTextField(email, { email = it; existingBorrowerId = null }, Modifier.fillMaxWidth(), label = { Text("Email (optional)") })
        OutlinedTextField(due, { due = it }, Modifier.fillMaxWidth(), label = { Text("Due date (optional, YYYY-MM-DD)") })
        if (due.isNotBlank() && !notificationsAllowed) { Text("Notifications are off. The due date will be saved without a reminder.", color = MidnightLavender); TextButton(onClick = { if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text("Enable due reminders") } }
        OutlinedTextField(notes, { notes = it }, Modifier.fillMaxWidth(), label = { Text("Condition & notes") })
        Spacer(Modifier.height(12.dp))
        Text("Select actual copies", color = MidnightLavender, fontSize = 20.sp)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(available, key = { it.copyId }) { book ->
                DarkCard(onClick = { selected = if (book.copyId in selected) selected - book.copyId else selected + book.copyId }) {
                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(book.copyId in selected, onCheckedChange = { selected = if (it) selected + book.copyId else selected - book.copyId }); Column { Text(book.title, color = MidnightLavender); Text("${book.format} · ${book.locationText()}", color = MidnightWhite) } }
                }
            }
        }
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        GoldButton("Review ${selected.size} ${if (selected.size == 1) "copy" else "copies"}", {
            error = when { borrower.isBlank() -> "Enter a borrower"; selected.isEmpty() -> "Select a copy"; due.isNotBlank() && runCatching { LocalDate.parse(due) }.isFailure -> "Use YYYY-MM-DD for the due date"; else -> "" }
            if (error.isEmpty()) review = true
        }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
    }
    if (review) AlertDialog(onDismissRequest = { review = false }, title = { Text("Confirm loan") }, text = { Text("${selected.size} ${if (selected.size == 1) "copy" else "copies"} will be lent to $borrower. ${if (due.isBlank()) "No due date." else "Due $due."}") }, confirmButton = { TextButton(onClick = { onConfirm(selected.toList(), borrower, phone, email, due.takeIf { it.isNotBlank() }?.let { LocalDate.parse(it).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() }, notes, existingBorrowerId); review = false }) { Text("Confirm loan") } }, dismissButton = { TextButton(onClick = { review = false }) { Text("Cancel") } })
}

@Composable
fun SeriesScreen(series: List<BookSeries>, rows: List<SeriesRow>, works: List<Work>, onCreate: (String, Int?, String) -> Unit, onAddWork: (String, String, String, Double?, Boolean, String?) -> Unit, onWishlist: (String, String) -> Unit) {
    var adding by remember { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var total by rememberSaveable { mutableStateOf("") }
    var format by rememberSaveable { mutableStateOf("") }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    var addingTo by remember { mutableStateOf<BookSeries?>(null) }
    var workTitle by rememberSaveable { mutableStateOf("") }
    var workAuthor by rememberSaveable { mutableStateOf("") }
    var order by rememberSaveable { mutableStateOf("") }
    var core by rememberSaveable { mutableStateOf(true) }
    var existing by rememberSaveable { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        PageHeader("Series")
        GoldButton("＋ Create series", { adding = true }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(16.dp))
        if (series.isEmpty()) DarkCard { Text("No series yet. Add one to track the titles you want.", color = MidnightLavender) }
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) { items(series, key = { it.id }) { entry ->
            val members = rows.filter { it.seriesId == entry.id }
            val main = members.filter { it.core }
            val owned = main.count { it.ownedCopies > 0 }
            val matching = main.count { it.matchingCopies > 0 }
            DarkCard(onClick = { expanded = if (expanded == entry.id) null else entry.id }) {
                Text(entry.name, color = MidnightLavender, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text(entry.totalCore?.let { "$owned/$it main titles owned" } ?: "$owned known main titles owned · length unknown", color = MidnightWhite)
                entry.totalCore?.takeIf { it > 0 }?.let { LinearProgressIndicator(progress = { owned.toFloat().div(it).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), color = MidnightLavender) }
                if (entry.preferredFormat.isNotBlank()) Text(entry.totalCore?.let { "$matching/$it matching ${entry.preferredFormat}" } ?: "$matching matching ${entry.preferredFormat}", color = MidnightLavender)
                if (expanded == entry.id) {
                    Spacer(Modifier.height(12.dp))
                    if (members.isEmpty()) Text("Add a known title or a missing volume.", color = MidnightLavender)
                    members.forEach { member ->
                        HorizontalDivider(color = Color(0xFF55515D))
                        Text("${member.orderNumber?.toString() ?: "?"}. ${member.title}", color = MidnightLavender, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                        Text("${if (member.ownedCopies > 0) "Owned" else "Missing"} · ${if (member.core) "Main title" else "Optional companion"}", color = MidnightWhite)
                        if (member.ownedCopies == 0) TextButton(onClick = { onWishlist(member.title, member.author) }) { Text("＋ Wishlist") }
                    }
                    if (entry.totalCore != null && main.size < entry.totalCore) Text("${entry.totalCore - main.size} main titles have not been named yet.", color = MidnightLavender)
                    if (entry.totalCore != null && owned >= entry.totalCore) Text("The prophecy is fulfilled.", color = MidnightAmber)
                    TextButton(onClick = { addingTo = entry }) { Text("＋ Add series title") }
                }
            }
        } }
    }
    if (adding) AlertDialog(onDismissRequest = { adding = false }, title = { Text("Create series") }, text = { Column { OutlinedTextField(name, { name = it }, label = { Text("Series name") }); OutlinedTextField(total, { total = it }, label = { Text("Known main volumes (optional)") }); OutlinedTextField(format, { format = it }, label = { Text("Preferred format (optional)") }) } }, confirmButton = { TextButton(onClick = { if (name.isNotBlank()) { onCreate(name, total.toIntOrNull(), format); adding = false; name = "" } }) { Text("Create") } }, dismissButton = { TextButton(onClick = { adding = false }) { Text("Cancel") } })
    addingTo?.let { entry -> AlertDialog(onDismissRequest = { addingTo = null }, title = { Text("Add title to ${entry.name}") }, text = { Column { if (works.isNotEmpty()) { Text("Use a title already in your library", color = MidnightLavender); ChoiceRow(listOf("New title") + works.map { it.title }, works.firstOrNull { it.id == existing }?.title ?: "New title") { choice -> existing = works.firstOrNull { it.title == choice }?.id } }; if (existing == null) { OutlinedTextField(workTitle, { workTitle = it }, label = { Text("Title") }); OutlinedTextField(workAuthor, { workAuthor = it }, label = { Text("Author") }) }; OutlinedTextField(order, { order = it }, label = { Text("Order (e.g. 0.5 or 3)") }); Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(core, { core = it }); Text("Main title") } } }, confirmButton = { TextButton(onClick = { if (existing != null || workTitle.isNotBlank()) { onAddWork(entry.id, workTitle, workAuthor, order.toDoubleOrNull(), core, existing); addingTo = null; workTitle = ""; workAuthor = ""; existing = null } }) { Text("Add") } }, dismissButton = { TextButton(onClick = { addingTo = null }) { Text("Cancel") } }) }
}

@Composable
fun WishlistScreen(wishes: List<Wish>, onAdd: (String, String, String, String, String) -> Unit) {
    var adding by remember { mutableStateOf(false) }
    var title by rememberSaveable { mutableStateOf("") }
    var author by rememberSaveable { mutableStateOf("") }
    var priority by rememberSaveable { mutableStateOf("Someday") }
    var edition by rememberSaveable { mutableStateOf("") }
    var isbn by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf(setOf<String>()) }
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        PageHeader("Wishlist")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { GoldButton("＋ Add wish", { adding = true }, Modifier.weight(1f)); OutlinedButton(onClick = { val text = wishes.filter { it.id in selected }.joinToString("\n") { "${it.title} — ${it.author.ifBlank { "author unknown" }}; ${it.preferredEdition.ifBlank { "edition open" }}; ISBN ${it.isbn.ifBlank { "unknown" }}" }; context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share selected wishes")) }, enabled = selected.isNotEmpty()) { Icon(Icons.Outlined.Share, null); Text("Share ${selected.size}") } }
        Spacer(Modifier.height(16.dp))
        if (wishes.isEmpty()) DarkCard { Text("Your wishlist is empty.", color = MidnightLavender) }
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) { items(wishes, key = { it.id }) { wish -> DarkCard(onClick = { selected = if (wish.id in selected) selected - wish.id else selected + wish.id }) { Row { Checkbox(wish.id in selected, onCheckedChange = { selected = if (it) selected + wish.id else selected - wish.id }); Column { Text(wish.title, color = MidnightLavender, fontSize = 20.sp, fontWeight = FontWeight.Bold); Text(wish.author, color = MidnightWhite); Text("${wish.priority} · ${wish.preferredEdition.ifBlank { "Any edition" }}", color = MidnightLavender) } } } } }
    }
    if (adding) AlertDialog(onDismissRequest = { adding = false }, title = { Text("Add to wishlist") }, text = { Column { OutlinedTextField(title, { title = it }, label = { Text("Title") }); OutlinedTextField(author, { author = it }, label = { Text("Author") }); ChoiceRow(listOf("High", "Medium", "Someday"), priority) { priority = it }; OutlinedTextField(edition, { edition = it }, label = { Text("Preferred edition") }); OutlinedTextField(isbn, { isbn = it }, label = { Text("ISBN if known") }) } }, confirmButton = { TextButton(onClick = { if (title.isNotBlank() && (isbn.isBlank() || Isbn.normalize(isbn) != null)) { onAdd(title, author, priority, edition, isbn); title = ""; adding = false } }) { Text("Add") } }, dismissButton = { TextButton(onClick = { adding = false }) { Text("Cancel") } })
}

@Composable
fun SettingsScreen(pending: Int, inactive: List<InactiveRow>, books: List<BookRow>, series: List<BookSeries>, seriesRows: List<SeriesRow>, backup: PortableBackup, drive: GoogleDriveBackups, sheets: SheetsSync, dao: LibraryDao, onBack: () -> Unit, onRestore: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val authorizationClient = remember { Identity.getAuthorizationClient(context) }
    var token by remember { mutableStateOf<String?>(null) }
    var driveFiles by remember { mutableStateOf<List<DriveSnapshot>>(emptyList()) }
    val lastBackup by dao.preference("lastBackupName").collectAsStateWithLifecycle(initialValue = null)
    val backupStatus by dao.preference("backupStatus").collectAsStateWithLifecycle(initialValue = null)
    val sheetId by dao.preference("googleSheetId").collectAsStateWithLifecycle(initialValue = null)
    val lastSync by dao.preference("lastSyncAt").collectAsStateWithLifecycle(initialValue = null)
    val paused by dao.preference("syncPaused").collectAsStateWithLifecycle(initialValue = null)
    val sheetSetup by dao.preference("sheetSetup").collectAsStateWithLifecycle(initialValue = null)
    val conflicts by dao.conflicts().collectAsStateWithLifecycle(initialValue = emptyList())
    var reconnectId by rememberSaveable { mutableStateOf("") }
    var backupMessage by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<BackupPreview?>(null) }
    fun connected(value: String?) {
        if (value.isNullOrBlank()) { backupMessage = "Google did not grant Drive access"; return }
        scope.launch { runCatching { drive.verifyAccount(value); drive.list(value) }.onSuccess { token = value; driveFiles = it; backupMessage = "Google Drive connected"; MonthlyBackupWorker.schedule(context) }.onFailure { backupMessage = it.message ?: "Google connection failed" } }
    }
    val authorizationResult = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) runCatching { authorizationClient.getAuthorizationResultFromIntent(result.data!!).accessToken }.onSuccess { connected(it) }.onFailure { backupMessage = it.message ?: "Google authorization failed" }
        else backupMessage = "Google connection was cancelled"
    }
    fun connectGoogle() {
        val request = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/drive.file"))).build()
        authorizationClient.authorize(request).addOnSuccessListener { result ->
            if (result.hasResolution()) runCatching { authorizationResult.launch(IntentSenderRequest.Builder(requireNotNull(result.pendingIntent).intentSender).build()) }.onFailure { backupMessage = it.message ?: "Could not open Google authorization" }
            else connected(result.accessToken)
        }.addOnFailureListener { backupMessage = it.message ?: "Google authorization unavailable" }
    }
    val createDocument = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) scope.launch { runCatching { context.contentResolver.openOutputStream(uri)?.use { backup.write(it) } ?: error("Unable to open backup destination") }.onSuccess { backupMessage = "Backup saved" }.onFailure { backupMessage = it.message ?: "Backup failed" } }
    }
    val createJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch { runCatching { context.contentResolver.openOutputStream(uri)?.use { backup.writeJson(it) } ?: error("Unable to create JSON") }.onSuccess { backupMessage = "JSON exported; use the ZIP backup for photos" }.onFailure { backupMessage = it.message ?: "Export failed" } }
    }
    val createCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) scope.launch { runCatching { context.contentResolver.openOutputStream(uri)?.use { backup.writeCsv(it) } ?: error("Unable to create CSV") }.onSuccess { backupMessage = "Active inventory CSV exported" }.onFailure { backupMessage = it.message ?: "Export failed" } }
    }
    val openDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { runCatching { context.contentResolver.openInputStream(uri)?.let { backup.prepare(it) } ?: error("Unable to read backup") }.onSuccess { preview = it }.onFailure { backupMessage = it.message ?: "Invalid backup" } }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        PageHeader("Settings", onBack)
        DarkCard { Text("Local library", color = MidnightLavender, fontSize = 20.sp); Text("$pending changes awaiting Google setup", color = MidnightWhite) }
        Spacer(Modifier.height(12.dp))
        DarkCard {
            Text("Google Drive backups", color = MidnightLavender, fontSize = 20.sp)
            Text(if (token == null) "Not connected in this session" else "Connected", color = MidnightWhite)
            lastBackup?.value?.let { Text("Last backup: $it", color = MidnightLavender) }
            backupStatus?.value?.let { Text(it, color = MidnightLavender) }
            TextButton(onClick = ::connectGoogle) { Text(if (token == null) "Connect Google account" else "Reconnect Google") }
            if (token != null) {
                TextButton(onClick = { token?.let { access -> scope.launch { runCatching { drive.backup(access, monthly = false) }.onSuccess { backupMessage = "Backup uploaded: ${it.name}"; driveFiles = drive.list(access) }.onFailure { backupMessage = it.message ?: "Drive backup failed" } } } }) { Text("Back up to Drive now") }
                TextButton(onClick = { token?.let { access -> scope.launch { runCatching { drive.backup(access, monthly = true) }.onSuccess { backupMessage = "Monthly snapshot: ${it.name}"; driveFiles = drive.list(access) }.onFailure { backupMessage = it.message ?: "Monthly backup failed" } } } }) { Text("Check monthly backup") }
                driveFiles.forEach { file -> TextButton(onClick = { token?.let { access -> scope.launch { runCatching { drive.download(access, file.id) }.onSuccess { preview = it }.onFailure { backupMessage = it.message ?: "Could not open Drive backup" } } } }) { Text("Restore ${file.name}") } }
            }
        }
        Spacer(Modifier.height(12.dp))
        DarkCard {
            Text("Google Sheets sync", color = MidnightLavender, fontSize = 20.sp)
            Text(sheetId?.value?.let { "Connected spreadsheet: $it" } ?: "No spreadsheet connected", color = MidnightWhite)
            lastSync?.value?.let { Text("Last successful sync: ${java.time.Instant.ofEpochMilli(it.toLong()).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime()}", color = MidnightLavender) }
            if (paused?.value == "true") Text("Sync paused after restore. Review the live spreadsheet, then reconnect it below.", color = MidnightAmber)
            if (sheetSetup?.value == "pending") Text("Spreadsheet creation was interrupted. Retry setup before syncing.", color = MidnightAmber)
            if (token != null) {
                if (sheetId == null) TextButton(onClick = { token?.let { access -> scope.launch { runCatching { sheets.createNew(access) }.onSuccess { backupMessage = "Private spreadsheet created and synced" }.onFailure { backupMessage = it.message ?: "Spreadsheet setup failed" } } } }) { Text("Create private spreadsheet") }
                if (sheetSetup?.value == "pending") TextButton(onClick = { token?.let { access -> scope.launch { runCatching { sheets.retrySetup(access) }.onSuccess { backupMessage = "Spreadsheet setup completed" }.onFailure { backupMessage = it.message ?: "Setup retry failed" } } } }) { Text("Retry spreadsheet setup") }
                OutlinedTextField(reconnectId, { reconnectId = it }, Modifier.fillMaxWidth(), label = { Text("Existing spreadsheet ID") }, singleLine = true)
                TextButton(onClick = { token?.let { access -> scope.launch { runCatching { sheets.reconnect(access, reconnectId.trim()) }.onSuccess { backupMessage = "Spreadsheet reconnected and synced" }.onFailure { backupMessage = it.message ?: "Reconnect failed" } } } }, enabled = reconnectId.isNotBlank()) { Text("Reconnect or restore sheet") }
                if (sheetId != null && paused?.value != "true" && sheetSetup?.value != "pending") GoldButton("Sync now", { token?.let { access -> scope.launch { runCatching { sheets.sync(access) }.onSuccess { backupMessage = "Synced: ${it.uploaded} rows written, ${it.downloaded} local changes, ${it.unresolved} conflicts" }.onFailure { backupMessage = it.message ?: "Sync failed" } } } }, Modifier.fillMaxWidth())
            }
            if (conflicts.isNotEmpty()) {
                Text("${conflicts.size} conflicts need review", color = MidnightAmber)
                conflicts.forEach { conflict ->
                    Text("${conflict.tab} · ${conflict.rowId.take(8)} · ${conflict.field}", color = MidnightLavender)
                    Text("On phone: ${conflict.localValue.take(120)}", color = MidnightWhite)
                    Text("In Sheet: ${conflict.remoteValue.take(120)}", color = MidnightWhite)
                    Row { TextButton(onClick = { scope.launch { dao.resolveConflict(conflict.key, "LOCAL") } }) { Text("Keep phone") }; TextButton(onClick = { scope.launch { dao.resolveConflict(conflict.key, "REMOTE") } }) { Text("Use Sheet") } }
                    if (conflict.resolution.isNotBlank()) Text("Selected: ${conflict.resolution}. Tap Sync now to apply.", color = MidnightLavender)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        GoldButton("Export full backup", { createDocument.launch("midnight-stacks-backup.zip") }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { openDocument.launch(arrayOf("application/zip", "application/octet-stream")) }, modifier = Modifier.fillMaxWidth()) { Text("Restore from backup") }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { TextButton(onClick = { createCsv.launch("midnight-stacks-inventory.csv") }) { Text("Export CSV") }; TextButton(onClick = { createJson.launch("midnight-stacks-data.json") }) { Text("Export JSON") } }
        if (backupMessage.isNotBlank()) Text(backupMessage, color = MidnightLavender)
        Spacer(Modifier.height(20.dp))
        Text("Statistics", color = MidnightLavender, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        DarkCard {
            val authors = books.filter { it.author.isNotBlank() }.groupBy { it.author }.mapValues { (_, copies) -> copies.map { it.workId }.distinct().size }
            val duplicates = books.groupingBy { it.editionId }.eachCount().count { it.value > 1 }
            val signed = books.count { "Signed" in it.attributes.split('|') }
            val special = books.count { it.attributes.isNotBlank() }
            val knownPages = books.sumOf { it.pages ?: 0 }
            val unknownPages = books.count { it.pages == null }
            val formats = books.groupingBy { it.format }.eachCount().toList().sortedByDescending { it.second }
            val locations = books.groupingBy { it.roomName?.let { room -> "$room · ${it.caseName ?: "Unassigned"}" } ?: "Unassigned" }.eachCount().toList().sortedByDescending { it.second }
            val completed = series.count { entry -> entry.totalCore?.let { total -> seriesRows.count { it.seriesId == entry.id && it.core && it.ownedCopies > 0 } >= total } == true }
            val largest = series.maxByOrNull { it.totalCore ?: seriesRows.count { row -> row.seriesId == it.id && row.core } }
            Text("${books.size} physical copies · ${books.map { it.workId }.distinct().size} unique titles", color = MidnightWhite)
            Text("${authors.size} authors · ${books.count { it.borrowerName != null }} on loan", color = MidnightLavender)
            authors.toList().sortedByDescending { it.second }.take(3).forEach { (author, count) -> Text("$author · $count titles", color = MidnightWhite) }
            Text("$signed signed · $special special · $duplicates duplicate editions", color = MidnightLavender)
            Text("$knownPages known pages · $unknownPages copies with unknown page count", color = MidnightWhite)
            Text("$completed completed series${largest?.let { " · largest: ${it.name}" }.orEmpty()}", color = MidnightLavender)
            if (formats.isNotEmpty()) Text("Formats: " + formats.joinToString { "${it.first} ${it.second}" }, color = MidnightWhite)
            if (locations.isNotEmpty()) Text("Locations:", color = MidnightLavender)
            locations.forEach { (name, count) -> Text("$name · $count", color = MidnightWhite) }
        }
        Spacer(Modifier.height(20.dp))
        Text("Archive & trash", color = MidnightLavender, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        if (inactive.isEmpty()) DarkCard { Text("No archived or trashed copies.", color = MidnightWhite) }
        inactive.forEach { entry ->
            Spacer(Modifier.height(8.dp))
            val restorable = entry.lifecycle == "ARCHIVED" || (entry.deletedAt != null && System.currentTimeMillis() - entry.deletedAt < 30L * 24 * 60 * 60 * 1000)
            DarkCard { Text(entry.title, color = MidnightLavender, fontWeight = FontWeight.Bold); Text("${entry.lifecycle.lowercase().replaceFirstChar { it.uppercase() }}${entry.archiveReason.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""}", color = MidnightWhite); if (restorable) TextButton(onClick = { onRestore(entry.copyId) }) { Text("Restore copy") } else Text("30-day restore window expired", color = MidnightLavender) }
        }
    }
    preview?.let { candidate -> AlertDialog(onDismissRequest = { preview = null }, title = { Text("Restore backup?") }, text = { Text("Snapshot: ${java.time.Instant.ofEpochMilli(candidate.createdAt).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime()}\n${candidate.copies} copies, ${candidate.loans} loan records and ${candidate.images} cover photos. A pre-restore recovery copy will be saved. This replaces the local library.") }, confirmButton = { TextButton(onClick = { scope.launch { runCatching { backup.restore(candidate) }.onSuccess { backupMessage = "Restored. Recovery copy: ${it.name}" }.onFailure { backupMessage = it.message ?: "Restore failed" }; preview = null } }) { Text("Restore") } }, dismissButton = { TextButton(onClick = { preview = null }) { Text("Cancel") } }) }
}
