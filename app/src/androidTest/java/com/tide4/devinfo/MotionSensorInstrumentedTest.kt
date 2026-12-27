/*
 * Copyright (C) 2026 4tide
 *
 * SPDX-License-Identifier: LicenseRef-MITNC-1.1
 */

package com.tide4.devinfo

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.FrameMetrics
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tide4.devinfo.core.model.CameraHardwareInfo
import com.tide4.devinfo.core.model.HardwareDetailPage
import com.tide4.devinfo.core.model.HardwareDetailsSnapshot
import com.tide4.devinfo.core.model.MotionSensorSample
import com.tide4.devinfo.core.model.MotionSensorSampleBuffer
import com.tide4.devinfo.core.model.MotionSensorSnapshot
import com.tide4.devinfo.core.model.MotionSensorType
import com.tide4.devinfo.core.model.OverviewSnapshot
import com.tide4.devinfo.core.model.ThemeMode
import com.tide4.devinfo.feature.main.DeviceInfoOverviewPage
import com.tide4.devinfo.feature.main.HardwareDetailsPage
import com.tide4.devinfo.feature.main.HardwareDetailsUiState
import com.tide4.devinfo.ui.theme.DevInfoTheme
import kotlin.math.sin
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Runs the actual sensor section with synthetic events and no device sensor access. */
@RunWith(AndroidJUnit4::class)
class MotionSensorInstrumentedTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val motion = MutableStateFlow(MotionSensorSnapshot())
    private val details = MutableStateFlow(HardwareDetailsUiState())
    private val overview = MutableStateFlow(OverviewSnapshot())

    private fun showSensors(glassEnabled: Boolean = false) {
        compose.setContent {
            DevInfoTheme(themeMode = ThemeMode.LIGHT, glassEnabled = glassEnabled) {
                HardwareDetailsPage(
                    itemsState = emptyList(),
                    isLoading = false,
                    overviewSnapshot = overview,
                    hardwareDetailsState = details,
                    motionSensors = motion,
                    initialPage = HardwareDetailPage.SENSORS,
                    onRefresh = {},
                    onRetryHardwareDetails = {},
                    onSensorPageVisibilityChanged = {},
                )
            }
        }
    }

    @Test
    fun overviewShortcutOpensMotionWithoutSelectingAnUnrelatedCategory() {
        var opened = false
        compose.setContent {
            DevInfoTheme(themeMode = ThemeMode.LIGHT) {
                DeviceInfoOverviewPage(
                    itemsState = emptyList(),
                    isLoading = false,
                    isOverviewLoading = false,
                    snapshot = OverviewSnapshot(),
                    onRefresh = {},
                    onOpenDetails = { error("Unexpected category") },
                    onOpenMotionSensors = { opened = true },
                )
            }
        }
        val shortcut = compose.activity.getString(R.string.hardware_sensor_live)
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(shortcut))
        compose.onNodeWithText(shortcut).assertIsDisplayed().performClick()
        compose.runOnIdle { assertTrue(opened) }
    }

    @Test
    fun selectedSourceSurvivesFallbackAndEmptyHistory() {
        val accel = MotionSensorSample(0L, MotionSensorType.ACCELEROMETER, 1f, 0f, 2f)
        val gyro = MotionSensorSample(1L, MotionSensorType.GYROSCOPE, 0f, -1f, 0f)
        val both = MotionSensorSnapshot(accel, gyro, listOf(accel, gyro))
        motion.value = both
        showSensors(glassEnabled = true)
        val a = compose.onNodeWithText(compose.activity.getString(R.string.hardware_sensor_accelerometer))
        val g = compose.onNodeWithText(compose.activity.getString(R.string.hardware_sensor_gyroscope))
        g.assertIsSelected()
        a.performClick().assertIsSelected()
        g.assertIsNotSelected()

        motion.value = MotionSensorSnapshot(gyroscope = gyro, samples = listOf(gyro))
        a.assertIsNotEnabled()
        g.assertIsSelected()
        motion.value = MotionSensorSnapshot()
        a.assertIsNotEnabled()
        g.assertIsNotEnabled()
        compose.onNodeWithText(compose.activity.getString(R.string.hardware_sensor_no_readings)).assertIsDisplayed()
        motion.value = both
        a.assertIsSelected()
        g.performClick().assertIsSelected()
        motion.value = MotionSensorSnapshot(accelerometer = accel, samples = listOf(accel))
        a.assertIsSelected()
        g.assertIsNotEnabled()
    }

    @Test
    fun delayedCameraInventoryKeepsTheSensorSectionVisible() {
        showSensors()
        val live = compose.onNodeWithText(compose.activity.getString(R.string.hardware_sensor_live))
        live.assertIsDisplayed()
        val cameras = List(8) {
            CameraHardwareInfo("test-$it", false, null, emptyList(), null, null, null, null, null)
        }
        details.value = HardwareDetailsUiState(snapshot = HardwareDetailsSnapshot(cameras = cameras), hasLoaded = true)
        live.assertIsDisplayed()
    }

    @Test
    fun liveCardDisplaysBothSensors() {
        val buffer = MotionSensorSampleBuffer()
        val frames = List(40) { frame ->
            val start = if (frame == 0) 0 else 990 + frame * 10
            for (i in start until 1000 + frame * 10) {
                val type = if (i % 2 == 0) MotionSensorType.ACCELEROMETER else MotionSensorType.GYROSCOPE
                buffer.add(MotionSensorSample(i * 10L, type, sin(i * 0.02f), sin(i * 0.05f), sin(i * 0.03f)))
            }
            buffer.snapshot()
        }
        motion.value = frames.first()
        showSensors()
        compose.onNodeWithText(compose.activity.getString(R.string.hardware_sensor_accelerometer)).assertIsDisplayed()
        compose.onNodeWithText(compose.activity.getString(R.string.hardware_sensor_gyroscope)).assertIsDisplayed()
        compose.onNodeWithText(compose.activity.getString(R.string.hardware_axis_x)).assertIsDisplayed()

        // Opt in to a timed replay. Routine CI runs only check the visible UI.
        val count = InstrumentationRegistry.getArguments().getString("motionFrames")?.toInt() ?: return
        fun replay(index: Int) {
            val start = SystemClock.uptimeMillis()
            motion.value = frames[index % frames.size]
            // The test clock only advances during synchronization with Compose.
            compose.waitForIdle()
            SystemClock.sleep((start + 100 - SystemClock.uptimeMillis()).coerceAtLeast(0L))
        }
        repeat(30) { replay(it + 1) }
        val metrics = mutableListOf<FrameMetrics>()
        var dropped = 0
        val listener = Window.OnFrameMetricsAvailableListener { _, frame, lost ->
            metrics.add(FrameMetrics(frame))
            dropped += lost
        }
        val window = compose.activity.window
        compose.runOnIdle { window.addOnFrameMetricsAvailableListener(listener, Handler(Looper.getMainLooper())) }
        try {
            repeat(count) { replay(it + 31) }
        } finally {
            compose.runOnIdle { window.removeOnFrameMetricsAvailableListener(listener) }
        }
        check(metrics.isNotEmpty())
        fun percentiles(key: Int): String {
            val values = metrics.map { it.getMetric(key) }.sorted()
            return listOf(50, 95).joinToString("/") { values[(values.size * it - 1) / 100].div(1000).toString() }
        }
        Log.i(
            "MotionBench",
            "frames=${metrics.size} lost=$dropped p50/p95 us draw=${percentiles(FrameMetrics.DRAW_DURATION)} " +
                "layout=${percentiles(FrameMetrics.LAYOUT_MEASURE_DURATION)} total=${percentiles(FrameMetrics.TOTAL_DURATION)}",
        )
    }
}
