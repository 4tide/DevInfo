/*
 * Copyright (C) 2026 4tide
 *
 * SPDX-License-Identifier: LicenseRef-MITNC-1.1
 */

package com.tide4.devinfo.feature.main

import com.tide4.devinfo.core.model.CpuUsageReading
import com.tide4.devinfo.data.CpuUsageSampleResult
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CpuUsageSampleSequenceGateTest {

    @Test
    fun `same sample sequence is applied once across refresh and monitor callbacks`() {
        val gate = CpuUsageSampleSequenceGate()
        val sample = CpuUsageSampleResult(
            sequence = 7L,
            sampledAtUptimeMillis = 1_000L,
            reading = CpuUsageReading(emptyList(), 30f),
        )

        assertTrue(gate.shouldApply(sample))
        assertFalse(gate.shouldApply(sample))
        assertFalse(gate.shouldApply(sample.copy(sequence = 6L)))
        assertTrue(gate.shouldApply(sample.copy(sequence = 8L)))
    }
}
