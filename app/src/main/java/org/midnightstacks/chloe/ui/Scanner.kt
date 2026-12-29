package org.midnightstacks.chloe.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.launch
import org.midnightstacks.chloe.*
import org.midnightstacks.chloe.data.*

@Composable
fun ScanScreen(repo: LibraryRepository, mode: String, cases: List<Bookcase>, rooms: List<RoomPlace>, books: List<BookRow>, wishes: List<Wish>, seriesRows: List<SeriesRow>, onBack: () -> Unit, onReview: (String) -> Unit, onAddManual: (String, String, String, String) -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var sessionId by rememberSaveable(mode) { mutableStateOf<String?>(null) }
    var destination by rememberSaveable(mode) { mutableStateOf<String?>(null) }
    var raw by rememberSaveable { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var lastIsbn by remember { mutableStateOf("") }
    var caseContents by remember { mutableStateOf<String?>(null) }
    val items by (sessionId?.let { repo.dao.scanItems(it) } ?: kotlinx.coroutines.flow.flowOf(emptyList())).collectAsStateWithLifecycle(initialValue = emptyList())
    val current = items.lastOrNull()
    val suggestion by repo.dao.lookup(current?.isbn13.orEmpty()).collectAsStateWithLifecycle(initialValue = null)
    var archived by remember { mutableIntStateOf(0) }
    LaunchedEffect(current?.isbn13) { archived = current?.isbn13?.let { repo.dao.archivedCount(it) } ?: 0 }
    LaunchedEffect(sessionId, mode) { if (sessionId == null) sessionId = repo.startScan(mode, destination) }
    fun accept(value: String) {
        BookcaseLabels.parse(value)?.let { caseId ->
            if (cases.none { it.id == caseId }) { message = "Bookcase code is not in this library"; return }
            if (mode == "ADD") { destination = caseId; sessionId?.let { scope.launch { repo.setScanDestination(it, caseId) } }; message = "Destination changed to ${cases.first { it.id == caseId }.name}" }
            else { caseContents = caseId; message = "Bookcase contents" }
            return
        }
        val isbn = Isbn.normalize(value)
        if (isbn == null) { message = "No valid book ISBN detected"; return }
        lastIsbn = isbn
        val id = sessionId ?: return
        scope.launch {
            if (repo.recordScan(id, isbn)) {
                message = "Looking up ISBN $isbn…"
                EnrichmentScheduler.schedule(context)
                runCatching { repo.dao.lookupNow(isbn) ?: OpenLibrarySearch.lookupIsbn(isbn) }.onSuccess { result ->
                    repo.dao.putLookup(result)
                    repo.dao.applyCatalogToScans(isbn, result.title, result.author)
                    if (lastIsbn == isbn) message = if (result.title.isBlank() && result.coverUrl.isBlank()) "No free catalog match; enter details manually" else "Catalog result ready · verify this edition"
                }.onFailure { if (lastIsbn == isbn) message = "ISBN saved. Catalog lookup pending; review can use the ISBN." }
            }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        PageHeader(if (mode == "LOOKUP") "Bookstore scan" else "Rapid scan", onBack)
        if (mode == "ADD") {
            Text("Destination: ${cases.firstOrNull { it.id == destination }?.let { place -> "${rooms.firstOrNull { it.id == place.roomId }?.name} · ${place.name}" } ?: "Unassigned"}", color = MidnightLavender, fontSize = 18.sp)
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                FilterChip(destination == null, onClick = { destination = null; sessionId?.let { scope.launch { repo.setScanDestination(it, null) } } }, label = { Text("Unassigned") })
                cases.forEach { place -> Spacer(Modifier.width(6.dp)); FilterChip(destination == place.id, onClick = { destination = place.id; sessionId?.let { scope.launch { repo.setScanDestination(it, place.id) } } }, label = { Text(place.name) }) }
            }
        }
        Spacer(Modifier.height(12.dp))
        BarcodeCamera(onCode = ::accept)
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(raw, { raw = it }, Modifier.fillMaxWidth(), label = { Text("Enter ISBN manually") }, singleLine = true, trailingIcon = { TextButton(onClick = { accept(raw); raw = "" }) { Text("Scan") } })
        if (message.isNotBlank()) Text(message, color = MidnightLavender)
        if (mode == "LOOKUP") {
            caseContents?.let { caseId -> DarkCard { Text("${cases.firstOrNull { it.id == caseId }?.name ?: "Bookcase"} contents", color = MidnightLavender); books.filter { it.bookcaseId == caseId && it.borrowerName == null }.forEach { Text(it.title, color = MidnightWhite) } } }
            if (current != null) {
                val matches = books.filter { it.isbn13 == current.isbn13 }
                val title = current.title.ifBlank { suggestion?.title.orEmpty() }
                val alternate = if (title.isBlank()) emptyList() else books.filter { it.title.equals(title, true) && it.isbn13 != current.isbn13 }
                val wishlisted = wishes.filter { it.isbn == current.isbn13 || (title.isNotBlank() && it.title.equals(title, true)) }
                val missing = seriesRows.filter { it.ownedCopies == 0 && title.isNotBlank() && it.title.equals(title, true) }
                Text("ISBN ${current.isbn13}", color = MidnightLavender, fontSize = 20.sp)
                TextButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.amazon.com/s?k=${Uri.encode(current.isbn13)}&i=stripbooks"))) }) { Text("Search Amazon for this ISBN") }
                if (suggestion?.coverUrl?.isNotBlank() == true) Cover(suggestion?.coverUrl.orEmpty(), title.ifBlank { "Catalog cover" }, Modifier.width(140.dp))
                if (title.isNotBlank()) Text("Suggested title: $title", color = MidnightLavender)
                if (suggestion != null) Text("Catalog suggestion from Open Library · verify this edition", color = MidnightLavender)
                if (matches.isEmpty()) DarkCard { Text("No local ISBN match", color = MidnightWhite); Text(if (title.isBlank()) "Title lookup is needed to check other editions or series gaps." else "Check the suggested title before deciding whether this is a different edition.", color = MidnightLavender) }
                else matches.forEach { book -> Spacer(Modifier.height(8.dp)); DarkCard { Text(book.title, color = MidnightLavender, fontSize = 18.sp); Text("Exact edition owned · ${book.format}", color = MidnightWhite); Text(book.locationText(), color = MidnightLavender) } }
                alternate.forEach { book -> Spacer(Modifier.height(8.dp)); DarkCard { Text(book.title, color = MidnightLavender); Text("Another edition owned · ${book.format}", color = MidnightWhite); Text(book.locationText(), color = MidnightLavender) } }
                if (wishlisted.isNotEmpty()) Text("On wishlist: ${wishlisted.size}", color = MidnightLavender)
                if (missing.isNotEmpty()) Text("Listed as a missing series volume", color = MidnightLavender)
                if (archived > 0) Text("$archived archived ${if (archived == 1) "copy" else "copies"} of this ISBN", color = MidnightLavender)
                TextButton(onClick = { message = "Point the camera at another ISBN" }) { Text("Scan next") }
                GoldButton("Add to library", { onAddManual(current.isbn13, title, current.author.ifBlank { suggestion?.author.orEmpty() }, suggestion?.coverUrl.orEmpty()) }, Modifier.fillMaxWidth())
            } else DarkCard { Text("Point at a book barcode to check your library.", color = MidnightLavender) }
        } else {
            Text("${items.size} ${if (items.size == 1) "book" else "books"} scanned", color = MidnightLavender, fontSize = 23.sp)
            if (suggestion?.coverUrl?.isNotBlank() == true) Cover(suggestion?.coverUrl.orEmpty(), current?.title.orEmpty().ifBlank { suggestion?.title.orEmpty() }, Modifier.width(110.dp))
            items.forEach { item -> Spacer(Modifier.height(7.dp)); DarkCard { Text(item.isbn13, color = MidnightLavender); if (item.title.isNotBlank()) Text("Catalog suggestion: ${item.title}", color = MidnightWhite); val exact = books.count { it.isbn13 == item.isbn13 }; if (exact > 0) Text("Possible duplicate: $exact owned", color = MidnightAmber) else Text(if (item.title.isBlank()) "Lookup pending; title review needed" else "Review before adding", color = MidnightWhite) } }
            if (lastIsbn.isNotBlank()) TextButton(onClick = { sessionId?.let { id -> scope.launch { repo.intentionalRescan(id, lastIsbn) } } }) { Text("Scan identical copy again") }
            Spacer(Modifier.height(14.dp))
            GoldButton("Review batch", { sessionId?.let(onReview) }, Modifier.fillMaxWidth(), items.isNotEmpty())
            TextButton(onClick = onBack) { Text("Cancel batch") }
        }
    }
}

@Composable
@androidx.annotation.OptIn(markerClass = [ExperimentalGetImage::class])
private fun BarcodeCamera(onCode: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnCode = rememberUpdatedState(onCode)
    var permitted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permitted = it }
    LaunchedEffect(Unit) { if (!permitted) permission.launch(Manifest.permission.CAMERA) }
    if (!permitted) { DarkCard { Text("Camera permission is off. Enter an ISBN above to continue.", color = MidnightLavender) }; return }
    val scanner = remember { BarcodeScanning.getClient(BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_EAN_13, Barcode.FORMAT_QR_CODE).build()) }
    var provider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    DisposableEffect(Unit) { onDispose { provider?.unbindAll(); scanner.close() } }
    AndroidView(factory = { ctx ->
        PreviewView(ctx).also { view ->
            val future = ProcessCameraProvider.getInstance(ctx)
            future.addListener({
                val cameraProvider = future.get()
                provider = cameraProvider
                val preview = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
                val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                analysis.setAnalyzer(ContextCompat.getMainExecutor(ctx)) { proxy ->
                    val media = proxy.image
                    if (media == null) { proxy.close(); return@setAnalyzer }
                    val image = InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees)
                    scanner.process(image).addOnSuccessListener { codes -> codes.firstOrNull { Isbn.normalize(it.rawValue.orEmpty()) != null || BookcaseLabels.parse(it.rawValue.orEmpty()) != null }?.rawValue?.let { currentOnCode.value(it) } }.addOnCompleteListener { proxy.close() }
                }
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
            }, ContextCompat.getMainExecutor(ctx))
        }
    }, modifier = Modifier.fillMaxWidth().height(250.dp))
}

