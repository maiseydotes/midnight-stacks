package org.midnightstacks.chloe.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.midnightstacks.chloe.*
import org.midnightstacks.chloe.data.*
import java.io.File
import java.util.UUID

@Composable
fun EditCopyScreen(book: BookRow, dao: LibraryDao, onBack: () -> Unit, onSave: (String, String, String, String) -> Unit) {
    var condition by remember { mutableStateOf("") }
    var attributes by remember { mutableStateOf(setOf<String>()) }
    var custom by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var cover by remember { mutableStateOf(book.coverOverrideUri) }
    var review by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val context = LocalContext.current
    LaunchedEffect(book.copyId) { dao.copy(book.copyId)?.let { copy -> condition = copy.condition; attributes = copy.attributes.split("|").filter { it.isNotBlank() }.toSet(); notes = copy.notes; cover = copy.coverOverrideUri } }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) runCatching {
            val directory = File(context.filesDir, "covers").also { it.mkdirs() }
            val target = File(directory, "${UUID.randomUUID()}.jpg")
            context.contentResolver.openInputStream(uri)?.use { input -> target.outputStream().use { output -> input.copyTo(output) } }
            cover = target.toURI().toString()
        }.onFailure { message = "Could not save photo" }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        PageHeader("Edit copy", onBack)
        Text(book.title, color = MidnightLavender)
        OutlinedTextField(condition, { condition = it }, Modifier.fillMaxWidth(), label = { Text("Condition") })
        Text("Special attributes", color = MidnightLavender, modifier = Modifier.padding(top = 16.dp))
        listOf(listOf("Signed", "Inscription", "First edition", "First printing"), listOf("Limited", "Numbered", "Sprayed edges", "Collector’s edition"), listOf("Exclusive cover", "Book box exclusive")).forEach { row ->
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { tag -> FilterChip(tag in attributes, onClick = { attributes = if (tag in attributes) attributes - tag else attributes + tag }, label = { Text(tag) }) }
            }
        }
        OutlinedTextField(custom, { custom = it }, Modifier.fillMaxWidth(), label = { Text("New custom attribute") }, trailingIcon = { TextButton(onClick = { if (custom.isNotBlank()) { attributes = attributes + custom.trim(); custom = "" } }) { Text("Add") } })
        attributes.filter { it !in listOf("Signed", "Inscription", "First edition", "First printing", "Limited", "Numbered", "Sprayed edges", "Collector’s edition", "Exclusive cover", "Book box exclusive") }.forEach { tag -> FilterChip(true, onClick = { attributes = attributes - tag }, label = { Text("$tag ×") }) }
        OutlinedTextField(notes, { notes = it }, Modifier.fillMaxWidth(), label = { Text("Personal notes") }, minLines = 3)
        TextButton(onClick = { photoPicker.launch("image/*") }) { Text("Photograph or choose cover override") }
        if (cover.isNotBlank()) Cover(cover, book.title, Modifier.width(120.dp))
        if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error)
        Spacer(Modifier.height(16.dp))
        GoldButton("Review changes", { review = true }, Modifier.fillMaxWidth())
    }
    if (review) AlertDialog(onDismissRequest = { review = false }, title = { Text("Save copy details?") }, text = { Text("${book.title}\nCondition: ${condition.ifBlank { "Not recorded" }}\nAttributes: ${attributes.joinToString().ifBlank { "None" }}\n${if (cover.isNotBlank()) "Cover override saved" else "No cover override"}") }, confirmButton = { TextButton(onClick = { onSave(condition, attributes.joinToString("|"), notes, cover); review = false }) { Text("Save") } }, dismissButton = { TextButton(onClick = { review = false }) { Text("Cancel") } })
}
