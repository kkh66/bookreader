package com.bookreader.app.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.bookreader.app.R
import com.bookreader.app.data.Bookmark
import com.bookreader.app.data.Highlight
import com.bookreader.app.ui.components.BookCover
import com.bookreader.app.ui.components.COVER_RATIO
import com.bookreader.app.ui.components.Gap
import com.bookreader.app.ui.components.ProgressLine
import com.bookreader.app.ui.components.Space
import com.bookreader.app.ui.shelf.ShelfFormat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val TAB_CONTENTS = 0
private const val TAB_BOOKMARKS = 1
private const val TAB_NOTES = 2
private const val TAB_ILLUSTRATIONS = 3

/** A contents entry as the drawer lists it */
internal data class ChapterItem(val title: String, val depth: Int)

/** A bookmark and its page; the page is null in an EPUB, where the chapter progress tells where it is */
internal data class BookmarkItem(val bookmark: Bookmark, val page: Int?)

/**
 * Contents, bookmarks, notes and illustrations: a drawer sliding in from the left (~78% width) with
 * book header, labeled pill tabs with counts, current-chapter highlight bar, and quick "locate current chapter" action
 */
@Composable
internal fun ReaderNavigation(
    bookTitle: String,
    bookAuthor: String,
    coverPath: String?,
    progress: Float,
    chapters: List<ChapterItem>,
    chapterPages: List<Int?>,
    currentChapter: Int,
    onOpenChapter: (Int) -> Boolean,
    bookmarks: List<BookmarkItem>,
    onOpenBookmark: (Bookmark) -> Boolean,
    onRemoveBookmark: (Bookmark) -> Unit,
    highlights: List<Highlight>?,
    onOpenHighlight: (Highlight) -> Boolean,
    onRemoveHighlight: (Highlight) -> Unit,
    illustrations: List<Illustration>,
    illustrationThumbnail: suspend (Illustration) -> ImageBitmap?,
    onOpenIllustration: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedTab by rememberSaveable { mutableIntStateOf(TAB_CONTENTS) }
    // Labeled tabs with counts: notes only in an EPUB, illustrations only when the book has some
    val tabs = listOfNotNull(
        TAB_CONTENTS to context.getString(R.string.contents),
        TAB_BOOKMARKS to context.getString(R.string.tab_bookmarks_short, bookmarks.size),
        highlights?.let { TAB_NOTES to context.getString(R.string.tab_notes_short, it.size) },
        illustrations.takeIf { it.isNotEmpty() }?.let { TAB_ILLUSTRATIONS to context.getString(R.string.tab_illustrations_short, it.size) },
    )
    val shownTab = selectedTab.takeIf { tab -> tabs.any { it.first == tab } } ?: TAB_CONTENTS
    val chapterList = rememberLazyListState()
    val bookmarkList = rememberLazyListState()
    val highlightList = rememberLazyListState()
    LaunchedEffect(currentChapter) {
        if (currentChapter >= 0) chapterList.scrollToItem(currentChapter)
    }

    // Slides in on open; on close it slides out first and the dialog is dismissed when the animation ends
    val shown = remember { MutableTransitionState(false).apply { targetState = true } }
    val close = { shown.targetState = false }
    val dismiss by rememberUpdatedState(onDismiss)
    LaunchedEffect(shown) {
        snapshotFlow { !shown.targetState && !shown.currentState && shown.isIdle }.first { it }
        dismiss()
    }

    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // The dialog's built-in full-screen dimming doesn't follow the drawer animation, so it's turned off in favor of our own scrim
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(0f) }
        ReaderDialogBars()
        val colors = MaterialTheme.colorScheme
        val secondary = colors.onSurfaceVariant
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // ~78% width gives Chinese chapter titles room to breathe while leaving the dimmed page visible on the right
            val panelWidth = minOf(maxWidth * 0.78f, 420.dp)
            AnimatedVisibility(visibleState = shown, enter = EnterTransition.None, exit = ExitTransition.None) {
                Box(Modifier.fillMaxSize()) {
                    Box(
                        Modifier.fillMaxSize()
                            .animateEnterExit(enter = fadeIn(), exit = fadeOut())
                            .background(Color.Black.copy(alpha = 0.45f))
                            .clickable(interactionSource = null, indication = null, onClick = close),
                    )
                    Surface(
                        Modifier.fillMaxHeight().width(panelWidth)
                            .animateEnterExit(enter = slideInHorizontally { -it }, exit = slideOutHorizontally { -it }),
                        color = colors.background,
                    ) {
                        Column(Modifier.systemBarsPadding()) {
                            // Book header: mini cover, title, author, and whole-book progress
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = Space.L, vertical = Space.M),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                BookCover(
                                    title = bookTitle,
                                    author = bookAuthor,
                                    coverPath = coverPath,
                                    modifier = Modifier.width(42.dp).aspectRatio(COVER_RATIO),
                                )
                                Column(Modifier.weight(1f).padding(start = Space.M)) {
                                    Text(
                                        bookTitle,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val meta = listOfNotNull(
                                        bookAuthor.takeIf { it.isNotBlank() },
                                        ShelfFormat.percent(progress.toDouble()),
                                    ).joinToString(" · ")
                                    Text(meta, fontSize = 12.sp, color = secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Gap(Space.S)
                                    ProgressLine(progress, Modifier.fillMaxWidth())
                                }
                            }
                            HorizontalDivider(color = colors.outlineVariant)

                            // Labeled pill tabs with item counts
                            Row(
                                Modifier.fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = Space.M, vertical = Space.S),
                                horizontalArrangement = Arrangement.spacedBy(Space.XS),
                            ) {
                                tabs.forEach { (tab, label) ->
                                    val active = shownTab == tab
                                    Text(
                                        label,
                                        fontSize = 13.sp,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (active) colors.background else secondary,
                                        maxLines = 1,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (active) colors.onBackground else Color.Transparent)
                                            .clickable { selectedTab = tab }
                                            .padding(horizontal = Space.M, vertical = 7.dp),
                                    )
                                }
                            }
                            HorizontalDivider(color = colors.outlineVariant)

                            if (shownTab == TAB_CONTENTS && chapters.isEmpty()) {
                                Text(context.getString(R.string.no_contents), Modifier.padding(Space.L), color = secondary)
                            } else if (shownTab == TAB_CONTENTS) {
                                LazyColumn(Modifier.weight(1f), state = chapterList) {
                                    itemsIndexed(chapters) { index, chapter ->
                                        val selected = index == currentChapter
                                        val color = if (selected) colors.primary else colors.onSurface
                                        Box(
                                            Modifier.fillMaxWidth()
                                                .background(if (selected) colors.surfaceVariant else Color.Transparent)
                                                .selectable(selected = selected, onClick = { if (onOpenChapter(index)) close() }),
                                        ) {
                                            if (selected) {
                                                Box(
                                                    Modifier.align(Alignment.CenterStart)
                                                        .width(3.dp).height(24.dp)
                                                        .clip(RoundedCornerShape(topEnd = 3.dp, bottomEnd = 3.dp))
                                                        .background(colors.primary),
                                                )
                                            }
                                            Row(
                                                Modifier.fillMaxWidth().padding(
                                                    start = Space.L + Space.L * chapter.depth,
                                                    end = Space.L,
                                                    top = 14.dp,
                                                    bottom = 14.dp,
                                                ),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    chapter.title,
                                                    fontSize = 14.sp,
                                                    color = color,
                                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                chapterPages.getOrNull(index)?.let {
                                                    Text(
                                                        "$it",
                                                        fontSize = 12.sp,
                                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                        color = if (selected) color else secondary,
                                                        modifier = Modifier.padding(start = Space.S),
                                                    )
                                                }
                                            }
                                        }
                                        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.6f))
                                    }
                                }
                                HorizontalDivider(color = colors.outlineVariant)
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = Space.L, vertical = Space.XS),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        context.getString(R.string.chapter_total_count, chapters.size),
                                        fontSize = 12.sp,
                                        color = secondary,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (currentChapter >= 0) {
                                        TextButton(onClick = { scope.launch { chapterList.animateScrollToItem(currentChapter) } }) {
                                            Text(context.getString(R.string.locate_current_chapter), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                        }
                                    }
                                }
                            } else if (shownTab == TAB_ILLUSTRATIONS && illustrations.isNotEmpty()) {
                                IllustrationGrid(illustrations, illustrationThumbnail, onOpenIllustration, Modifier.weight(1f))
                            } else if (shownTab == TAB_NOTES && highlights != null) {
                                if (highlights.isEmpty()) {
                                    Text(context.getString(R.string.no_notes), Modifier.padding(Space.L), color = secondary)
                                } else {
                                    LazyColumn(Modifier.weight(1f), state = highlightList) {
                                        items(highlights, key = { it.id }) { highlight ->
                                            HighlightRow(
                                                highlight,
                                                onClick = { if (onOpenHighlight(highlight)) close() },
                                                onRemove = { onRemoveHighlight(highlight) },
                                            )
                                            HorizontalDivider(color = colors.outlineVariant)
                                        }
                                    }
                                }
                            } else if (bookmarks.isEmpty()) {
                                Text(context.getString(R.string.no_bookmarks), Modifier.padding(Space.L), color = secondary)
                            } else {
                                LazyColumn(Modifier.weight(1f), state = bookmarkList) {
                                    items(bookmarks, key = { it.bookmark.id }) { (bookmark, page) ->
                                        Row(
                                            Modifier.fillMaxWidth().clickable {
                                                if (onOpenBookmark(bookmark)) close()
                                            }.padding(start = Space.L, end = Space.XS, top = Space.S, bottom = Space.S),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text(bookmark.title, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                Text(
                                                    if (page == null) context.getString(R.string.chapter_progress, ShelfFormat.percent(bookmark.progress))
                                                    else context.getString(R.string.page_number, page),
                                                    fontSize = 12.sp,
                                                    color = secondary,
                                                )
                                            }
                                            TextButton(onClick = { onRemoveBookmark(bookmark) }) { Text(context.getString(R.string.delete)) }
                                        }
                                        HorizontalDivider(color = colors.outlineVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A highlight in the notes tab: color bar, marked text, note, chapter and position */
@Composable
private fun HighlightRow(highlight: Highlight, onClick: () -> Unit, onRemove: () -> Unit) {
    val context = LocalContext.current
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).clickable(onClick = onClick)
            .padding(start = Space.L, end = Space.XS, top = Space.M, bottom = Space.M),
    ) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(Color(highlightColor(highlight.color))))
        Column(Modifier.weight(1f).padding(start = Space.S)) {
            Text(highlight.text, fontSize = 14.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (highlight.note.isNotBlank()) {
                Text(
                    highlight.note, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary,
                    maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = Space.XS),
                )
            }
            Text(
                listOfNotNull(highlight.chapter?.takeIf { it.isNotBlank() }, ShelfFormat.percent(highlight.progress)).joinToString(" · "),
                fontSize = 12.sp, color = secondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = Space.XS),
            )
        }
        TextButton(onClick = onRemove, modifier = Modifier.align(Alignment.CenterVertically)) { Text(context.getString(R.string.delete)) }
    }
}
