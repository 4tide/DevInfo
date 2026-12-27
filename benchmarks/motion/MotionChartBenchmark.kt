/*
 * Copyright (C) 2026 4tide
 *
 * SPDX-License-Identifier: LicenseRef-MITNC-1.1
 */

package com.tide4.devinfo.feature.main

import com.sun.management.ThreadMXBean
import com.tide4.devinfo.core.model.MotionSensorSample
import com.tide4.devinfo.core.model.MotionSensorType
import java.lang.management.ManagementFactory
import kotlin.math.absoluteValue
import kotlin.math.sin

private const val WIDTH = 960f
private const val MIDDLE = 200f
private const val HALF_HEIGHT = 188f
private const val BATCH = 512
private const val ROUNDS = 31

// Both versions write identical path commands to reusable buffers in place of Android Path.
private class Paths(size: Int) {
    val axes = Array(3) { FloatArray(size) }

    fun optimized(samples: List<MotionSensorSample>) {
        samples.forEachMotionPoint(MotionSensorType.GYROSCOPE, WIDTH, MIDDLE, HALF_HEIGHT) { i, x, a, b, c ->
            val offset = 2 * i
            axes[0][offset] = x
            axes[1][offset] = x
            axes[2][offset] = x
            axes[0][offset + 1] = a
            axes[1][offset + 1] = b
            axes[2][offset + 1] = c
        }
    }

    // SensorHistoryGraph at e8a5277, including the filter on every new history.
    fun baseline(samples: List<MotionSensorSample>) {
        val gyro = samples.filter { it.type == MotionSensorType.GYROSCOPE }
        if (gyro.size < 2) return
        val all = gyro.flatMap { listOf(it.x, it.y, it.z) }
        val magnitude = maxOf(all.maxOrNull()?.absoluteValue ?: 1f, 0.05f)
        val values = listOf(gyro.map(MotionSensorSample::x), gyro.map(MotionSensorSample::y), gyro.map(MotionSensorSample::z))
        values.forEachIndexed { axis, series ->
            series.forEachIndexed { index, value ->
                axes[axis][2 * index] = WIDTH * index / series.lastIndex.coerceAtLeast(1)
                axes[axis][2 * index + 1] = MIDDLE - (value / magnitude).coerceIn(-1f, 1f) * HALF_HEIGHT
            }
        }
    }
}

private fun history(size: Int, offset: Int) = List(size) { i ->
    val type = if (i % 2 == 0) MotionSensorType.ACCELEROMETER else MotionSensorType.GYROSCOPE
    val phase = (i + offset * 10).toFloat()
    // A positive full-scale point keeps the old and corrected scales comparable.
    MotionSensorSample(i * 8L, type, if (i == 1) 1f else sin(phase * 0.02f), sin(phase * 0.05f), sin(phase * 0.03f))
}

/** Measures CPU-side chart preparation independently of drawing, with no Android runtime. */
fun main(args: Array<String>) {
    val bean = ManagementFactory.getThreadMXBean() as ThreadMXBean
    bean.isThreadAllocatedMemoryEnabled = true
    val size = args[1].toInt()
    val frames = List(16) { history(size, it) }
    val paths = Paths(size)
    val reference = Paths(size)
    for (frame in frames) {
        reference.baseline(frame)
        paths.optimized(frame)
        for (axis in 0..2) {
            check(paths.axes[axis].indices.all { (paths.axes[axis][it] - reference.axes[axis][it]).absoluteValue < 0.001f })
        }
    }
    val render = when (args[0]) {
        "baseline" -> paths::baseline
        "optimized" -> paths::optimized
        else -> error("Unknown implementation")
    }
    val times = LongArray(ROUNDS)
    val allocations = LongArray(ROUNDS)
    var checksum = 0.0
    for (round in -12 until ROUNDS) {
        val bytes = bean.currentThreadAllocatedBytes
        val start = System.nanoTime()
        repeat(BATCH) {
            render(frames[it % frames.size])
            checksum += paths.axes[it % 3][2 * (it % (size / 2)) + 1]
        }
        val elapsed = System.nanoTime() - start
        val allocated = bean.currentThreadAllocatedBytes - bytes
        if (round >= 0) {
            times[round] = elapsed / BATCH
            allocations[round] = allocated / BATCH
        }
    }
    times.sort()
    allocations.sort()
    println(
        "${args[0]} n=$size p50=${times[ROUNDS / 2]} ns p95=${times[(ROUNDS * 95 - 1) / 100]} ns " +
            "p50=${allocations[ROUNDS / 2]} B/op checksum=$checksum",
    )
}
