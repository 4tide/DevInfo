/*
 * Copyright (C) 2026 4tide
 *
 * SPDX-License-Identifier: LicenseRef-MITNC-1.1
 */

package com.tide4.devinfo.core.model

/**
 * Update check lifecycle states.
 */
enum class UpdateState {
    IDLE, // Not checked yet
    CHECKING, // In progress
    UP_TO_DATE, // Already latest
    NEW_VERSION_AVAILABLE, // Update found
    ERROR, // Check failed
}
