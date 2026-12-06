package com.bookreader.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bookreader.app.R
import com.bookreader.app.data.ReadingRhythm
import com.bookreader.app.data.ReadingStyle
import com.bookreader.app.data.UserFont
import com.bookreader.app.ui.theme.AppIcons
import java.util.Locale
import kotlin.math.roundToInt

private val FONT_SIZE_RANGE = 0.7..2.0
private const val FONT_SIZE_STEP = 0.05

/**
 * Font choice + A-/A+ size stepper + 3 curated spacing rhythm presets + collapsible fine-tuning sliders,
 * shared by the reader's typography sheet ([collapsibleFineTuning] = true to keep the page visible) and Me → 阅读样式
 */
@Composable
fun ReadingStyleControls(
    style: ReadingStyle,
    fonts: List<UserFont>,
    onChange: (ReadingStyle) -> Unit,
    collapsibleFineTuning: Boolean = false,
) {
    val context = LocalContext.current
    var fineTuningOpen by rememberSaveable { mutableStateOf(!collapsibleFineTuning) }
    val choices = listOf(
        null to context.getString(R.string.book_default),
        ReadingStyle.SERIF to context.getString(R.string.serif),
        ReadingStyle.SANS_SERIF to context.getString(R.string.sans_serif),
    ) + fonts.map { it.family to it.name }

    Column(verticalArrangement = Arrangement.spacedBy(Space.M)) {
        // Font family strip + compact reset on the same row
        Column(verticalArrangement = Arrangement.spacedBy(Space.S)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    context.getString(R.string.font),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { onChange(ReadingStyle()) }) {
                    Text(context.getString(R.string.reset_book_defaults), fontSize = 13.sp)
                }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(Space.S),
            ) {
                choices.forEach { (family, label) ->
                    ChoiceChip(label, selected = style.fontFamily == family) { onChange(style.copy(fontFamily = family)) }
                }
            }
        }

        // Quick A- / A+ font size stepper: instant single-tap steps instead of hunting along a slider
        FontSizeStepper(
            size = style.fontSize,
            onStep = { delta ->
                val next = snap(style.fontSize + delta, FONT_SIZE_RANGE, FONT_SIZE_STEP)
                if (next != style.fontSize) onChange(style.copy(fontSize = next))
            },
        )

        // Curated spacing rhythm presets (Compact / Comfort / Airy)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.S)) {
            val active = style.rhythm
            val colors = MaterialTheme.colorScheme
            ReadingRhythm.entries.forEach { preset ->
                val selected = preset == active
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) colors.background else colors.background.copy(alpha = 0.55f))
                        .border(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) colors.primary else colors.outlineVariant,
                            shape = RoundedCornerShape(14.dp),
                        )
                        .clickable { onChange(style.withRhythm(preset)) }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        context.getString(preset.label),
                        fontSize = 14.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) colors.primary else colors.onSurface,
                    )
                }
            }
        }

        // Collapsible fine-tuning sliders so the reader sheet stays low-profile unless detailed tuning is wanted
        if (collapsibleFineTuning) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { fineTuningOpen = !fineTuningOpen }
                    .padding(vertical = Space.XS),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    context.getString(R.string.fine_tuning),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    AppIcons.ArrowDropDown,
                    null,
                    Modifier.size(20.dp).rotate(if (fineTuningOpen) 180f else 0f),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        AnimatedVisibility(visible = fineTuningOpen) {
            Column(verticalArrangement = Arrangement.spacedBy(Space.XS)) {
                StyleSlider(
                    context.getString(R.string.font_weight), style.fontWeight, 0.5..2.0, 0.25, default = 1.0,
                    label = { "${(it * 100).roundToInt()}%" },
                ) { onChange(style.copy(fontWeight = it)) }
                StyleSlider(
                    context.getString(R.string.line_height), style.lineHeight, 1.0..2.0, 0.1, default = 1.5,
                    label = { decimal(it) },
                ) { onChange(style.copy(lineHeight = it)) }
                StyleSlider(
                    context.getString(R.string.paragraph_spacing), style.paragraphSpacing, 0.0..2.0, 0.1, default = 0.5,
                    label = { decimal(it) },
                ) { onChange(style.copy(paragraphSpacing = it)) }
                StyleSlider(
                    context.getString(R.string.page_margins), style.pageMargins, 0.0..3.0, 0.25,
                    label = { decimal(it) },
                ) { onChange(style.copy(pageMargins = it)) }
            }
        }
    }
}

