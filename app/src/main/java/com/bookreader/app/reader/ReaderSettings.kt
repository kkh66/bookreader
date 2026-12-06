package com.bookreader.app.reader

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.bookreader.app.R
import com.bookreader.app.data.BookFormat
import com.bookreader.app.data.PageAnimation
import com.bookreader.app.data.ReadingStyle
import com.bookreader.app.data.UserFont
import com.bookreader.app.ui.components.Gap
import com.bookreader.app.ui.components.ReadingBehaviorControls
import com.bookreader.app.ui.components.ReadingDirectionControls
import com.bookreader.app.ui.components.ReadingStyleControls
import com.bookreader.app.ui.components.Space

/** Reading settings as the panels show them: text style, this book's page turn direction and behavior toggles */
internal data class ReaderSettingsState(
    val style: ReadingStyle = ReadingStyle(),
    val rightToLeft: Boolean = false,
    val pageAnimation: PageAnimation = PageAnimation.Curl,
    val volumeKeyPaging: Boolean = false,
    val hideStatusBar: Boolean = false,
    val openLastOnLaunch: Boolean = false,
)

/**
 * Streamlined typography / page-direction sheet ([ReaderSheet]): wraps compactly so the reading page stays mostly visible
 * while adjusting font, A-/A+ size, spacing rhythm, or collapsible fine-tuning sliders
 */
@Composable
internal fun ReaderTypographyDialog(
    format: BookFormat,
    settings: ReaderSettingsState,
    fonts: List<UserFont>,
    palette: PaperPalette,
    onStyleChange: (ReadingStyle) -> Unit,
    onRightToLeftChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.56f).dp
    val title = if (format == BookFormat.EPUB) context.getString(R.string.typography) else context.getString(R.string.page_turn)
    ReaderSheet(title, onDismiss, palette = palette, modifier = Modifier.heightIn(max = maxHeight)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Space.XL)) {
            if (format == BookFormat.EPUB) {
                ReadingStyleControls(
                    style = settings.style,
                    fonts = fonts,
                    onChange = onStyleChange,
                    collapsibleFineTuning = true,
                )
            } else {
                ReadingDirectionControls(settings.rightToLeft, onChange = onRightToLeftChange)
            }
            Gap(Space.L)
        }
    }
}

/**
 * Reader behavior settings sheet ([ReaderSheet]): page turn animation, volume keys, status bar and launch behavior
 */
@Composable
internal fun ReaderSettingsDialog(
    settings: ReaderSettingsState,
    palette: PaperPalette,
    onPageAnimationChange: (PageAnimation) -> Unit,
    onVolumeKeyPagingChange: (Boolean) -> Unit,
    onHideStatusBarChange: (Boolean) -> Unit,
    onOpenLastOnLaunchChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.58f).dp
    ReaderSheet(context.getString(R.string.reader_settings), onDismiss, palette = palette, modifier = Modifier.heightIn(max = maxHeight)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Space.XL)) {
            ReadingBehaviorControls(
                settings.pageAnimation, settings.volumeKeyPaging, settings.hideStatusBar, settings.openLastOnLaunch,
                onPageAnimationChange, onVolumeKeyPagingChange, onHideStatusBarChange, onOpenLastOnLaunchChange,
            )
            Gap(Space.L)
        }
    }
}

/**
 * Bottom panel over the page, without dimming, so changes can be seen on the page as they apply:
 * drag handle pill + title with 完成 above [content]; a tap outside the panel closes it
 */
@Composable
internal fun ReaderSheet(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    palette: PaperPalette? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val context = LocalContext.current
    val sheetShape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    val surfaceColor = palette?.chromeBackground ?: MaterialTheme.colorScheme.surfaceVariant
    val borderColor = palette?.chromeBorder ?: MaterialTheme.colorScheme.outlineVariant
    val titleColor = palette?.let { Color(it.pageText) } ?: MaterialTheme.colorScheme.onSurface
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(0f) }
        ReaderDialogBars(dark = palette?.isDark)
        Box(
            Modifier.fillMaxSize().clickable(interactionSource = null, indication = null, onClick = onDismiss),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                Modifier.widthIn(max = 560.dp).fillMaxWidth().then(modifier)
                    .clip(sheetShape)
                    .background(surfaceColor)
                    .border(1.dp, borderColor, sheetShape)
                    // The panel takes its own taps so they don't close it
                    .clickable(interactionSource = null, indication = null) {}
                    .navigationBarsPadding(),
            ) {
                Box(
                    Modifier.align(Alignment.CenterHorizontally).padding(top = Space.S)
                        .size(width = 36.dp, height = 4.dp).clip(CircleShape)
                        .background(titleColor.copy(alpha = 0.2f)),
                )
                Row(
                    Modifier.fillMaxWidth().padding(start = Space.XL, end = Space.S, top = Space.XS),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = titleColor, modifier = Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text(context.getString(R.string.done)) }
                }
                content()
            }
        }
    }
}

/**
 * Called inside a reader dialog: the dialog window would otherwise draw the theme's status / navigation bar colors and the system's
 * contrast scrim at the screen edges, on a window the brightness veil doesn't cover, so they'd glow over a dimmed page.
 * Its bars go transparent like the reader's, keeping the reader's bar icon colors
 */
@Composable
internal fun ReaderDialogBars(dark: Boolean? = null) {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    val isDark = dark ?: (MaterialTheme.colorScheme.background.luminance() < 0.5f)
    SideEffect {
        @Suppress("DEPRECATION")
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !isDark
            isAppearanceLightNavigationBars = !isDark
        }
    }
}