@Composable
fun ReviewScanScreen(repo: LibraryRepository, sessionId: String, books: List<BookRow>, onBack: () -> Unit, onCommitted: () -> Unit) {
    val scope = rememberCoroutineScope()
    val items by repo.dao.scanItems(sessionId).collectAsStateWithLifecycle(initialValue = emptyList())
    val session by repo.dao.session(sessionId).collectAsStateWithLifecycle(initialValue = null)
    var error by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        PageHeader("Review batch", onBack)
        Text("Destination: ${session?.destinationId?.take(8) ?: "Unassigned"} · ${items.size} scans", color = MidnightLavender)
        Text("Nothing is added until you confirm the entire batch.", color = MidnightWhite)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 14.dp)) {
            items(items, key = { it.id }) { item ->
                val exact = books.filter { it.isbn13 == item.isbn13 }
                ScanReviewItem(repo.dao, item, exact, onUpdate = { scope.launch { repo.updateScanItem(it) } })
            }
        }
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        GoldButton("Review changes", { error = when { items.any { it.resolution == "UNRESOLVED" } -> "Resolve every scan"; items.any { it.resolution == "ADD" && books.none { book -> book.isbn13 == it.isbn13 } && it.title.isBlank() } -> "Enter titles for unknown ISBNs"; else -> "" }; if (error.isEmpty()) confirm = true }, Modifier.fillMaxWidth())
        TextButton(onClick = onBack) { Text("Cancel without changes") }
    }
    val context = LocalContext.current
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Commit batch?") }, text = { Text("${items.count { it.resolution == "ADD" }} copies will be added, ${items.count { it.resolution == "MOVE" }} moved and ${items.count { it.resolution == "SKIP" }} skipped. Destination: ${session?.destinationId?.take(8) ?: "Unassigned"}.") }, confirmButton = { TextButton(onClick = { scope.launch { try { repo.commitScanBatch(sessionId); SheetsSyncWorker.scheduleImmediate(context); onCommitted() } catch (e: Exception) { error = e.message ?: "Batch failed" } }; confirm = false }) { Text("Commit") } }, dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } })
}

