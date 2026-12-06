package com.bookreader.app.ui.shelf

import com.bookreader.app.data.Book
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShelfEntriesTest {

    private fun item(
        id: String,
        group: String? = null,
        fileName: String = "$id.epub",
        addedAt: Long = 0,
        lastReadAt: Long = 0,
        progress: Double = 0.0,
    ) = ShelfItem(
        Book(
            id = id,
            title = id,
            author = "",
            fileName = fileName,
            addedAt = addedAt,
            lastReadAt = lastReadAt,
            progress = progress,
            group = group,
        ),
        null,
    )

    @Test
    fun ungroupedBooksStayInOrder() {
        val entries = shelfEntries(listOf(item("a"), item("b"), item("c")))
        assertEquals(listOf("a", "b", "c"), entries.map { it.key })
    }

    @Test
    fun groupTakesPlaceOfItsFirstBook() {
        val entries = shelfEntries(listOf(item("a"), item("b", "gg"), item("c"), item("d", "gg")))
        assertEquals(listOf("a", "group:gg", "c"), entries.map { it.key })
        val group = entries[1] as ShelfEntry.Group
        assertEquals("gg", group.name)
        assertEquals(listOf("b", "d"), group.items.map { it.book.id })
    }

    @Test
    fun separateGroupsKeepTheirOwnBooks() {
        val entries = shelfEntries(listOf(item("a", "x"), item("b", "y"), item("c", "x")))
        assertEquals(listOf("group:x", "group:y"), entries.map { it.key })
        assertEquals(listOf("a", "c"), (entries[0] as ShelfEntry.Group).items.map { it.book.id })
        assertEquals(listOf("b"), (entries[1] as ShelfEntry.Group).items.map { it.book.id })
    }

    @Test
    fun filtersAndSortsShelfItems() {
        val items = listOf(
            item("Beta", addedAt = 10, lastReadAt = 30, progress = 0.5),
            item("Alpha", fileName = "alpha.cbz", addedAt = 20, lastReadAt = 0, progress = 0.0),
            item("Gamma", fileName = "gamma.pdf", addedAt = 40, lastReadAt = 50, progress = 0.995),
        )

        assertEquals(listOf("Beta"), filterAndSortShelf(items, "", ShelfFilter.Reading, ShelfSort.Recent).map { it.book.id })
        assertEquals(listOf("Alpha"), filterAndSortShelf(items, "", ShelfFilter.Unread, ShelfSort.Recent).map { it.book.id })
        assertEquals(listOf("Gamma", "Alpha"), filterAndSortShelf(items, "", ShelfFilter.Visual, ShelfSort.Recent).map { it.book.id })
        assertEquals(listOf("Alpha", "Beta", "Gamma"), filterAndSortShelf(items, "", ShelfFilter.All, ShelfSort.Title).map { it.book.id })
        assertEquals(listOf("Gamma", "Beta", "Alpha"), filterAndSortShelf(items, "", ShelfFilter.All, ShelfSort.Progress).map { it.book.id })
    }

    @Test
    fun estimatesRemainingReadingMinutes() {
        assertEquals(60L, ShelfFormat.remainingMinutes(seconds = 3600, progress = 0.5))
        assertNull(ShelfFormat.remainingMinutes(seconds = 30, progress = 0.5))
        assertNull(ShelfFormat.remainingMinutes(seconds = 600, progress = 0.005))
        assertNull(ShelfFormat.remainingMinutes(seconds = 600, progress = 0.999))
    }
}
