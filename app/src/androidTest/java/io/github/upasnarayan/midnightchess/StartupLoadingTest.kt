package io.github.upasnarayan.midnightchess

import android.app.Application
import android.provider.Settings
import android.os.SystemClock
import android.graphics.Bitmap
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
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

    private fun saveEvidence(name: String, bitmap: Bitmap) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val directory = File(context.filesDir, "startup-validation").apply { check(isDirectory || mkdirs()) }
        File(directory, name).outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        val command = "mkdir -p /sdcard/Download/midnight-startup-validation && " +
            "run-as ${context.packageName} cat files/startup-validation/$name > /sdcard/Download/midnight-startup-validation/$name"
        android.os.ParcelFileDescriptor.AutoCloseInputStream(
            instrumentation.uiAutomation.executeShellCommand("sh -c \"$command\"")).use { it.readBytes() }
    }

    private fun assertRingChangesWithRealFrameClock(prefix: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        android.util.Log.i("MidnightChessTest", "Startup validation $prefix: Android animator scale=" +
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE) +
            ", process animatorsEnabled=" + android.animation.ValueAnimator.areAnimatorsEnabled())
        saveEvidence("$prefix-before-wait.png",
            checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()))
        compose.waitUntil(10000) {
            compose.onAllNodesWithTag("loading-spinner", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        val ring = compose.onNodeWithTag("loading-spinner", useUnmergedTree = true)
        val start = SystemClock.elapsedRealtime()
        val captures = JSONArray()
        fun captureScreen(index: Int) {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val elapsed = SystemClock.elapsedRealtime() - start
            val name = "$prefix-frame-$index-${elapsed}ms.png"
            val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
            saveEvidence(name, bitmap)
            captures.put(JSONObject().put("file", name).put("elapsedMs", elapsed)
                .put("animatorDurationScale", Settings.Global.getFloat(
                    instrumentation.targetContext.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE)))
        }
        val first = ring.captureToImage().toPixelMap()
        captureScreen(1)
        SystemClock.sleep(275)
        val next = ring.captureToImage().toPixelMap()
        captureScreen(2)
        var changed = 0
        for (y in 0 until first.height) for (x in 0 until first.width) {
            if (first[x, y] != next[x, y]) changed++
        }
        assertTrue("Real startup frames must animate without an injected MotionDurationScale",
            changed > first.width * first.height / 20)
        SystemClock.sleep(275)
        captureScreen(3)
        val report = JSONObject().put("scenario", "Real MainActivity with saved-game restore held by test")
            .put("device", android.os.Build.MODEL).put("sdk", android.os.Build.VERSION.SDK_INT)
            .put("injectedMotionScale", false).put("changedRingPixels", changed)
            .put("totalRingPixels", first.width * first.height).put("frames", captures)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val file = File(instrumentation.targetContext.filesDir, "startup-validation/$prefix-report.json")
        file.writeText(report.toString(2))
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(
            "sh -c \"run-as ${instrumentation.targetContext.packageName} cat files/startup-validation/$prefix-report.json " +
                "> /sdcard/Download/midnight-startup-validation/$prefix-report.json\"")).use { it.readBytes() }
    }

    @Test fun startupAnimatesWhileBackgroundRestoreWaitsThenOpensTheRestoredGame() {
        setAnimatorScale(1f)
        val gate = CompletableDeferred<SavedState>()
        val vm = startPendingRestore(gate)
        try {
            compose.onNodeWithText("Loading game").assertIsDisplayed()
            assertFalse(vm.loaded)
            assertRingChangesWithRealFrameClock("enabled-startup")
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
            saveEvidence("disabled-animations-startup.png",
                checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()))
            setAnimatorScale(1f)
            assertRingChangesWithRealFrameClock("enabled-during-startup")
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