@Composable
private fun ScanReviewItem(dao: LibraryDao, item: ScanItem, matches: List<BookRow>, onUpdate: (ScanItem) -> Unit) {
    val context = LocalContext.current
    val suggestion by dao.lookup(item.isbn13).collectAsStateWithLifecycle(initialValue = null)
    DarkCard {
        Text(item.isbn13, color = MidnightLavender, fontSize = 18.sp)
        if (suggestion?.coverUrl?.isNotBlank() == true) Cover(suggestion?.coverUrl.orEmpty(), item.title.ifBlank { suggestion?.title.orEmpty() }, Modifier.width(100.dp))
        if (suggestion?.title?.isNotBlank() == true) Text("Catalog: ${suggestion?.title} · ${suggestion?.author.orEmpty()}", color = MidnightLavender)
        if (suggestion != null) Text("Open Library suggestion · verify this edition", color = MidnightLavender)
        TextButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.amazon.com/s?k=${Uri.encode(item.isbn13)}&i=stripbooks"))) }) { Text("Search Amazon for this ISBN") }
        if (matches.isNotEmpty()) {
            Text("${matches.size} exact ${if (matches.size == 1) "copy" else "copies"} already owned", color = MidnightAmber)
            matches.forEach { book -> Text("${book.title} · ${book.format} · ${book.locationText()}", color = MidnightWhite) }
        } else {
            Text("No local ISBN match. Confirm a title before adding.", color = MidnightWhite)
            OutlinedTextField(item.title, { onUpdate(item.copy(title = it)) }, Modifier.fillMaxWidth(), label = { Text("Title") })
            OutlinedTextField(item.author, { onUpdate(item.copy(author = it)) }, Modifier.fillMaxWidth(), label = { Text("Author") })
            if (suggestion?.title?.isNotBlank() == true && (item.title.isBlank() || item.author.isBlank())) TextButton(onClick = { onUpdate(item.copy(title = item.title.ifBlank { suggestion?.title.orEmpty() }, author = item.author.ifBlank { suggestion?.author.orEmpty() })) }) { Text("Use catalog details") }
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            listOf("ADD" to "Add copy", "MOVE" to "Move existing", "SKIP" to "Skip").filter { it.first != "MOVE" || matches.isNotEmpty() }.forEach { (value, label) ->
                FilterChip(item.resolution == value, onClick = { onUpdate(item.copy(resolution = value, selectedCopyId = if (value == "MOVE" && matches.size == 1) matches.first().copyId else null)) }, label = { Text(label) }); Spacer(Modifier.width(6.dp))
            }
        }
        if (item.resolution == "MOVE" && matches.size > 1) {
            Text("Choose the exact copy to move", color = MidnightLavender)
            matches.forEach { book -> FilterChip(item.selectedCopyId == book.copyId, onClick = { onUpdate(item.copy(selectedCopyId = book.copyId)) }, label = { Text("${book.format} · ${book.locationText()} · ${book.copyId.take(6)}") }) }
        }
    }
}
