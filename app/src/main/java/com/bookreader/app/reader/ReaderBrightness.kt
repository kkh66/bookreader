package com.bookreader.app.reader

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color as AndroidColor
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bookreader.app.R
import com.bookreader.app.data.ReaderPaper
import com.bookreader.app.ui.components.Gap
import com.bookreader.app.ui.components.Space
import com.bookreader.app.ui.components.ToggleRow
import com.bookreader.app.ui.theme.AppIcons
import kotlin.math.abs
import kotlin.math.roundToInt

/** Left end of the brightness slider: the backlight stays at its lowest and a black veil dims the page further */
internal const val DIM_RANGE = 0.25f

/** Veil opacity at the slider's far left; leaves enough contrast to read text and adjust the slider back up */
internal const val MAX_DIM = 0.72f

/** Lowest hardware backlight asked for; reaches modern OLED/LCD minimums without sending 0 (which turns off older screens) */
internal const val MIN_BACKLIGHT = 0.002f

/**
 * Window brightness (WindowManager.LayoutParams.screenBrightness) for a slider position [level], 0..1.
 * The window value is on the backlight's linear scale while perception is roughly logarithmic,
 * so a cubic curve makes the dim end fine-grained like the system slider
 */
internal fun backlightFor(level: Float): Float {
    val t = ((level - DIM_RANGE) / (1f - DIM_RANGE)).coerceIn(0f, 1f)
    return (t * t * t).coerceAtLeast(MIN_BACKLIGHT)
}

/** Opacity of the black veil over the reader for a slider position: 0 above [DIM_RANGE], up to [MAX_DIM] at the far left */
internal fun dimFor(level: Float): Float = ((DIM_RANGE - level) / DIM_RANGE).coerceIn(0f, 1f) * MAX_DIM

/** What the reader window shows for the brightness setting: its backlight (null follows the system) and the veil's opacity */
internal data class ScreenBrightness(val backlight: Float?, val dim: Float)

internal fun screenBrightnessFor(level: Float, system: Boolean) =
    if (system) ScreenBrightness(null, 0f) else ScreenBrightness(backlightFor(level), dimFor(level))

/**
 * Applies [brightness] to the reader: the window's backlight, the full-window [veil] over the DecorView,
 * and [pageTurns], whose PixelCopy screenshots already carry the veil. Only this window, so leaving restores system brightness
 */
internal fun applyScreenBrightness(window: Window, veil: View, pageTurns: PageTurnLayout, brightness: ScreenBrightness) {
    val target = brightness.backlight ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    val attrs = window.attributes
    if (attrs.screenBrightness != target) {
        attrs.screenBrightness = target
        window.attributes = attrs
    }
    val alpha = (brightness.dim * 255).roundToInt().coerceIn(0, 255)
    if (alpha == 0) {
        veil.visibility = View.GONE
    } else {
        veil.setBackgroundColor(AndroidColor.argb(alpha, 0, 0, 0))
        veil.visibility = View.VISIBLE
    }
    pageTurns.dim = alpha / 255f
}

/**
 * Wraps the reader's page view to adjust brightness by dragging vertically on the left side of the screen.
 * Taps, horizontal page-turn drags and multi-touch pinch zooms are passed straight through
 */
internal class BrightnessGestureLayout(context: Context) : FrameLayout(context) {
    var gestureEnabled: () -> Boolean = { true }
    var currentLevel: () -> Float = { 0.6f }
    var onDrag: (Float) -> Unit = {}
    var onDragEnd: () -> Unit = {}

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val minZonePx = EDGE_ZONE_MIN_DP * resources.displayMetrics.density

    private var watching = false
    private var dragging = false
    private var activePointerId = MotionEvent.INVALID_POINTER_ID
    private var downX = 0f
    private var downY = 0f
    private var startY = 0f
    private var startLevel = 0f
    private var lastLevel = 0f

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragging = false
                activePointerId = event.getPointerId(0)
                val zoneWidth = maxOf(minZonePx, width * EDGE_ZONE_RATIO)
                downX = event.x
                downY = event.y
                watching = gestureEnabled() && downX <= zoneWidth
            }
            MotionEvent.ACTION_MOVE -> if (watching) {
                val index = event.findPointerIndex(activePointerId)
                if (index < 0) {
                    watching = false
                    return false
                }
                val dx = abs(event.getX(index) - downX)
                val dy = abs(event.getY(index) - downY)
                if (dx > touchSlop && dx >= dy) {
                    watching = false
                } else if (dy > touchSlop && dy > dx * VERTICAL_BIAS) {
                    watching = false
                    dragging = true
                    startY = event.getY(index)
                    startLevel = currentLevel()
                    lastLevel = startLevel
                    parent?.requestDisallowInterceptTouchEvent(true)
                    onDrag(startLevel)
                    return true
                }
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                watching = false
                activePointerId = MotionEvent.INVALID_POINTER_ID
            }
        }
        return false
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!dragging) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_POINTER_DOWN -> finishDrag()
            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(activePointerId)
                if (index < 0) {
                    finishDrag()
                    return true
                }
                val travel = (height * DRAG_TRAVEL_RATIO).coerceAtLeast(1f)
                val level = (startLevel + (startY - event.getY(index)) / travel).coerceIn(0f, 1f)
                if ((lastLevel >= DIM_RANGE && level < DIM_RANGE) || (lastLevel < DIM_RANGE && level >= DIM_RANGE)) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
                lastLevel = level
                onDrag(level)
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (event.getPointerId(event.actionIndex) == activePointerId) finishDrag()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> finishDrag()
        }
        return true
    }

    private fun finishDrag() {
        if (!dragging) return
        dragging = false
        activePointerId = MotionEvent.INVALID_POINTER_ID
        parent?.requestDisallowInterceptTouchEvent(false)
        onDragEnd()
    }

    private companion object {
        const val EDGE_ZONE_RATIO = 0.22f
        const val EDGE_ZONE_MIN_DP = 72f
        const val VERTICAL_BIAS = 1.2f
        const val DRAG_TRAVEL_RATIO = 0.55f
    }
}