@Composable
private fun FontSizeStepper(size: Double, onStep: (Double) -> Unit) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val canDecrease = size > FONT_SIZE_RANGE.start + 0.001
    val canIncrease = size < FONT_SIZE_RANGE.endInclusive - 0.001
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.S),
    ) {
        val decreaseLabel = context.getString(R.string.decrease_font_size)
        val increaseLabel = context.getString(R.string.increase_font_size)
        Box(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.background)
                .clickable(enabled = canDecrease) { onStep(-FONT_SIZE_STEP) }
                .padding(vertical = 10.dp)
                .semantics { contentDescription = decreaseLabel },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "A-",
                fontSize = 15.sp,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface.copy(alpha = if (canDecrease) 1f else 0.35f),
            )
        }
        Text(
            "${(size * 100).roundToInt()}%",
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(64.dp),
        )
        Box(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.background)
                .clickable(enabled = canIncrease) { onStep(FONT_SIZE_STEP) }
                .padding(vertical = 10.dp)
                .semantics { contentDescription = increaseLabel },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "A+",
                fontSize = 16.sp,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface.copy(alpha = if (canIncrease) 1f else 0.35f),
            )
        }
    }
}

/** Page turn direction of a PDF or comic: left to right, or right to left as in Japanese manga; saved for the book */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReadingDirectionControls(rightToLeft: Boolean, onChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(Space.S)) {
        Text(context.getString(R.string.reading_direction), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.S), verticalArrangement = Arrangement.spacedBy(Space.S)) {
            ChoiceChip(context.getString(R.string.left_to_right), selected = !rightToLeft) { onChange(false) }
            ChoiceChip(context.getString(R.string.right_to_left), selected = rightToLeft) { onChange(true) }
        }
        Text(context.getString(R.string.book_only), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun decimal(value: Double) = String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')

/** Neutral ink-filled pill when selected so the accent color stays restrained for progress and key focal cues */
@Composable
internal fun ChoiceChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Text(
        text,
        fontSize = 14.sp,
        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
        color = if (selected) colors.background else colors.onSurface,
        maxLines = 1,
        modifier = Modifier.clip(CircleShape)
            .background(if (selected) colors.onBackground else colors.background)
            .clickable(onClick = onClick)
            .padding(horizontal = Space.M, vertical = Space.S),
    )
}

/**
 * Label + slider + value; a null [value] shows 默认 with the knob at [default]
 * The page only re-lays out when the knob is released, not on every step of the drag
 */
@Composable
private fun StyleSlider(
    title: String,
    value: Double?,
    range: ClosedFloatingPointRange<Double>,
    step: Double,
    default: Double = range.start,
    label: (Double) -> String,
    onChange: (Double) -> Unit,
) {
    val context = LocalContext.current
    var dragging by remember { mutableStateOf<Float?>(null) }
    val shown = dragging?.toDouble() ?: value
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = 14.sp, modifier = Modifier.width(52.dp))
        Slider(
            value = dragging ?: (value ?: default).toFloat(),
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                dragging?.let { onChange(snap(it.toDouble(), range, step)) }
                dragging = null
            },
            valueRange = range.start.toFloat()..range.endInclusive.toFloat(),
            steps = ((range.endInclusive - range.start) / step).roundToInt() - 1,
            // Snap to steps without drawing a dot for each one
            colors = SliderDefaults.colors(activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent),
            modifier = Modifier.weight(1f),
        )
        Text(
            shown?.let { label(snap(it, range, step)) } ?: context.getString(R.string.default_value),
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
            modifier = Modifier.width(48.dp),
        )
    }
}

/** Rounds to the slider's step so stored values don't carry float noise like 1.4999999 */
private fun snap(value: Double, range: ClosedFloatingPointRange<Double>, step: Double) =
    (range.start + ((value - range.start) / step).roundToInt() * step).coerceIn(range)
