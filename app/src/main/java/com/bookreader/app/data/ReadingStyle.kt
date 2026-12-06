package com.bookreader.app.data

import com.bookreader.app.R
import kotlin.math.abs
import kotlinx.serialization.Serializable

/** Curated spacing presets for quick layout adjustment without dragging four individual sliders */
enum class ReadingRhythm(
    val label: Int,
    val lineHeight: Double,
    val paragraphSpacing: Double,
    val pageMargins: Double,
) {
    Compact(R.string.rhythm_compact, lineHeight = 1.3, paragraphSpacing = 0.3, pageMargins = 0.75),
    Comfort(R.string.rhythm_comfort, lineHeight = 1.6, paragraphSpacing = 0.6, pageMargins = 1.25),
    Airy(R.string.rhythm_airy, lineHeight = 1.9, paragraphSpacing = 0.9, pageMargins = 1.75),
}

/**
 * Text layout for EPUB pages, mapped to Readium preferences in the reader
 * Nullable values mean "as the book's own stylesheet has it"
 */
@Serializable
data class ReadingStyle(
    /** CSS font family: null = the book's fonts, "serif" / "sans-serif" = system fonts, or a [UserFont.family] */
    val fontFamily: String? = null,
    /** Scale applied to the book's font sizes, 1.0 = as published */
    val fontSize: Double = 1.0,
    /** Multiplier of the book's font weights */
    val fontWeight: Double? = null,
    val lineHeight: Double? = null,
    /** Space between paragraphs, in rem */
    val paragraphSpacing: Double? = null,
    /** Multiplier of the default page margins */
    val pageMargins: Double = 1.0,
) {
    /** Line and paragraph spacing only take effect with the book's own styles switched off */
    val overridesPublisherStyles: Boolean get() = lineHeight != null || paragraphSpacing != null

    /** Matching curated spacing preset, or null when customized via fine sliders or using book defaults */
    val rhythm: ReadingRhythm?
        get() = ReadingRhythm.entries.firstOrNull { preset ->
            lineHeight != null && paragraphSpacing != null &&
                abs(lineHeight - preset.lineHeight) < 0.01 &&
                abs(paragraphSpacing - preset.paragraphSpacing) < 0.01 &&
                abs(pageMargins - preset.pageMargins) < 0.01
        }

    fun withRhythm(preset: ReadingRhythm) = copy(
        lineHeight = preset.lineHeight,
        paragraphSpacing = preset.paragraphSpacing,
        pageMargins = preset.pageMargins,
    )

    companion object {
        const val SERIF = "serif"
        const val SANS_SERIF = "sans-serif"
    }
}
