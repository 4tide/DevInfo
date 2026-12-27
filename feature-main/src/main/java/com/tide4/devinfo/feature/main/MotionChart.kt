/*
 * Copyright (C) 2026 4tide
 *
 * SPDX-License-Identifier: LicenseRef-MITNC-1.1
 */

package com.tide4.devinfo.feature.main

import com.tide4.devinfo.core.model.MotionSensorSample
import com.tide4.devinfo.core.model.MotionSensorSnapshot
import com.tide4.devinfo.core.model.MotionSensorType
import kotlin.math.absoluteValue

/** 暂时断流只切换显示来源，保留用户的选择，恢复采样后自动切回。 */
internal fun MotionSensorSnapshot.chartSource(preferred: MotionSensorType): MotionSensorType? =
    when {
        gyroscope == null -> accelerometer?.type
        accelerometer == null -> MotionSensorType.GYROSCOPE
        else -> preferred
    }

/**
 * 输入来自 MotionSensorSampleBuffer，入队时已排除非有限读数。按选中传感器的样本顺序等距绘制。
 * 第一遍计算对称量程和点数，第二遍同时输出三轴，避免为每个读数装箱或复制历史。
 */
internal inline fun List<MotionSensorSample>.forEachMotionPoint(
    source: MotionSensorType,
    width: Float,
    middle: Float,
    halfHeight: Float,
    emit: (index: Int, x: Float, axisX: Float, axisY: Float, axisZ: Float) -> Unit,
) {
    var count = 0
    var peak = 0.05f
    for (i in indices) {
        val sample = this[i]
        if (sample.type != source) continue
        count++
        peak = maxOf(peak, maxOf(sample.x.absoluteValue, sample.y.absoluteValue, sample.z.absoluteValue))
    }
    if (count == 0) return
    val step = if (count > 1) width / (count - 1) else 0f
    val scale = halfHeight / peak
    var index = 0
    for (i in indices) {
        val sample = this[i]
        if (sample.type != source) continue
        emit(
            index,
            if (count == 1) width / 2f else index * step,
            middle - sample.x * scale,
            middle - sample.y * scale,
            middle - sample.z * scale,
        )
        index++
    }
}
