/*
 * Copyright (C) 2026 4tide
 *
 * SPDX-License-Identifier: LicenseRef-MITNC-1.1
 */

package com.tide4.devinfo.feature.main

import com.tide4.devinfo.data.CpuUsageSampleResult

/** Rejects a CPU sample already applied by either refresh or periodic monitoring. */
internal class CpuUsageSampleSequenceGate {
    private var lastAppliedSequence = 0L

    @Synchronized
    fun shouldApply(sample: CpuUsageSampleResult): Boolean {
        if (sample.sequence <= lastAppliedSequence) return false
        lastAppliedSequence = sample.sequence
        return true
    }
}
