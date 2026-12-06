package com.bookreader.app.reader

import android.graphics.drawable.Drawable
import android.view.Window
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bookreader.app.R
import com.bookreader.app.data.ReaderPaper
import com.bookreader.app.ui.components.Gap
import com.bookreader.app.ui.components.Space
import com.bookreader.app.ui.components.ToggleRow
import com.bookreader.app.ui.theme.AppIcons
import kotlin.math.roundToInt

/** Left end of the brightness slider: the backlight stays at its lowest and a black veil dims the page further */
internal const val DIM_RANGE = 0.2f

/** Veil opacity at the slider's far left; any darker and text gets hard to read */
private const val MAX_DIM = 0.6f

/** Lowest backlight asked for; 0 turns the screen fully dark on some older devices */
private const val MIN_BACKLIGHT = 0.01f

/**
 * Window brightness (WindowManager.LayoutParams.screenBrightness) for a slider position [level], 0..1.
 * The window value is on the backlight's linear scale while the system slider is perceptual,
 * so the position is squared to make the dim end as fine-grained as the system's
 */
internal fun backlightFor(level: Float): Float {
    val t = ((level - DIM_RANGE) / (1f - DIM_RANGE)).coerceIn(0f, 1f)
    return (t * t).coerceAtLeast(MIN_BACKLIGHT)
}

/** Opacity of the black veil over the reader for a slider position: 0 above [DIM_RANGE], up to [MAX_DIM] at the far left */
internal fun dimFor(level: Float): Float = ((DIM_RANGE - level) / DIM_RANGE).coerceIn(0f, 1f) * MAX_DIM

/** What the reader window shows for the brightness setting: its backlight (null follows the system) and the veil's opacity */
internal data class ScreenBrightness(val backlight: Float?, val dim: Float)

internal fun screenBrightnessFor(level: Float, system: Boolean) =
    if (system) ScreenBrightness(null, 0f) else ScreenBrightness(backlightFor(level), dimFor(level))

/**
 * Applies [brightness] to the reader: the window's backlight, the black [veil] over it, and [pageTurns], whose screenshots
 * already carry the veil. Only this window, so leaving the reader restores the system's brightness
 */
internal fun applyScreenBrightness(window: Window, veil: Drawable, pageTurns: PageTurnLayout, brightness: ScreenBrightness) {
    window.attributes = window.attributes.apply {
        screenBrightness = brightness.backlight ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    }
    veil.alpha = (brightness.dim * 255).roundToInt()
    pageTurns.dim = veil.alpha / 255f
}

/**
 * Brightness slider + pill "自动" toggle: active follows the system brightness while the knob keeps the last chosen position.
 * Any touch on the slider turns off auto, even a tap on the knob that leaves the value as it was
 */
@Composable
private fun BrightnessRow(
    level: Float,
    system: Boolean,
    palette: PaperPalette,
    onLevel: (Float) -> Unit,
    onSystem: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val label = context.getString(R.string.brightness)
    val accent = MaterialTheme.colorScheme.primary
    val ink = Color(palette.pageText)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Space.XL, vertical = Space.XS),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.M),
    ) {
        Icon(AppIcons.Brightness, null, Modifier.size(20.dp), tint = ink.copy(alpha = 0.72f))
        Slider(
            value = level,
            onValueChange = onLevel,
            // Not onLevel(level): this runs right after onValueChange in the same gesture, before [level] has caught up
            onValueChangeFinished = { onSystem(false) },
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = palette.chipBackground,
            ),
            modifier = Modifier.weight(1f).semantics { contentDescription = label },
        )
        Box(
            Modifier
                .clip(CircleShape)
                .background(if (system) accent else Color.Transparent)
                .border(1.dp, if (system) accent else palette.chromeBorder, CircleShape)
                .toggleable(value = system, role = Role.Switch, onValueChange = onSystem)
                .padding(horizontal = Space.M, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                context.getString(R.string.brightness_auto),
                fontSize = 13.sp,
                fontWeight = if (system) FontWeight.SemiBold else FontWeight.Normal,
                color = if (system) MaterialTheme.colorScheme.onPrimary else ink,
            )
        }
    }
}

/** Five paper theme swatches rendered as mini "Aa" cards so light and dark reading surfaces are one tap away */
@Composable
private fun PaperSwatchRow(
    current: ReaderPaper,
    ink: Color,
    onSelect: (ReaderPaper) -> Unit,
) {
    val context = LocalContext.current
    val accent = MaterialTheme.colorScheme.primary
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.XL)) {
        Text(
            context.getString(R.string.paper_theme),
            fontSize = 13.sp,
            color = ink.copy(alpha = 0.65f),
            modifier = Modifier.padding(bottom = Space.S),
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Space.S),
        ) {
            ReaderPaper.entries.forEach { option ->
                val swatch = paperPalette(option)
                val selected = option == current
                val border = if (selected) accent else if (swatch.isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.12f)
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { onSelect(option) }.padding(vertical = Space.XS),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(1.15f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(swatch.pageBackground))
                            .border(if (selected) 2.dp else 1.dp, border, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "Aa",
                            fontSize = 15.sp,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Bold,
                            color = Color(swatch.pageText),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        context.getString(option.label),
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) accent else ink.copy(alpha = 0.78f),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Merged Brightness & Paper sheet ([ReaderSheet]): sits outside the brightness veil so page changes preview live behind it */
@Composable
internal fun ReaderBrightnessDialog(
    level: Float,
    system: Boolean,
    paper: ReaderPaper,
    followTheme: Boolean,
    onLevel: (Float) -> Unit,
    onSystem: (Boolean) -> Unit,
    onPaper: (ReaderPaper) -> Unit,
    onFollowTheme: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val palette = paperPalette(paper)
    val ink = Color(palette.pageText)
    ReaderSheet(
        title = context.getString(R.string.brightness_and_paper),
        onDismiss = onDismiss,
        palette = palette,
    ) {
        BrightnessRow(level, system, palette, onLevel, onSystem)
        Gap(Space.M)
        PaperSwatchRow(paper, ink, onPaper)
        Gap(Space.S)
        Box(Modifier.padding(horizontal = Space.XL)) {
            ToggleRow(
                on = followTheme,
                title = context.getString(R.string.paper_follow_theme),
                subtitle = context.getString(R.string.paper_follow_theme_hint),
                onChange = onFollowTheme,
                titleColor = ink,
                subtitleColor = ink.copy(alpha = 0.65f),
            )
        }
        Gap(Space.M)
    }
}
