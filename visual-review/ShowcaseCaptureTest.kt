package io.github.upasnarayan.midnightchess

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class ShowcaseCaptureTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var vm: ChessViewModel

    private fun hold(seconds: Double) {
        repeat((seconds * 60).toInt()) {
            SystemClock.sleep(16)
            compose.mainClock.advanceTimeByFrame()
        }
        instrumentation.waitForIdleSync()
    }

    private fun action(label: String) {
        if (compose.onAllNodesWithText(label).fetchSemanticsNodes().isEmpty())
            compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText(label).performClick()
    }
    private fun dialog(label: String) = compose.onNode(hasText(label) and hasAnyAncestor(isDialog()))
    private fun field(label: String) = compose.onNode(hasSetTextAction() and hasText(label))
    private fun dismissKeyboard() {
        compose.activityRule.scenario.onActivity { activity ->
            val target = activity.currentFocus ?: activity.window.decorView
            activity.getSystemService(InputMethodManager::class.java)
                .hideSoftInputFromWindow(target.windowToken, 0)
            target.clearFocus()
        }
        hold(.7)
    }

    private fun captureScreenshot(name: String) {
        val output = File("/sdcard/Download/midnight-showcase")
        check(output.isDirectory || output.mkdirs())
        val screenshot = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        File(output, "$name.png").outputStream().use {
            check(screenshot.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        screenshot.recycle()
    }
    private fun move(from: String, to: String) {
        compose.onNode(hasContentDescription("$from,", substring = true)).performClick()
        hold(.5)
        compose.onNode(hasContentDescription("$to,", substring = true)).performClick()
        hold(1.0)
    }

    @Test fun captureMilestone() {
        val stage = checkNotNull(InstrumentationRegistry.getArguments().getString("showcaseStage"))
        val opening = listOf("e2e4", "e7e5", "g1f3", "b8c6")
        val moves = when (stage) {
            "01-computer", "02-move", "08-new-settings" -> emptyList()
            "06-checkmate" -> listOf("e2e4", "e7e5", "f1c4", "b8c6", "d1h5", "g8f6")
            "07-reset" -> listOf("f2f3", "e7e5", "g2g4", "d8h4")
            "05-flip" -> opening.dropLast(1)
            else -> opening
        }
        compose.activityRule.scenario.onActivity { activity ->
            vm = ChessViewModel(activity.application) {
                SavedState(computer = stage == "06-checkmate", humanWhite = true, moves = moves,
                    engine = EngineSettings(skill = 7, time = 600), hints = HintSettings(300, 8))
            }
            activity.setContent { MidnightApp(vm) }
        }
        compose.waitUntil(20000) { vm.loaded }
        hold(1.0)
        val start = SystemClock.elapsedRealtime()
        hold(1.0)
        when (stage) {
            "01-computer" -> {
                action("New")
                hold(.5)
                dialog("Computer").performClick()
                hold(.7)
                dialog("Start game").performScrollTo().performClick()
                assertTrue(vm.state.computer)
            }
            "02-move" -> {
                move("e2", "e4")
                assertEquals(listOf("e2e4"), vm.state.moves)
            }
            "03-suggest" -> {
                action("Suggest")
                compose.waitUntil(20000) { vm.hint != null && vm.busy == null }
                assertEquals(opening, vm.state.moves)
            }
            "04-undo" -> {
                action("Undo")
                hold(1.0)
                assertEquals(opening.dropLast(1), vm.state.moves)
            }
            "05-flip" -> {
                action("Flip")
                hold(1.0)
                assertTrue(vm.state.flipped)
            }
            "06-checkmate" -> {
                move("h5", "f7")
                assertTrue(vm.board.isMated)
            }
            "07-reset" -> {
                action("Training")
                dialog("Reset to last good move").performScrollTo().performClick()
                compose.waitUntil(30000) { vm.busy == null && vm.mistake != null }
                hold(.8)
                dialog("Reset position").performScrollTo().performClick()
                assertEquals(listOf("f2f3", "e7e5"), vm.state.moves)
            }
            "08-new-settings" -> {
                action("New")
                dialog("Computer").performClick()
                compose.onNodeWithContentDescription("Computer skill level").performScrollTo()
                    .performSemanticsAction(SemanticsActions.SetProgress) { it(7f) }
                hold(.7)
                dialog("Advanced").performScrollTo().performClick()
                field("Search time (100 to 5000 ms)").performScrollTo().performTextReplacement("800")
                dismissKeyboard()
                captureScreenshot("$stage-settings")
                dialog("Start game").performScrollTo().performClick()
                assertEquals(800, vm.state.engine.time)
            }
            "09-suggestion-settings" -> {
                action("Training")
                dialog("Suggestion settings").performScrollTo().performClick()
                hold(.6)
                dialog("Advanced").performScrollTo().performClick()
                field("Search time (100 to 5000 ms)").performScrollTo().performTextReplacement("600")
                field("Depth limit (1 to 64 plies)").performScrollTo().performTextReplacement("12")
                dismissKeyboard()
                captureScreenshot("$stage-settings")
                dialog("Apply settings").performScrollTo().performClick()
                compose.onNodeWithContentDescription("Close Training tools").performClick()
                assertEquals(HintSettings(600, 12), vm.state.hints)
            }
            "10-themes" -> {
                action("Theme")
                dialog("Blue").performClick()
                hold(.8)
                dialog("Custom RGB").performClick()
                compose.onNodeWithContentDescription("Red color").performScrollTo()
                    .performSemanticsAction(SemanticsActions.SetProgress) { it(64f) }
            }
            else -> error("Unknown showcase stage: $stage")
        }
        assertNull(vm.error)
        hold(1.0)
        val output = File("/sdcard/Download/midnight-showcase")
        check(output.isDirectory || output.mkdirs())
        val screenshotTime = SystemClock.elapsedRealtime()
        captureScreenshot(stage)
        val elapsed = SystemClock.elapsedRealtime() - start
        hold(((9000 - elapsed).coerceAtLeast(1000)) / 1000.0)
        File(output, "$stage.json").writeText(JSONObject()
            .put("stage", stage).put("startMs", start).put("endMs", SystemClock.elapsedRealtime())
            .put("screenshotMs", screenshotTime).put("version", BuildConfig.VERSION_NAME)
            .put("moves", vm.state.moves.toString()).toString(2))
        compose.runOnIdle { vm.cancel() }
    }
}
