/*
 * Copyright (C) 2026 4tide
 *
 * SPDX-License-Identifier: LicenseRef-MITNC-1.1
 */

package com.tide4.devinfo.feature.main

import com.tide4.devinfo.core.model.MotionSensorSample
import com.tide4.devinfo.core.model.MotionSensorSnapshot
import com.tide4.devinfo.core.model.MotionSensorType
import com.tide4.devinfo.core.model.MotionSensorType.ACCELEROMETER
import com.tide4.devinfo.core.model.MotionSensorType.GYROSCOPE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionChartTest {
    private val gyro = MotionSensorSample(0L, GYROSCOPE, -10f, -5f, 2f)
    private val acceleration = MotionSensorSample(1L, ACCELEROMETER, 0f, 100f, -50f)

    @Test
    fun `source follows preference only when both readings exist`() {
        val both = MotionSensorSnapshot(acceleration, gyro, listOf(gyro, acceleration))
        for (preferred in MotionSensorType.entries) {
            assertEquals(preferred, both.chartSource(preferred))
            assertEquals(GYROSCOPE, both.copy(accelerometer = null).chartSource(preferred))
            assertEquals(ACCELEROMETER, both.copy(gyroscope = null).chartSource(preferred))
            assertNull(MotionSensorSnapshot().chartSource(preferred))
        }
    }

    @Test
    fun `negative peak sets the shared range without clipping smaller negative values`() {
        val samples = listOf(gyro, acceleration, gyro.copy(timestampMillis = 2, x = -8f, y = 0f, z = 1f))
        val points = samples.points(GYROSCOPE)
        assertEquals(2, points.size)
        assertEquals(listOf(0f, 100f, 75f, 40f), points[0])
        assertEquals(listOf(200f, 90f, 50f, 45f), points[1])
    }

    @Test
    fun `switching source isolates the axes and centers a single point`() {
        val samples = listOf(gyro, acceleration)
        assertEquals(listOf(100f, 50f, 0f, 75f), samples.points(ACCELEROMETER).single())
        assertEquals(listOf(100f, 100f, 75f, 40f), samples.points(GYROSCOPE).single())
        assertTrue(listOf(gyro).points(ACCELEROMETER).isEmpty())
        assertTrue(emptyList<MotionSensorSample>().points(GYROSCOPE).isEmpty())
    }

    @Test
    fun `near-zero motion uses the minimum range and zero remains a valid reading`() {
        val zero = gyro.copy(x = 0f, y = 0f, z = 0f)
        val points = listOf(zero, zero.copy(x = 0.025f)).points(GYROSCOPE)
        assertEquals(listOf(0f, 50f, 50f, 50f), points.first())
        assertEquals(25f, points.last()[1], 0.001f)
    }

    private fun List<MotionSensorSample>.points(source: MotionSensorType): List<List<Float>> {
        val points = mutableListOf<List<Float>>()
        forEachMotionPoint(source, width = 200f, middle = 50f, halfHeight = 50f) { i, x, a, b, c ->
            assertEquals(points.size, i)
            points.add(listOf(x, a, b, c))
        }
        return points
    }
}
