package com.bookreader.app.reader

import com.bookreader.app.data.ReaderPaper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReaderAppearanceTest {

    @Test
    fun followThemeKeepsPreferredLightOrDarkPaperAndSwitchesAcrossModes() {
        assertEquals(ReaderPaper.Sage, resolveReaderPaper(ReaderPaper.Sage, followTheme = true, appDark = false))
        assertEquals(ReaderPaper.Charcoal, resolveReaderPaper(ReaderPaper.Sage, followTheme = true, appDark = true))
        assertEquals(ReaderPaper.Oled, resolveReaderPaper(ReaderPaper.Oled, followTheme = true, appDark = true))
        assertEquals(ReaderPaper.Warm, resolveReaderPaper(ReaderPaper.Oled, followTheme = true, appDark = false))
    }

    @Test
    fun manualPaperIgnoresAppThemeWhenFollowThemeIsOff() {
        assertEquals(ReaderPaper.Oled, resolveReaderPaper(ReaderPaper.Oled, followTheme = false, appDark = false))
        assertEquals(ReaderPaper.Warm, resolveReaderPaper(ReaderPaper.Warm, followTheme = false, appDark = true))
    }

    @Test
    fun chapterTitleAtResolvesChapterForProgression() {
        val chapters = listOf(
            ChapterItem("序言", 0),
            ChapterItem("第一章", 0),
            ChapterItem("第二章", 0),
        )
        val pages = listOf(1, 20, 60)

        assertEquals("序言", chapterTitleAt(chapters, pages, totalPages = 100, progression = 0.05f))
        assertEquals("第一章", chapterTitleAt(chapters, pages, totalPages = 100, progression = 0.25f))
        assertEquals("第二章", chapterTitleAt(chapters, pages, totalPages = 100, progression = 0.80f))
        assertNull(chapterTitleAt(emptyList(), emptyList(), totalPages = 100, progression = 0.5f))
        assertNull(chapterTitleAt(chapters, pages, totalPages = 0, progression = 0.5f))
    }
}
