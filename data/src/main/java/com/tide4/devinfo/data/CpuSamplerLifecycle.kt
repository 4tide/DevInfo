/*
 * Copyright (C) 2026 4tide
 *
 * SPDX-License-Identifier: LicenseRef-MITNC-1.1
 */

package com.tide4.devinfo.data

/** Invalidates callbacks from earlier monitoring runs when sampling stops or restarts. */
internal class CpuSamplerLifecycle {
    @Volatile private var currentGeneration = 0L
    @Volatile private var running = false

    val generation: Long
        get() = currentGeneration

    val isRunning: Boolean
        get() = running

    @Synchronized
    fun start(): Long {
        currentGeneration++
        running = true
        return currentGeneration
    }

    @Synchronized
    fun stop() {
        running = false
        currentGeneration++
    }

    fun isCurrent(generation: Long): Boolean = running && currentGeneration == generation
}
