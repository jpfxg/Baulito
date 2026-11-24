package com.example.baulito

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.UUID

enum class ReadingStatus {
    TO_READ,
    READING,
    COMPLETED
}

enum class LibrarySortOption(val label: String) {
    RECENT("Recientes"),
    TITLE_ASC("Título (A-Z)"),
    AUTHOR_ASC("Autor (A-Z)")
}

enum class NotePaperPattern(val label: String) {
    LINES("Rayas"),
    GRID("Cuadrícula"),
    DOTS("Puntos"),
    BLANK("Lisa")
}

data class BookTag(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val colorHex: Long
)

data class PdfHighlight(
    val id: String = UUID.randomUUID().toString(),
    val pageIndex: Int,
    val startX: Float = 0f,
    val startY: Float = 0f,
    val endX: Float = 0f,
    val endY: Float = 0f,
    val colorHex: Long = 0x80FFEB3B,
    val samples: List<NoteSample>? = null,
    val baseWidthRatio: Float = 0.022f
) {
    val safeSamples: List<NoteSample> get() = samples.orEmpty()
}

data class NoteSample(
    val x: Float,
    val y: Float,
    val pressure: Float = 0.5f,
    val timeMs: Long = 0L
)

data class NoteStroke(
    val id: String = UUID.randomUUID().toString(),
    val pageIndex: Int,
    val samples: List<NoteSample> = emptyList(),
    val colorHex: Long = 0xFF1A1C1E,
    val baseWidthRatio: Float = 0.0045f,
    val pressureSensitive: Boolean = true,
    val isHighlighter: Boolean = false
)

data class PdfBook(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "Sin título",
    val author: String? = "",
    val uriString: String = "",
    val currentPage: Int = 0,
    val totalPages: Int = 1,
    val status: ReadingStatus? = ReadingStatus.TO_READ,
    val addedTimestamp: Long = System.currentTimeMillis(),
    val coverUpdatedAt: Long = 0L,
    val tagIds: List<String>? = emptyList(),
    val isFavorite: Boolean = false,
    val highlights: List<PdfHighlight>? = emptyList(),
    val bookmarkedPages: List<Int>? = emptyList(),
    val notebookStrokes: List<NoteStroke>? = emptyList(),
    val notebookPattern: NotePaperPattern? = NotePaperPattern.LINES
) {
    val safeAuthor: String get() = author.orEmpty()
    val safeStatus: ReadingStatus get() = status ?: ReadingStatus.TO_READ
    val safeTagIds: List<String> get() = tagIds.orEmpty()
    val safeHighlights: List<PdfHighlight> get() = highlights.orEmpty()
    val safeBookmarks: List<Int> get() = bookmarkedPages.orEmpty()
    val safeNotebookStrokes: List<NoteStroke> get() = notebookStrokes.orEmpty()
    val safeNotebookPattern: NotePaperPattern get() = notebookPattern ?: NotePaperPattern.LINES

    val progress: Float
        get() = when {
            safeStatus == ReadingStatus.COMPLETED -> 1f
            totalPages <= 1 && currentPage == 0 -> 0f
            safeStatus == ReadingStatus.TO_READ && currentPage == 0 -> 0f
            totalPages > 0 -> ((currentPage + 1).toFloat() / totalPages.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }
}

data class WishlistBook(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "Sin título",
    val authorOrNote: String? = "",
    val isChecked: Boolean = false,
    val linkedBookId: String? = null,
    val coverUpdatedAt: Long = 0L,
    val tagIds: List<String>? = emptyList()
) {
    val safeAuthorOrNote: String get() = authorOrNote.orEmpty()
    val safeTagIds: List<String> get() = tagIds.orEmpty()
}

class LocalLibraryStorage(context: Context) {
    private val prefs = context.getSharedPreferences("expressive_library_prefs", Context.MODE_PRIVATE)
    private val gson = Gson()

    fun saveBooks(books: List<PdfBook>) {
        prefs.edit().putString("books_list", gson.toJson(books)).apply()
    }

    fun loadBooks(): List<PdfBook> {
        return try {
            val json = prefs.getString("books_list", null) ?: return emptyList()
            val type = object : TypeToken<List<PdfBook>>() {}.type
            val raw: List<PdfBook>? = gson.fromJson(json, type)
            raw?.map {
                it.copy(
                    title = it.title.ifBlank { "Sin título" },
                    author = it.author.orEmpty(),
                    status = it.status ?: ReadingStatus.TO_READ,
                    tagIds = it.tagIds.orEmpty(),
                    highlights = it.highlights.orEmpty(),
                    bookmarkedPages = it.bookmarkedPages.orEmpty(),
                    notebookStrokes = it.notebookStrokes.orEmpty(),
                    notebookPattern = it.notebookPattern ?: NotePaperPattern.LINES
                )
            } ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun saveWishlist(items: List<WishlistBook>) {
        prefs.edit().putString("wishlist_items", gson.toJson(items)).apply()
    }

    fun loadWishlist(): List<WishlistBook> {
        return try {
            val json = prefs.getString("wishlist_items", null) ?: return emptyList()
            val type = object : TypeToken<List<WishlistBook>>() {}.type
            val raw: List<WishlistBook>? = gson.fromJson(json, type)
            raw?.map {
                it.copy(
                    title = it.title.ifBlank { "Sin título" },
                    authorOrNote = it.authorOrNote.orEmpty(),
                    tagIds = it.tagIds.orEmpty()
                )
            } ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun saveTags(tags: List<BookTag>) {
        prefs.edit().putString("custom_tags", gson.toJson(tags)).apply()
    }

    fun loadTags(): List<BookTag> {
        return try {
            val json = prefs.getString("custom_tags", null) ?: return emptyList()
            val type = object : TypeToken<List<BookTag>>() {}.type
            gson.fromJson(json, type) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }
}