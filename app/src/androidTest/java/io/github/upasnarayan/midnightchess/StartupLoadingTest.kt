package io.github.upasnarayan.midnightchess

import android.app.Application
import android.provider.Settings
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class StartupLoadingTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private var originalAnimatorScale: String? = null

    @Before fun readSystemAnimationSetting() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        originalAnimatorScale = Settings.Global.getString(
            instrumentation.targetContext.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE)
        instrumentation.uiAutomation.adoptShellPermissionIdentity("android.permission.WRITE_SECURE_SETTINGS")
    }

    @After fun restoreSystemAnimationSetting() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        try {
            Settings.Global.putString(instrumentation.targetContext.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE, originalAnimatorScale)
        } finally { instrumentation.uiAutomation.dropShellPermissionIdentity() }
    }

    private fun setAnimatorScale(scale: Float) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue(Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, scale))
    }

    private fun startPendingRestore(gate: CompletableDeferred<SavedState>): ChessViewModel {
        lateinit var vm: ChessViewModel
        compose.activityRule.scenario.onActivity { activity ->
            vm = ChessViewModel(activity.application as Application) { gate.await() }
            activity.setContent { MidnightApp(vm) }
        }
        return vm
    }

    private fun assertRingChangesWithRealFrameClock() {
        compose.waitUntil(10000) {
            compose.onAllNodesWithTag("loading-spinner", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        val ring = compose.onNodeWithTag("loading-spinner", useUnmergedTree = true)
        val first = ring.captureToImage().toPixelMap()
        SystemClock.sleep(275)
        val next = ring.captureToImage().toPixelMap()
        var changed = 0
        for (y in 0 until first.height) for (x in 0 until first.width) {
            if (first[x, y] != next[x, y]) changed++
        }
        assertTrue("Real startup frames must animate without an injected MotionDurationScale",
            changed > first.width * first.height / 20)
    }

    @Test fun startupAnimatesWhileBackgroundRestoreWaitsThenOpensTheRestoredGame() {
        setAnimatorScale(1f)
        val gate = CompletableDeferred<SavedState>()
        val vm = startPendingRestore(gate)
        try {
            compose.onNodeWithText("Loading game").assertIsDisplayed()
            assertFalse(vm.loaded)
            assertRingChangesWithRealFrameClock()
            gate.complete(SavedState(computer = false, moves = listOf("e2e4")))
            compose.waitUntil(10000) { vm.loaded }
            compose.onNodeWithTag("game-screen").assertIsDisplayed()
            compose.onNodeWithContentDescription("e4, White pawn").assertExists()
            compose.onNodeWithTag("loading-spinner", useUnmergedTree = true).assertDoesNotExist()
        } finally { gate.complete(SavedState(computer = false)) }
    }

    @Test fun realAndroidAnimationSettingHidesFrozenRingAndUpdatesWhileStartupIsVisible() {
        setAnimatorScale(0f)
        val gate = CompletableDeferred<SavedState>()
        val vm = startPendingRestore(gate)
        try {
            compose.onNodeWithText("Loading game").assertIsDisplayed()
            compose.onNodeWithText("Restoring saved game").assertIsDisplayed()
            compose.onNodeWithTag("loading-spinner", useUnmergedTree = true).assertDoesNotExist()
            setAnimatorScale(1f)
            assertRingChangesWithRealFrameClock()
            setAnimatorScale(0f)
            compose.waitUntil(10000) {
                compose.onAllNodesWithTag("loading-spinner", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
            }
            compose.onNodeWithText("Restoring saved game").assertIsDisplayed()
            gate.complete(SavedState(computer = false))
            compose.waitUntil(10000) { vm.loaded }
            compose.onNodeWithTag("game-screen").assertIsDisplayed()
        } finally { gate.complete(SavedState(computer = false)) }
    }
}
