package com.bookreader.app.reader

import android.graphics.BitmapFactory
import androidx.compose.animation.core.SnapSpec
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bookreader.app.R
import com.bookreader.app.ui.components.Space
import kotlinx.coroutines.CancellationException
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.util.Url
import org.readium.r2.shared.util.use

/**
 * An image the book's text shows, in reading order
 * [chapter] is where it appears: the reading order resource the jump goes to; [title] is that part's contents title
 */
internal data class Illustration(val href: Url, val chapter: Link, val title: String)

/** Images narrower or shorter than this (px in the file) are ornaments or rare characters, not illustrations */
private const val MIN_ILLUSTRATION_SIZE = 100

// <img src="…"> and <image href="…"> / <image xlink:href="…"> (an <svg> wrapping a full-page image, common in light novels)
private val IMAGE_REFERENCE = Regex(
    """<(?:img\b[^>]*?\ssrc|image\b[^>]*?\s(?:xlink:)?href)\s*=\s*["']([^"']+)["']""",
    RegexOption.IGNORE_CASE,
)

/**
 * Every illustration in an EPUB, found by reading each text resource for the images it shows;
 * an image shown twice counts once, where it first appears. The cover and small images are left out
 * [chapters] is the flattened contents, used to name the part each image is in
 */
internal suspend fun findIllustrations(publication: Publication, chapters: List<Pair<Link, Int>>): List<Illustration> {
    val readingOrder = publication.readingOrder
    // Contents title of each resource: the first entry pointing into it, else the nearest one before it
    val titled = sortedMapOf<Int, String>()
    for ((link, _) in chapters) {
        val title = link.title?.takeIf { it.isNotBlank() } ?: continue
        val index = readingOrder.indexOfFirst { it.url().isEquivalent(link.url().removeFragment()) }
        if (index >= 0 && index !in titled) titled[index] = title
    }
    val cover = publication.linkWithRel("cover")?.url()
    val seen = mutableSetOf<String>()
    val found = mutableListOf<Illustration>()
    readingOrder.forEachIndexed { index, chapter ->
        if (chapter.mediaType?.isHtml != true) return@forEachIndexed
        val html = publication.read(chapter.url())?.decodeToString() ?: return@forEachIndexed
        val title = titled.headMap(index + 1).let { if (it.isEmpty()) null else it[it.lastKey()] }
            ?: chapter.title?.takeIf { it.isNotBlank() }
            ?: chapter.url().toString().substringAfterLast('/')
        for (match in IMAGE_REFERENCE.findAll(html)) {
            val src = match.groupValues[1].replace("&amp;", "&")
            val href = Url(src)?.let { chapter.url().resolve(it).removeFragment() } ?: continue
            val link = publication.linkWithHref(href) ?: continue
            if (!seen.add(link.url().toString()) || cover != null && link.url().isEquivalent(cover)) continue
            if (!isLargeImage(publication, link.url())) continue
            found += Illustration(link.url(), chapter, title)
        }
    }
    return found
}

/** Whether the image file is at least [MIN_ILLUSTRATION_SIZE] on both sides; SVG and broken images aren't */
private suspend fun isLargeImage(publication: Publication, href: Url): Boolean {
    val bytes = publication.read(href) ?: return false
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    return bounds.outWidth >= MIN_ILLUSTRATION_SIZE && bounds.outHeight >= MIN_ILLUSTRATION_SIZE
}

/** Bytes of a book resource; null when it's missing or can't be read */
internal suspend fun Publication.read(href: Url): ByteArray? = try {
    get(href)?.use { it.read().getOrNull() }
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

/**
 * Illustrations tab of the contents drawer: thumbnails three to a row, under the title of the part they're in
 * [thumbnail] loads a small version of an image; [onOpen] gets the index of the tapped one
 */
@Composable
internal fun IllustrationGrid(
    illustrations: List<Illustration>,
    thumbnail: suspend (Illustration) -> ImageBitmap?,
    onOpen: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    val state = rememberLazyGridState()
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = modifier,
        state = state,
        contentPadding = PaddingValues(horizontal = Space.S, vertical = Space.XS),
        horizontalArrangement = Arrangement.spacedBy(Space.XS),
        verticalArrangement = Arrangement.spacedBy(Space.XS),
    ) {
        illustrations.forEachIndexed { index, illustration ->
            if (index == 0 || illustrations[index - 1].title != illustration.title) {
                item(key = "title-$index", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        illustration.title, fontSize = 13.sp, color = secondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = Space.XS, top = Space.M, bottom = Space.XS),
                    )
                }
            }
            item(key = illustration.href.toString()) {
                val image by produceState<ImageBitmap?>(null, illustration) { value = thumbnail(illustration) }
                Box(
                    Modifier.fillMaxWidth().aspectRatio(3f / 4f)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { onOpen(index) },
                ) {
                    image?.let {
                        Image(
                            it, LocalContext.current.getString(R.string.illustration),
                            contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }
}

/**
 * The illustrations full screen, starting at [start]: swipe between them, pinch or double-tap to zoom, tap or back to close
 * The bar at the bottom shows which one this is and where it is, and [onJump] goes to its part of the book
 */
@Composable
internal fun IllustrationGallery(
    illustrations: List<Illustration>,
    start: Int,
    load: suspend (Illustration) -> ImageBitmap?,
    onJump: (Illustration) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val pager = rememberPagerState(initialPage = start) { illustrations.size }
    FullScreenDialog(onDismiss) {
        HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1, key = { illustrations[it].href.toString() }) { page ->
            val zoom = rememberImageZoomState()
            val image by produceState<ImageBitmap?>(null, illustrations[page]) { value = load(illustrations[page]) }
            image?.let { ZoomableImage(it, onTap = onDismiss, modifier = Modifier.fillMaxSize(), state = zoom) }
            if (pager.settledPage != page) {
                // Off screen: back to fitting the page, so coming back to it doesn't find it still zoomed
                LaunchedEffect(Unit) { zoom.resetZoom(SnapSpec()) }
            }
        }
        val current = illustrations[pager.currentPage]
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.5f))
                .navigationBarsPadding()
                .padding(start = Space.L, end = Space.XS),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                context.getString(R.string.illustration_position, pager.currentPage + 1, illustrations.size) + "  " + current.title,
                color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { onJump(current) }) { Text(context.getString(R.string.jump_here), color = Color.White) }
        }
    }
}
