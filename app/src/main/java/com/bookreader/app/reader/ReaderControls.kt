package com.bookreader.app.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bookreader.app.R
import com.bookreader.app.ui.components.Space
import com.bookreader.app.ui.shelf.ShelfFormat
import com.bookreader.app.ui.theme.AppIcons
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Top bar of the reader's menu: back, the book's title, optional search (EPUB), and bookmark toggle */
@Composable
internal fun ReaderHeader(
    visible: Boolean,
    title: String,
    topInset: Dp,
    bookmarked: Boolean,
    palette: PaperPalette,
    onBack: () -> Unit,
    onSearch: (() -> Unit)?,
    onToggleBookmark: () -> Unit,
) {
    val context = LocalContext.current
    val ink = Color(palette.pageText)
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically { -it / 2 },
        exit = fadeOut() + slideOutVertically { -it / 2 },
    ) {
        Surface(color = palette.chromeBackground, contentColor = ink) {
            // When the status bar overlays the top bar, the bar's background extends under it and the content moves down
            Column(Modifier.padding(top = topInset)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = Space.S, vertical = Space.XS),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) { Icon(AppIcons.ArrowBack, context.getString(R.string.back), tint = ink) }
                    Text(
                        title,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = Space.S),
                    )
                    onSearch?.let {
                        IconButton(onClick = it) { Icon(AppIcons.Search, context.getString(R.string.search), tint = ink) }
                    }
                    IconButton(onClick = onToggleBookmark) {
                        Icon(
                            if (bookmarked) AppIcons.BookmarkFilled else AppIcons.Bookmark,
                            if (bookmarked) context.getString(R.string.remove_bookmark) else context.getString(R.string.add_bookmark),
                            tint = if (bookmarked) MaterialTheme.colorScheme.primary else ink,
                        )
                    }
                }
                HorizontalDivider(color = palette.chromeBorder)
            }
        }
    }
}

/** After the progress slider's jump, how long it keeps the released position before following the real progress again */
private const val SEEK_SETTLE_MS = 500L

/**
 * Bottom floating control island: live chapter seek preview, one-tap return-to-previous-spot pill,
 * chapter navigation + whole-book slider, and 4 balanced action buttons below
 */
