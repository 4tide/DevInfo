/*
 * Copyright (C) 2026 4tide
 *
 * SPDX-License-Identifier: LicenseRef-MITNC-1.1
 */

package com.tide4.devinfo.feature.main

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tide4.devinfo.core.model.MotionSensorSample
import com.tide4.devinfo.core.model.MotionSensorSnapshot
import com.tide4.devinfo.core.model.MotionSensorType
import com.tide4.devinfo.ui.DevInfoCard
import com.tide4.devinfo.ui.DevInfoCardLevel
import java.math.RoundingMode
import java.text.NumberFormat
import kotlinx.coroutines.flow.StateFlow

/** 只有实时卡片订阅高频快照。只保存传感器选择，不保存读数或重启监听。 */
@Composable
internal fun MotionSensorSection(motionSensors: StateFlow<MotionSensorSnapshot>) {
    val snapshot by motionSensors.collectAsStateWithLifecycle()
    var preferred by rememberSaveable { mutableStateOf(MotionSensorType.GYROSCOPE) }
    val source = snapshot.chartSource(preferred)
    DevInfoCard(level = DevInfoCardLevel.CARD, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = stringResource(R.string.hardware_sensor_live),
                style = MaterialTheme.typography.titleMediumEmphasized,
            )
            Column(Modifier.selectableGroup()) {
                MotionReadingRow(
                    label = stringResource(R.string.hardware_sensor_accelerometer),
                    sample = snapshot.accelerometer,
                    selected = source == MotionSensorType.ACCELEROMETER,
                ) { preferred = MotionSensorType.ACCELEROMETER }
                MotionReadingRow(
                    label = stringResource(R.string.hardware_sensor_gyroscope),
                    sample = snapshot.gyroscope,
                    selected = source == MotionSensorType.GYROSCOPE,
                ) { preferred = MotionSensorType.GYROSCOPE }
            }
            if (source == null) {
                Box(Modifier.fillMaxWidth().height(136.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(R.string.hardware_sensor_no_readings),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                SensorHistoryGraph(snapshot.samples, source)
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    SensorLegend(stringResource(R.string.hardware_axis_x), MaterialTheme.colorScheme.primary)
                    SensorLegend(stringResource(R.string.hardware_axis_y), MaterialTheme.colorScheme.secondary)
                    SensorLegend(stringResource(R.string.hardware_axis_z), MaterialTheme.colorScheme.tertiary)
                }
            }
        }
    }
}

@Composable
private fun MotionReadingRow(
    label: String,
    sample: MotionSensorSample?,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val locale = LocalLocale.current.platformLocale
    val format = remember(locale) {
        NumberFormat.getNumberInstance(locale).apply {
            isGroupingUsed = false
            minimumFractionDigits = 2
            maximumFractionDigits = 2
            roundingMode = RoundingMode.HALF_UP
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(MaterialTheme.shapes.medium)
            .selectable(selected, enabled = sample != null, role = Role.RadioButton, onClick = onSelect)
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, enabled = sample != null)
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = sample?.let {
                    "X ${format.format(it.x.toDouble())}  ·  " +
                        "Y ${format.format(it.y.toDouble())}  ·  Z ${format.format(it.z.toDouble())}"
                } ?: stringResource(R.string.status_unavailable),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// Offset 保存在独立字段中，避免逐点写入泛型数组导致装箱。
private class AxisPath {
    val path = Path()
    var endpoint = Offset.Unspecified
        private set

    fun reset() {
        path.reset()
        endpoint = Offset.Unspecified
    }

    fun add(index: Int, x: Float, y: Float) {
        if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        endpoint = Offset(x, y)
    }
}

/** 三条路径由当前图表独占，同一快照重绘时直接复用。末端圆点也能显示首个样本。 */
@Composable
private fun SensorHistoryGraph(samples: List<MotionSensorSample>, source: MotionSensorType) {
    val colors = MaterialTheme.colorScheme
    val palette = remember(colors) { arrayOf(colors.primary, colors.secondary, colors.tertiary) }
    val paths = remember { Array(3) { AxisPath() } }
    Spacer(
        Modifier
            .fillMaxWidth()
            .height(136.dp)
            .drawWithCache {
                val middle = size.height / 2f
                val halfHeight = (middle - 4.dp.toPx()).coerceAtLeast(0f)
                val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                val radius = 3.dp.toPx()
                paths.forEach { it.reset() }
                samples.forEachMotionPoint(source, size.width - radius, middle, halfHeight) { i, x, a, b, c ->
                    paths[0].add(i, x, a)
                    paths[1].add(i, x, b)
                    paths[2].add(i, x, c)
                }
                onDrawBehind {
                    drawLine(
                        color = colors.primary.copy(alpha = 0.25f),
                        start = Offset(0f, middle),
                        end = Offset(size.width, middle),
                        strokeWidth = 1.dp.toPx(),
                    )
                    for (axis in paths.indices) {
                        drawPath(paths[axis].path, palette[axis], style = stroke)
                        if (paths[axis].endpoint != Offset.Unspecified) {
                            drawCircle(palette[axis], radius, paths[axis].endpoint)
                        }
                    }
                }
            },
    )
}

@Composable
private fun SensorLegend(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Canvas(Modifier.size(8.dp)) { drawCircle(color) }
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}
