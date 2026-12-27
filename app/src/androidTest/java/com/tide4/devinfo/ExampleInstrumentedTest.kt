/*
 * Copyright (C) 2026 4tide
 *
 * SPDX-License-Identifier: LicenseRef-MITNC-1.1
 */

package com.tide4.devinfo

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import com.tide4.devinfo.core.model.CpuCoreMetric
import com.tide4.devinfo.core.model.CpuUsageSample
import com.tide4.devinfo.core.model.OverviewSnapshot
import com.tide4.devinfo.core.model.ThemeMode
import com.tide4.devinfo.feature.main.DeviceInfoOverviewPage
import com.tide4.devinfo.ui.theme.DevInfoTheme
import org.junit.Rule

import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicBoolean

import org.junit.Assert.*

/**
 * Instrumented test, which will execute on an Android device.
 *
 * See [testing documentation](http://d.android.com/tools/testing).
 */
@RunWith(AndroidJUnit4::class)
class ExampleInstrumentedTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun useAppContext() {
        // Context of the app under test.
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals("com.tide4.devinfo", appContext.packageName)
    }

    @Test
    fun liveActivity_displaysEveryCoreOnNarrowScreen() {
        val coreMetrics = (0..15).map { index ->
            CpuCoreMetric(index = index, frequency = "1800 MHz", usagePercent = 80f)
        }
        val history = listOf(
            CpuUsageSample(
                timestampMillis = 1L,
                valuesByCore = coreMetrics.associate { it.index to (it.usagePercent ?: 0f) }
            )
        )

        composeTestRule.setContent {
            DevInfoTheme(themeMode = ThemeMode.LIGHT) {
                DeviceInfoOverviewPage(
                    itemsState = emptyList(),
                    isLoading = false,
                    isOverviewLoading = false,
                    snapshot = OverviewSnapshot(
                        cpuUsage = 80f,
                        cpuCoreMetrics = coreMetrics,
                        cpuUsageHistory = history
                    ),
                    onRefresh = {},
                    onOpenDetails = {}
                )
            }
        }

        composeTestRule.onNodeWithText("C0 80%").assertIsDisplayed()
        val lastCore = composeTestRule.onNodeWithText("C15 80%")

        val rootBounds = composeTestRule.onRoot().fetchSemanticsNode().boundsInRoot
        val lastCoreBounds = lastCore.fetchSemanticsNode().boundsInRoot
        assertTrue(lastCoreBounds.right <= rootBounds.right)
    }

    @Test
    fun liveActivity_selectingCoreShowsItsDetails() {
        val detailsOpened = AtomicBoolean(false)
        val coreMetrics = listOf(
            CpuCoreMetric(index = 0, frequency = "1800 MHz", usagePercent = 42f),
            CpuCoreMetric(index = 1, frequency = "2100 MHz", usagePercent = 73.5f)
        )
        val history = listOf(
            CpuUsageSample(
                timestampMillis = 1L,
                valuesByCore = coreMetrics.associate { it.index to (it.usagePercent ?: 0f) }
            )
        )

        composeTestRule.setContent {
            DevInfoTheme(themeMode = ThemeMode.LIGHT) {
                DeviceInfoOverviewPage(
                    itemsState = emptyList(),
                    isLoading = false,
                    isOverviewLoading = false,
                    snapshot = OverviewSnapshot(
                        cpuUsage = 57.75f,
                        cpuCoreMetrics = coreMetrics,
                        cpuUsageHistory = history
                    ),
                    onRefresh = {},
                    onOpenDetails = { detailsOpened.set(true) }
                )
            }
        }

        // On short viewports the legend and its expanded details can straddle the fold.
        composeTestRule.onNodeWithText("C1 74%").performScrollTo().performTouchInput { click() }

        composeTestRule.runOnIdle { assertFalse("Selecting a core must not open device details", detailsOpened.get()) }
        composeTestRule.onNodeWithText("CPU1").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("2100 MHz").assertIsDisplayed()
        composeTestRule.onNodeWithText("73.5%").assertIsDisplayed()
        val cpuOverviewCard = composeTestRule.onNodeWithText(
            InstrumentationRegistry.getInstrumentation().targetContext
                .getString(R.string.overview_cpu_usage_short)
        )
        cpuOverviewCard.performScrollTo().assertHasClickAction()
        cpuOverviewCard.performTouchInput { click() }
        composeTestRule.runOnIdle { assertTrue("Details button must open device details", detailsOpened.get()) }
    }
}
