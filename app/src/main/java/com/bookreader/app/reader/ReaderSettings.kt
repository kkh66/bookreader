package com.bookreader.app.reader

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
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

/** Reading settings as the panel shows them: the text style, this book's page turn direction and the behavior settings */
internal data class ReaderSettingsState(
    val style: ReadingStyle = ReadingStyle(),
    val rightToLeft: Boolean = false,
    val pageAnimation: PageAnimation = PageAnimation.Curl,
    val volumeKeyPaging: Boolean = false,
    val hideStatusBar: Boolean = false,
    val openLastOnLaunch: Boolean = false,
)

/**
 * Reading settings as a bottom panel over the page ([ReaderSheet]), so text style changes can be seen as they apply
 * [fonts] are the imported fonts registered when the book opened; a PDF or comic has no text style, only its page turn direction
 */
@Composable
internal fun ReaderSettingsDialog(
    format: BookFormat,
    settings: ReaderSettingsState,
    fonts: List<UserFont>,
    onStyleChange: (ReadingStyle) -> Unit,
    onRightToLeftChange: (Boolean) -> Unit,
    onPageAnimationChange: (PageAnimation) -> Unit,
    onVolumeKeyPagingChange: (Boolean) -> Unit,
    onHideStatusBarChange: (Boolean) -> Unit,
    onOpenLastOnLaunchChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    ReaderSheet(context.getString(R.string.reader_settings), onDismiss, Modifier.fillMaxHeight(0.6f)) {
        // Two tabs: text style (adjusted with the page visible) or page turn direction, and reading behavior switches
        TabRow(
            selectedTabIndex = tab,
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.primary,
        ) {
            listOf(if (format == BookFormat.EPUB) context.getString(R.string.text_settings) else context.getString(R.string.page_turn), context.getString(R.string.behavior)).forEachIndexed { index, label ->
                Tab(selected = tab == index, onClick = { tab = index }, text = { Text(label, fontSize = 15.sp) })
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Space.XL)) {
            Gap(Space.S)
            if (tab == 0 && format == BookFormat.EPUB) {
                ReadingStyleControls(settings.style, fonts, onChange = onStyleChange)
            } else if (tab == 0) {
                ReadingDirectionControls(settings.rightToLeft, onChange = onRightToLeftChange)
            } else {
                ReadingBehaviorControls(
                    settings.pageAnimation, settings.volumeKeyPaging, settings.hideStatusBar, settings.openLastOnLaunch,
                    onPageAnimationChange, onVolumeKeyPagingChange, onHideStatusBarChange, onOpenLastOnLaunchChange,
                )
            }
            Gap(Space.L)
        }
    }
}

/**
 * Bottom panel over the page, without dimming, so changes can be seen on the page as they apply:
 * a title with 完成 above [content]; a tap outside the panel closes it. [modifier] sizes the panel
 */
@Composable
internal fun ReaderSheet(title: String, onDismiss: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val context = LocalContext.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(0f) }
        ReaderDialogBars()
        Box(
            Modifier.fillMaxSize().clickable(interactionSource = null, indication = null, onClick = onDismiss),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                Modifier.widthIn(max = 560.dp).fillMaxWidth().then(modifier)
                    // A shade off the page color so the panel's edge shows against the text
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    // The panel takes its own taps so they don't close it
                    .clickable(interactionSource = null, indication = null) {}
                    .navigationBarsPadding(),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(start = Space.XL, end = Space.S, top = Space.S),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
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
internal fun ReaderDialogBars() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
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
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
}