/** Floating pill shown briefly near the top while adjusting brightness with the left-edge gesture */
@Composable
internal fun BrightnessHud(
    visible: Boolean,
    level: Float,
    palette: PaperPalette,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val ink = Color(palette.pageText)
    val accent = MaterialTheme.colorScheme.primary
    val dim = dimFor(level)
    val label = if (dim > 0f) {
        context.getString(R.string.brightness_extra_dim, (dim * 100f).roundToInt())
    } else {
        context.getString(R.string.brightness_percent, (level * 100f).roundToInt())
    }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier,
    ) {
        Surface(
            shape = CircleShape,
            color = palette.chromeBackground,
            contentColor = ink,
            border = BorderStroke(1.dp, palette.chromeBorder),
            shadowElevation = 6.dp,
        ) {
            Row(
                Modifier.padding(horizontal = Space.L, vertical = Space.S),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.S),
            ) {
                Icon(AppIcons.Brightness, null, Modifier.size(16.dp), tint = accent)
                Box(
                    Modifier.width(96.dp).height(4.dp).clip(CircleShape).background(palette.chipBackground),
                ) {
                    Box(
                        Modifier.fillMaxWidth(level.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(accent),
                    )
                }
                Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
        }
    }
}

/**
 * Brightness slider + pill "自动" toggle: active follows the system brightness while the knob keeps the last chosen position.
 * A subtle tick marks [DIM_RANGE], where hardware minimum transitions into software extra-dim; light and dark papers remember
 * their own brightness separately
 */
@Composable
private fun BrightnessRow(
    level: Float,
    system: Boolean,
    palette: PaperPalette,
    onLevel: (Float) -> Unit,
    onLevelFinished: () -> Unit,
    onSystem: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val label = context.getString(R.string.brightness)
    val accent = MaterialTheme.colorScheme.primary
    val ink = Color(palette.pageText)
    val dim = dimFor(level)
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.XL, vertical = Space.XS)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.M),
        ) {
            Icon(AppIcons.Brightness, null, Modifier.size(20.dp), tint = ink.copy(alpha = 0.72f))
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Slider(
                    value = level,
                    onValueChange = onLevel,
                    // Not onLevel(level): this runs right after onValueChange in the same gesture, before [level] has caught up
                    onValueChangeFinished = {
                        onSystem(false)
                        onLevelFinished()
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = accent,
                        activeTrackColor = accent,
                        inactiveTrackColor = palette.chipBackground,
                    ),
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
                )
                Canvas(Modifier.matchParentSize()) {
                    val inset = 10.dp.toPx()
                    val x = inset + (size.width - inset * 2).coerceAtLeast(0f) * DIM_RANGE
                    val half = 5.dp.toPx()
                    drawLine(
                        color = ink.copy(alpha = 0.4f),
                        start = Offset(x, size.height / 2f - half),
                        end = Offset(x, size.height / 2f + half),
                        strokeWidth = 1.5.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }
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
        Row(
            Modifier.fillMaxWidth().padding(top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(Space.S),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val status = when {
                system -> context.getString(R.string.theme_system)
                dim > 0f -> context.getString(R.string.brightness_extra_dim, (dim * 100f).roundToInt())
                else -> context.getString(R.string.brightness_hardware_hint)
            }
            val memory = context.getString(if (palette.isDark) R.string.brightness_memory_dark else R.string.brightness_memory_light)
            Text(
                status,
                fontSize = 12.sp,
                color = ink.copy(alpha = 0.6f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(memory, fontSize = 12.sp, color = ink.copy(alpha = 0.6f), maxLines = 1)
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

/** Merged Brightness & Paper sheet ([ReaderSheet]): lives inside the reader's overlay under the full-window veil */
@Composable
internal fun ReaderBrightnessDialog(
    level: Float,
    system: Boolean,
    paper: ReaderPaper,
    followTheme: Boolean,
    onLevel: (Float) -> Unit,
    onLevelFinished: () -> Unit,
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
        BrightnessRow(level, system, palette, onLevel, onLevelFinished, onSystem)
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