@Composable
internal fun ReaderControls(
    visible: Boolean,
    progress: Float,
    hasChapters: Boolean,
    isEpub: Boolean,
    palette: PaperPalette,
    chapterPreview: (Float) -> String?,
    returnPoint: ReturnPoint?,
    onReturnPrevious: () -> Unit,
    onDismissReturn: () -> Unit,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onSeek: suspend (Float) -> Boolean,
    onOpenContents: () -> Unit,
    onOpenBrightness: () -> Unit,
    onOpenTypography: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ink = Color(palette.pageText)
    val accent = MaterialTheme.colorScheme.primary
    // Slider position while dragging; after release and the jump, it waits a moment before handing back to the real progress
    var seeking by remember { mutableStateOf<Float?>(null) }
    var seekJob by remember { mutableStateOf<Job?>(null) }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = Space.M, vertical = Space.M),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // While dragging the progress bar, preview the target chapter title and percentage above the island
            seeking?.let { value ->
                val chapter = chapterPreview(value)
                val pct = ShelfFormat.percent(value.toDouble())
                Surface(
                    shape = CircleShape,
                    color = palette.chromeBackground,
                    contentColor = ink,
                    border = BorderStroke(1.dp, palette.chromeBorder),
                    shadowElevation = 4.dp,
                    modifier = Modifier.padding(bottom = Space.S),
                ) {
                    Row(
                        Modifier.padding(horizontal = Space.L, vertical = Space.S),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Space.S),
                    ) {
                        if (chapter != null) {
                            Text(
                                chapter,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 220.dp),
                            )
                        }
                        Text(pct, fontSize = 13.sp, color = accent, fontWeight = FontWeight.SemiBold)
                    }
                }
            } ?: returnPoint?.let { point ->
                // After a jump, offer one-tap return so exploring chapters or skimming never loses the reading spot
                val targetLabel = point.label ?: context.getString(R.string.previous_position)
                Surface(
                    shape = CircleShape,
                    color = palette.chromeBackground,
                    contentColor = ink,
                    border = BorderStroke(1.dp, palette.chromeBorder),
                    shadowElevation = 4.dp,
                    modifier = Modifier.padding(bottom = Space.S),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            Modifier.clip(CircleShape)
                                .clickable(onClick = onReturnPrevious)
                                .padding(start = Space.M, end = Space.S, top = Space.S, bottom = Space.S),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(AppIcons.Undo, null, Modifier.size(16.dp), tint = accent)
                            Spacer(Modifier.width(Space.XS))
                            Text(
                                context.getString(R.string.return_previous_position, targetLabel),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 220.dp),
                            )
                        }
                        Icon(
                            AppIcons.Close,
                            context.getString(R.string.close),
                            tint = ink.copy(alpha = 0.6f),
                            modifier = Modifier.padding(end = Space.S).size(24.dp).clip(CircleShape)
                                .clickable(onClick = onDismissReturn).padding(Space.XS),
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(22.dp),
                color = palette.chromeBackground,
                contentColor = ink,
                border = BorderStroke(1.dp, palette.chromeBorder),
                shadowElevation = 8.dp,
                modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
            ) {
                Column(Modifier.padding(horizontal = Space.S, vertical = Space.S)) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = Space.XS),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (hasChapters) {
                            TextButton(onClick = onPreviousChapter) {
                                Text(context.getString(R.string.previous_chapter), fontSize = 13.sp, color = ink.copy(alpha = 0.85f))
                            }
                        }
                        Slider(
                            value = seeking ?: progress,
                            onValueChange = {
                                seekJob?.cancel()
                                seeking = it
                            },
                            onValueChangeFinished = {
                                seeking?.let { target ->
                                    seekJob = scope.launch {
                                        if (onSeek(target)) delay(SEEK_SETTLE_MS)
                                        seeking = null
                                    }
                                }
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = accent,
                                activeTrackColor = accent,
                                inactiveTrackColor = palette.chipBackground,
                            ),
                            modifier = Modifier.weight(1f).padding(horizontal = Space.XS),
                        )
                        if (hasChapters) {
                            TextButton(onClick = onNextChapter) {
                                Text(context.getString(R.string.next_chapter), fontSize = 13.sp, color = ink.copy(alpha = 0.85f))
                            }
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth().padding(top = Space.XS),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ControlAction(
                            icon = AppIcons.List,
                            label = context.getString(R.string.contents),
                            tint = ink,
                            modifier = Modifier.weight(1f),
                            onClick = onOpenContents,
                        )
                        ControlAction(
                            icon = AppIcons.Brightness,
                            label = context.getString(R.string.brightness_and_paper),
                            tint = ink,
                            modifier = Modifier.weight(1f),
                            onClick = onOpenBrightness,
                        )
                        if (isEpub) {
                            ControlTextAction(
                                glyph = "Aa",
                                label = context.getString(R.string.typography),
                                tint = ink,
                                modifier = Modifier.weight(1f),
                                onClick = onOpenTypography,
                            )
                        } else {
                            ControlAction(
                                icon = AppIcons.Tune,
                                label = context.getString(R.string.page_turn),
                                tint = ink,
                                modifier = Modifier.weight(1f),
                                onClick = onOpenTypography,
                            )
                        }
                        ControlAction(
                            icon = AppIcons.Settings,
                            label = context.getString(R.string.more),
                            tint = ink,
                            modifier = Modifier.weight(1f),
                            onClick = onOpenSettings,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ControlAction(
    icon: ImageVector,
    label: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = Space.S),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.XS),
    ) {
        Icon(icon, label, Modifier.size(21.dp), tint = tint.copy(alpha = 0.9f))
        Text(label, fontSize = 11.sp, color = tint.copy(alpha = 0.78f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ControlTextAction(
    glyph: String,
    label: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = Space.S),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.XS),
    ) {
        Text(
            glyph,
            fontSize = 17.sp,
            lineHeight = 21.sp,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.Bold,
            color = tint.copy(alpha = 0.9f),
        )
        Text(label, fontSize = 11.sp, color = tint.copy(alpha = 0.78f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
