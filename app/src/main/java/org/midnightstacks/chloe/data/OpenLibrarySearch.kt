package org.midnightstacks.chloe.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class CatalogSuggestion(val title: String, val author: String, val isbn: String, val coverUrl: String)

object OpenLibrarySearch {
    private val lookupMutex = Mutex()
    private var lastLookupAt = 0L

    suspend fun lookupIsbn(isbn: String): LookupSuggestion = lookupMutex.withLock {
        val wait = (lastLookupAt + 1100 - System.currentTimeMillis()).coerceAtLeast(0)
        if (wait > 0) delay(wait)
        lastLookupAt = System.currentTimeMillis()
        withContext(Dispatchers.IO) {
            require(Isbn.normalize(isbn) == isbn)
            val connection = (URL("https://openlibrary.org/api/books?bibkeys=ISBN:$isbn&jscmd=data&format=json").openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("User-Agent", "MidnightStacks/1.0 (personal book lookup)")
            }
            try {
                require(connection.responseCode == 200) { "Catalog lookup unavailable" }
                val book = JSONObject(connection.inputStream.bufferedReader().use { it.readText() }).optJSONObject("ISBN:$isbn")
                val authors = book?.optJSONArray("authors")
                val author = (0 until (authors?.length() ?: 0)).mapNotNull { authors?.optJSONObject(it)?.optString("name")?.takeIf(String::isNotBlank) }.joinToString(", ")
                val publishers = book?.optJSONArray("publishers")
                val cover = book?.optJSONObject("cover")?.optString("medium").orEmpty().ifBlank { isbnCover(isbn) }
                LookupSuggestion(isbn, book?.optString("title").orEmpty(), author, cover, publishers?.optJSONObject(0)?.optString("name").orEmpty(), book?.optString("publish_date").orEmpty(), book?.optInt("number_of_pages")?.takeIf { it > 0 })
            } finally { connection.disconnect() }
        }
    }

    private fun isbnCover(isbn: String): String {
        val url = "https://covers.openlibrary.org/b/isbn/$isbn-M.jpg?default=false"
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "HEAD"
            connectTimeout = 5000
            readTimeout = 5000
        }
        return try { if (connection.responseCode == 200 && connection.contentType?.startsWith("image/") == true) url else "" } catch (_: Exception) { "" } finally { connection.disconnect() }
    }

    suspend fun search(title: String, author: String): List<CatalogSuggestion> = withContext(Dispatchers.IO) {
        require(title.isNotBlank() || author.isNotBlank())
        val query = "title=${URLEncoder.encode(title.trim(), "UTF-8")}&author=${URLEncoder.encode(author.trim(), "UTF-8")}&limit=5&fields=title,author_name,isbn,cover_i"
        val connection = (URL("https://openlibrary.org/search.json?$query").openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("User-Agent", "MidnightStacks/1.0 (personal book search)")
        }
        try {
            require(connection.responseCode == 200) { "Catalog search unavailable" }
            val documents = JSONObject(connection.inputStream.bufferedReader().use { it.readText() }).optJSONArray("docs") ?: return@withContext emptyList()
            (0 until documents.length()).mapNotNull { index ->
                val item = documents.optJSONObject(index) ?: return@mapNotNull null
                val candidateTitle = item.optString("title").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val authors = item.optJSONArray("author_name")
                val names = (0 until (authors?.length() ?: 0)).mapNotNull { authors?.optString(it)?.takeIf(String::isNotBlank) }.joinToString(", ")
                val isbns = item.optJSONArray("isbn")
                val isbn = (0 until (isbns?.length() ?: 0)).mapNotNull { isbns?.optString(it)?.let(Isbn::normalize) }.firstOrNull().orEmpty()
                val coverId = item.optLong("cover_i")
                CatalogSuggestion(candidateTitle, names, isbn, if (coverId > 0) "https://covers.openlibrary.org/b/id/$coverId-M.jpg" else "")
            }
        } finally { connection.disconnect() }
    }
}
