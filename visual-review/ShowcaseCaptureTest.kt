package io.github.upasnarayan.midnightchess

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.inputmethod.InputMethodManager
import android.view.WindowInsets
import android.view.inspector.WindowInspector
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class ShowcaseCaptureTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var vm: ChessViewModel
    private val clicks = JSONArray()

    private fun findSystemText(node: AccessibilityNodeInfo?, text: String): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.text?.toString() == text) return node
        for (index in 0 until node.childCount) {
            val found = findSystemText(node.getChild(index), text)
            if (found != null) return found
        }
        return null
    }

    private fun dismissFullscreenHelp() {
        val button = findSystemText(instrumentation.uiAutomation.rootInActiveWindow, "Got it")
        if (button != null) {
            check(button.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            hold(.5)
        }
        check(findSystemText(instrumentation.uiAutomation.rootInActiveWindow, "Viewing full screen") == null) {
            "Android fullscreen tutorial is covering the native capture"
        }
    }

    private fun hold(seconds: Double) {
        instrumentation.runOnMainSync {
            WindowInspector.getGlobalWindowViews().forEach { view ->
                view.windowInsetsController?.hide(WindowInsets.Type.systemBars())
            }
        }
        repeat((seconds * 60).toInt()) {
            SystemClock.sleep(16)
            compose.mainClock.advanceTimeByFrame()
        }
        instrumentation.waitForIdleSync()
    }

    private fun action(label: String) {
        if (compose.onAllNodesWithText(label).fetchSemanticsNodes().isEmpty())
            click(compose.onNodeWithContentDescription("More options"), "More options")
        click(compose.onNodeWithText(label), label)
    }
    private fun click(node: SemanticsNodeInteraction, label: String) {
        val center = node.fetchSemanticsNode().boundsInWindow.center
        val origin = IntArray(2)
        instrumentation.runOnMainSync {
            val focused = WindowInspector.getGlobalWindowViews().filter { it.hasWindowFocus() }
            check(focused.size == 1) { "Cannot uniquely identify the clicked window" }
            focused.single().getLocationOnScreen(origin)
        }
        clicks.put(JSONObject().put("timeMs", SystemClock.elapsedRealtime())
            .put("x", center.x + origin[0]).put("y", center.y + origin[1]).put("label", label)
            .put("windowLocalY", center.y).put("windowOriginY", origin[1])
            .put("coordinateSpace", "screen"))
        node.performTouchInput { click() }
        hold(.65)
    }

    private fun edit(label: String, value: String) {
        val node = field(label).performScrollTo()
        click(node, label)
        node.performTextReplacement(value)
        hold(1.5)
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
        dismissFullscreenHelp()
        val output = File("/sdcard/Download/midnight-showcase")
        check(output.isDirectory || output.mkdirs())
        val screenshot = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        File(output, "$name.png").outputStream().use {
            check(screenshot.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        screenshot.recycle()
    }
    private fun move(from: String, to: String) {
        click(compose.onNode(hasContentDescription("$from,", substring = true)), from)
        hold(.9)
        click(compose.onNode(hasContentDescription("$to,", substring = true)), to)
        hold(.5)
    }

    @Test fun captureMilestone() {
        val stage = checkNotNull(InstrumentationRegistry.getArguments().getString("showcaseStage"))
        val opening = listOf("e2e4", "e7e5", "g1f3", "b8c6")
        val moves = when (stage) {
            "01-computer", "02-move", "08-new-settings", "05b-local" -> emptyList()
            "06-checkmate" -> listOf("e2e4", "e7e5", "f1c4", "b8c6", "d1h5", "g8f6")
            "06b-history" -> listOf("e2e4", "e7e5", "f1c4", "b8c6", "d1h5", "g8f6", "h5f7")
            "07-reset" -> listOf("f2f3", "e7e5", "g2g4", "d8h4")
            "05-flip" -> opening.take(2)
            else -> opening
        }
        compose.activityRule.scenario.onActivity { activity ->
            vm = ChessViewModel(activity.application) {
                SavedState(computer = stage !in listOf("06-checkmate", "06b-history"), humanWhite = true, moves = moves,
                    engine = EngineSettings(skill = 7, time = 600), hints = HintSettings(300, 8))
            }
            WindowInsetsControllerCompat(activity.window, activity.window.decorView)
                .hide(WindowInsetsCompat.Type.systemBars())
            activity.setContent { MidnightApp(vm) }
        }
        compose.waitUntil(20000) { vm.loaded }
        compose.onNodeWithText("Theme").assertIsDisplayed()
        compose.onNodeWithText("About").assertIsDisplayed()
        hold(1.0)
        dismissFullscreenHelp()
        val start = SystemClock.elapsedRealtime()
        hold(1.0)
        when (stage) {
            "01-computer" -> {
                action("New")
                hold(1.5)
                dialog("Computer").assertIsDisplayed()
                click(dialog("Start game").performScrollTo(), "Start game")
                assertTrue(vm.state.computer)
            }
            "02-move" -> {
                move("e2", "e4")
                compose.waitUntil(20000) { vm.state.moves.size == 2 && vm.busy == null }
                assertEquals("e2e4", vm.state.moves.first())
            }
            "03-suggest" -> {
                action("Suggest")
                compose.waitUntil(20000) { vm.hint != null && vm.busy == null }
                assertEquals(opening, vm.state.moves)
                hold(.8)
            }
            "04-undo" -> {
                action("Undo")
                hold(.7)
                assertEquals(opening.take(2), vm.state.moves)
            }
            "05-flip" -> {
                action("Flip")
                hold(.7)
                assertTrue(vm.state.flipped)
            }
            "05b-local" -> {
                action("New")
                hold(1.2)
                click(dialog("Local"), "Local")
                hold(1.2)
                click(dialog("Start game").performScrollTo(), "Start game")
                assertFalse(vm.state.computer)
            }
            "06-checkmate" -> {
                move("h5", "f7")
                assertTrue(vm.board.isMated)
            }
            "06b-history" -> {
                action("History")
                compose.onNodeWithText("Move history").assertIsDisplayed()
                hold(1.0)
                assertEquals(moves, vm.state.moves)
            }
            "07-reset" -> {
                action("Training")
                hold(1.4)
                click(dialog("Reset to last good move").performScrollTo(), "Reset to last good move")
                compose.waitUntil(30000) { vm.busy == null && vm.mistake != null }
                hold(1.3)
                click(dialog("Reset position").performScrollTo(), "Reset position")
                assertEquals(listOf("f2f3", "e7e5"), vm.state.moves)
            }
            "08-new-settings" -> {
                action("New")
                hold(1.5)
                compose.onNodeWithContentDescription("Computer skill level").performScrollTo()
                    .performSemanticsAction(SemanticsActions.SetProgress) { it(7f) }
                hold(1.4)
                click(dialog("Advanced").performScrollTo(), "Advanced")
                hold(1.4)
                edit("Search time (100 to 5000 ms)", "800")
                dismissKeyboard()
                captureScreenshot("$stage-settings")
                click(dialog("Start game").performScrollTo(), "Start game")
                assertEquals(800, vm.state.engine.time)
            }
            "09-suggestion-settings" -> {
                action("Training")
                hold(1.3)
                click(dialog("Suggestion settings").performScrollTo(), "Suggestion settings")
                hold(1.5)
                click(dialog("Advanced").performScrollTo(), "Advanced")
                hold(1.4)
                edit("Search time (100 to 5000 ms)", "600")
                edit("Depth limit (1 to 64 plies)", "12")
                dismissKeyboard()
                captureScreenshot("$stage-settings")
                click(dialog("Apply settings").performScrollTo(), "Apply settings")
                click(compose.onNodeWithContentDescription("Close Training tools"), "Close Training tools")
                assertEquals(HintSettings(600, 12), vm.state.hints)
            }
            "10-themes" -> {
                action("Theme")
                for (preset in listOf("Green", "Blue", "Purple", "Rose", "Amber", "Teal")) {
                    click(dialog(preset), preset)
                    hold(.4)
                }
                click(dialog("Custom RGB"), "Custom RGB")
                for ((channel, value) in listOf("Red color" to 80f, "Green color" to 110f, "Blue color" to 220f))
                    compose.onNodeWithContentDescription(channel).performScrollTo()
                        .performSemanticsAction(SemanticsActions.SetProgress) { it(value) }
                hold(1.2)
                captureScreenshot("$stage-custom-rgb")
                click(compose.onNodeWithContentDescription("Close Color theme"), "Close Color theme")
                hold(.7)
                captureScreenshot("$stage-custom-board")
            }
            else -> error("Unknown showcase stage: $stage")
        }
        assertNull(vm.error)
        val actionCompleted = SystemClock.elapsedRealtime()
        hold(.6)
        val output = File("/sdcard/Download/midnight-showcase")
        check(output.isDirectory || output.mkdirs())
        val screenshotTime = SystemClock.elapsedRealtime()
        captureScreenshot(stage)
        hold(.6)
        File(output, "$stage.json").writeText(JSONObject()
            .put("stage", stage).put("startMs", start).put("endMs", SystemClock.elapsedRealtime())
            .put("screenshotMs", screenshotTime).put("version", BuildConfig.VERSION_NAME)
            .put("actionCompletedMs", actionCompleted).put("clicks", clicks)
            .put("moves", vm.state.moves.toString()).toString(2))
        compose.runOnIdle { vm.cancel() }
    }
}
