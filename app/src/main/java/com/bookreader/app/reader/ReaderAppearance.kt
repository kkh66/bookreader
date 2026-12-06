package com.bookreader.app.reader

import androidx.compose.ui.graphics.Color
import com.bookreader.app.data.ReaderPaper
import com.bookreader.app.data.ReadingStyle
import org.readium.adapter.pdfium.navigator.PdfiumPreferences
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.navigator.preferences.Color as ReadiumColor
import org.readium.r2.navigator.preferences.FontFamily
import org.readium.r2.navigator.preferences.ReadingProgression
import org.readium.r2.navigator.preferences.Theme
import org.readium.r2.shared.ExperimentalReadiumApi

/** Page and chrome colors for a [ReaderPaper] preset */
internal data class PaperPalette(
    val pageBackground: Int,
    val pageText: Int,
    val chromeBackground: Color,
    val chromeBorder: Color,
    val chipBackground: Color,
    val isDark: Boolean,
)

/**
 * Resolves the effective reading paper from the user's chosen [paper], whether [followTheme] is on,
 * and whether the app is currently dark. Keeps the user's preferred light paper in light mode and dark paper in dark mode
 */
internal fun resolveReaderPaper(paper: ReaderPaper, followTheme: Boolean, appDark: Boolean): ReaderPaper {
    if (!followTheme) return paper
    return when {
        appDark && !paper.isDark -> ReaderPaper.Charcoal
        !appDark && paper.isDark -> ReaderPaper.Warm
        else -> paper
    }
}

internal fun paperPalette(paper: ReaderPaper): PaperPalette = when (paper) {
    ReaderPaper.White -> PaperPalette(
        pageBackground = 0xFFFFFFFF.toInt(),
        pageText = 0xFF161616.toInt(),
        chromeBackground = Color(0xFFFAFAFA),
        chromeBorder = Color(0xFFE6E6E6),
        chipBackground = Color(0xFFF0F0F0),
        isDark = false,
    )
    ReaderPaper.Warm -> PaperPalette(
        pageBackground = 0xFFF5EFE2.toInt(),
        pageText = 0xFF2C241B.toInt(),
        chromeBackground = Color(0xFFFAF6ED),
        chromeBorder = Color(0xFFE4DAC7),
        chipBackground = Color(0xFFECE4D3),
        isDark = false,
    )
    ReaderPaper.Sage -> PaperPalette(
        pageBackground = 0xFFE5ECE5.toInt(),
        pageText = 0xFF1E2920.toInt(),
        chromeBackground = Color(0xFFEEF4EE),
        chromeBorder = Color(0xFFD2DFD3),
        chipBackground = Color(0xFFDCE6DD),
        isDark = false,
    )
    ReaderPaper.Charcoal -> PaperPalette(
        pageBackground = 0xFF171719.toInt(),
        pageText = 0xFFD4D3CE.toInt(),
        chromeBackground = Color(0xFF202023),
        chromeBorder = Color(0xFF303034),
        chipBackground = Color(0xFF2B2B2F),
        isDark = true,
    )
    ReaderPaper.Oled -> PaperPalette(
        pageBackground = 0xFF000000.toInt(),
        pageText = 0xFFC9C8C3.toInt(),
        chromeBackground = Color(0xFF131314),
        chromeBorder = Color(0xFF272729),
        chipBackground = Color(0xFF222224),
        isDark = true,
    )
}

internal fun pageBackground(paper: ReaderPaper) = paperPalette(paper).pageBackground

internal fun pageText(paper: ReaderPaper) = paperPalette(paper).pageText

/** PDF pages turn sideways like a book's, right to left for manga */
internal fun pdfPreferences(rightToLeft: Boolean) =
    PdfiumPreferences(readingProgression = if (rightToLeft) ReadingProgression.RTL else ReadingProgression.LTR)

/** EPUB page appearance: paper colors plus the user's text style */
@OptIn(ExperimentalReadiumApi::class)
internal fun readerPreferences(paper: ReaderPaper, style: ReadingStyle): EpubPreferences {
    val palette = paperPalette(paper)
    return EpubPreferences(
        theme = if (palette.isDark) Theme.DARK else Theme.LIGHT,
        backgroundColor = ReadiumColor(palette.pageBackground),
        textColor = ReadiumColor(palette.pageText),
        fontFamily = style.fontFamily?.let(::FontFamily),
        fontSize = style.fontSize,
        fontWeight = style.fontWeight,
        lineHeight = style.lineHeight,
        paragraphSpacing = style.paragraphSpacing,
        pageMargins = style.pageMargins,
        publisherStyles = !style.overridesPublisherStyles,
    )
}
