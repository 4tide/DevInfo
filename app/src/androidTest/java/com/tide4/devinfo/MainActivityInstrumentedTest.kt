/*
 * Copyright (C) 2026 4tide
 *
 * SPDX-License-Identifier: LicenseRef-MITNC-1.1
 */

package com.tide4.devinfo

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Verifies that the real app entry point can compose without a saveable-state crash. */
@RunWith(AndroidJUnit4::class)
class MainActivityInstrumentedTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun launchesMainScreen() {
        composeTestRule.onRoot().assertIsDisplayed()
    }

    @Test
    fun motionShortcutTargetsTheLiveCardOnEveryVisit() {
        val shortcut = composeTestRule.activity.getString(R.string.hardware_sensor_live)
        val sensor = composeTestRule.activity.getString(R.string.hardware_sensor_accelerometer)
        composeTestRule.waitUntil(30_000) {
            composeTestRule.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().size == 1
        }
        val list = composeTestRule.onNode(hasScrollToIndexAction())
        repeat(2) { visit ->
            list.performScrollToNode(hasText(shortcut))
            composeTestRule.onNodeWithText(shortcut).performClick()
            composeTestRule.waitUntil("Sensor reading on visit ${visit + 1}", 5_000) {
                composeTestRule.onAllNodesWithText(sensor).fetchSemanticsNodes().isNotEmpty()
            }
            composeTestRule.onNodeWithText(sensor).assertIsDisplayed()
            if (visit == 0) {
                list.performScrollToIndex(0)
                composeTestRule.onNodeWithText(sensor).assertDoesNotExist()
                Espresso.pressBack()
                composeTestRule.waitForIdle()
            }
        }
    }
}
