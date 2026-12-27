package org.midnightstacks.chloe.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class CatalogSuggestion(val title: String, val author: String, val isbn: String, val coverUrl: String)

object OpenLibrarySearch {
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
