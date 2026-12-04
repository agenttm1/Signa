package com.tmmedia.watermark.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tmmedia.watermark.model.ColorMode
import com.tmmedia.watermark.model.OutputFormat
import com.tmmedia.watermark.model.WatermarkPosition
import com.tmmedia.watermark.model.WatermarkSettings
import kotlin.math.roundToInt

/**
 * Sve postavke aktivnog preseta. Svaka promjena odmah ide u ViewModel
 * (koji radi debounce i osvježava pregled uživo).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsPanel(
    settings: WatermarkSettings,
    enabled: Boolean,
    onUpdate: ((WatermarkSettings) -> WatermarkSettings) -> Unit,
    onImportCustom: () -> Unit,
    onClearCustom: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionTitle("Položaj")
        PositionGrid(
            selected = settings.position,
            enabled = enabled,
            onSelect = { pos -> onUpdate { it.copy(position = pos) } },
        )
        Text(
            settings.position.label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        SectionTitle("Izgled")
        LabeledSlider(
            label = "Veličina",
            valueText = "${settings.sizePercent.roundToInt()} % širine",
            value = settings.sizePercent,
            range = 5f..50f,
            enabled = enabled,
            onChange = { v -> onUpdate { it.copy(sizePercent = v.roundToInt().toFloat()) } },
        )
        LabeledSlider(
            label = "Margina",
            valueText = "${"%.1f".format(settings.marginPercent)} %",
            value = settings.marginPercent,
            range = 0f..15f,
            enabled = enabled,
            onChange = { v -> onUpdate { it.copy(marginPercent = (v * 2).roundToInt() / 2f) } },
        )
        LabeledSlider(
            label = "Prozirnost",
            valueText = "${settings.opacityPercent.roundToInt()} %",
            value = settings.opacityPercent,
            range = 10f..100f,
            enabled = enabled,
            onChange = { v -> onUpdate { it.copy(opacityPercent = v.roundToInt().toFloat()) } },
        )

        SectionTitle("Boja")
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            val modes = ColorMode.entries
            modes.forEachIndexed { i, mode ->
                SegmentedButton(
                    selected = settings.colorMode == mode,
                    onClick = { onUpdate { it.copy(colorMode = mode) } },
                    shape = SegmentedButtonDefaults.itemShape(index = i, count = modes.size),
                    enabled = enabled,
                ) { Text(mode.label) }
            }
        }
        if (settings.colorMode == ColorMode.AUTO) {
            LabeledSlider(
                label = "Prag svjetline",
                valueText = "${settings.luminanceThresholdPercent.roundToInt()}",
                value = settings.luminanceThresholdPercent,
                range = 0f..100f,
                enabled = enabled,
                onChange = { v -> onUpdate { it.copy(luminanceThresholdPercent = v.roundToInt().toFloat()) } },
            )
            Text(
                "Ako je podloga tamnija od praga, koristi se bijeli watermark, inače crni.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SwitchRow(
            label = "Tanki obrub suprotne boje",
            checked = settings.outlineEnabled,
            enabled = enabled,
            onChange = { v -> onUpdate { it.copy(outlineEnabled = v) } },
        )

        SectionTitle("Vlastiti watermark")
        if (settings.customWatermarkPath != null) {
            Text(
                "Koristi se tvoj PNG watermark (boja se ne mijenja automatski).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onImportCustom, enabled = enabled) {
                Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Uvezi vlastiti PNG")
            }
            if (settings.customWatermarkPath != null) {
                TextButton(onClick = onClearCustom, enabled = enabled) {
                    Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Vrati TM Media watermark")
                }
            }
        }

        SectionTitle("Izlaz")
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            val formats = OutputFormat.entries
            formats.forEachIndexed { i, format ->
                SegmentedButton(
                    selected = settings.outputFormat == format,
                    onClick = { onUpdate { it.copy(outputFormat = format) } },
                    shape = SegmentedButtonDefaults.itemShape(index = i, count = formats.size),
                    enabled = enabled,
                ) { Text(format.label) }
            }
        }
        if (settings.outputFormat == OutputFormat.JPEG) {
            LabeledSlider(
                label = "JPEG kvaliteta",
                valueText = "${settings.jpegQuality}",
                value = settings.jpegQuality.toFloat(),
                range = 90f..100f,
                steps = 9,
                enabled = enabled,
                onChange = { v -> onUpdate { it.copy(jpegQuality = v.roundToInt()) } },
            )
        }
        SwitchRow(
            label = "Ukloni lokaciju (GPS) iz EXIF-a",
            checked = settings.stripGps,
            enabled = enabled,
            onChange = { v -> onUpdate { it.copy(stripGps = v) } },
        )
        Spacer(Modifier.size(8.dp))
    }
}

@Composable
private fun SectionTitle(text: String) {
    Column(Modifier.padding(top = 12.dp, bottom = 4.dp)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            text,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

/** Mreža 3x3 koja predstavlja fotku: aktivna su samo četiri kuta i sredina. */
@Composable
private fun PositionGrid(
    selected: WatermarkPosition,
    enabled: Boolean,
    onSelect: (WatermarkPosition) -> Unit,
) {
    val cells = listOf(
        listOf(WatermarkPosition.TOP_LEFT, null, WatermarkPosition.TOP_RIGHT),
        listOf(null, WatermarkPosition.CENTER, null),
        listOf(WatermarkPosition.BOTTOM_LEFT, null, WatermarkPosition.BOTTOM_RIGHT),
    )
    Column(
        modifier = Modifier
            .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outline), RoundedCornerShape(10.dp))
            .padding(6.dp)
            .alpha(if (enabled) 1f else 0.5f),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        cells.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { pos ->
                    val isSel = pos == selected
                    Box(
                        modifier = Modifier
                            .size(width = 52.dp, height = 36.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                when {
                                    pos == null -> MaterialTheme.colorScheme.surfaceContainerLow
                                    isSel -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.surfaceContainerHighest
                                },
                            )
                            .then(
                                if (pos != null) {
                                    Modifier.clickable(
                                        enabled = enabled,
                                        role = Role.RadioButton,
                                        onClickLabel = pos.label,
                                    ) { onSelect(pos) }
                                } else Modifier,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (pos != null) {
                            Box(
                                Modifier
                                    .size(width = 18.dp, height = 6.dp)
                                    .background(
                                        if (isSel) MaterialTheme.colorScheme.onPrimary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        RoundedCornerShape(2.dp),
                                    ),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    onChange: (Float) -> Unit,
    steps: Int = 0,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(
                valueText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            steps = steps,
            enabled = enabled,
        )
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Switch) { onChange(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}
