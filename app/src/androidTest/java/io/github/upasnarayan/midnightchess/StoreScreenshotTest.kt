package io.github.upasnarayan.midnightchess

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.ui.graphics.toArgb
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

class StoreScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun openMainAction(label: String) {
        val short = if (label == "New game") "New" else label
        if (compose.onAllNodesWithText(short).fetchSemanticsNodes().isNotEmpty())
            compose.onNodeWithText(short).performClick()
        else {
            compose.onNodeWithContentDescription("More options").performClick()
            compose.onNodeWithText(label).performScrollTo().performClick()
        }
    }

    private fun shell(command: String) {
        val descriptor = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.readBytes() }
    }

    @Test fun captureStoreScreens() {
        val arguments = InstrumentationRegistry.getArguments()
        assumeTrue(arguments.getString("storeScreenshots") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val output = File("/sdcard/Download/midnight-store-assets")
        check(output.isDirectory || output.mkdirs())
        val captures = JSONArray()
        val opening = listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1b5", "a7a6", "b5a4", "g8f6")
        val sizes = listOf(
            Triple("phone", "1080x1920", 420),
            Triple("tablet-7-inch-class", "1920x1080", 280),
            Triple("tablet-10-inch-class", "2560x1440", 280)
        )
        try {
            for ((device, resolution, density) in sizes) {
                val (width, height) = resolution.split("x").map(String::toInt)
                shell("wm size $resolution")
                shell("wm density $density")
                compose.waitUntil(15000) {
                    val config = compose.activity.resources.configuration
                    kotlin.math.abs(config.screenWidthDp - width * 160 / density) <= 3 &&
                        kotlin.math.abs(config.screenHeightDp - height * 160 / density) <= 3
                }
                lateinit var vm: ChessViewModel
                compose.activityRule.scenario.onActivity { activity ->
                    vm = ChessViewModel(activity.application) {
                        SavedState(moves = opening, engine = EngineSettings(skill = 7))
                    }
                    activity.setContent { MidnightApp(vm) }
                }
                compose.waitUntil(15000) { vm.loaded }
                fun capture(name: String) {
                    compose.waitForIdle()
                    assertNull(vm.error)
                    compose.onNodeWithTag("chessboard").assertExists()
                    compose.mainClock.advanceTimeBy(100)
                    instrumentation.waitForIdleSync()
                    SystemClock.sleep(300)
                    val board = compose.onNodeWithTag("chessboard").fetchSemanticsNode().boundsInWindow
                    var rendered: Bitmap? = null
                    val palette = boardPalette(vm.state.theme)
                    compose.waitUntil(10000) {
                        val candidate = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
                        val ready = if (name.startsWith("01") || name.startsWith("02")) {
                            var light = 0
                            var dark = 0
                            for (y in board.top.toInt() until board.bottom.toInt() step 12) {
                                for (x in board.left.toInt() until board.right.toInt() step 12) {
                                    when (candidate.getPixel(x, y)) {
                                        palette.light.toArgb() -> light++
                                        palette.dark.toArgb() -> dark++
                                    }
                                }
                            }
                            light > 50 && dark > 50
                        } else true
                        if (ready) rendered = candidate else candidate.recycle()
                        ready
                    }
                    val bitmap = checkNotNull(rendered)
                    assertEquals(width, bitmap.width)
                    assertEquals(height, bitmap.height)
                    val file = File(output, "$device/$name.png")
                    check(file.parentFile!!.isDirectory || file.parentFile!!.mkdirs())
                    file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                    captures.put(JSONObject().put("file", "$device/$name.png")
                        .put("width", width).put("height", height).put("densityDpi", density)
                        .put("board", JSONObject().put("left", board.left).put("top", board.top)
                            .put("right", board.right).put("bottom", board.bottom)))
                    bitmap.recycle()
                }
                compose.onNodeWithTag("chessboard").assertIsDisplayed()
                capture("01-play")
                compose.runOnIdle { vm.suggest() }
                compose.waitUntil(15000) { vm.hint != null && vm.busy == null }
                capture("02-move-suggestion")
                openMainAction("New game")
                compose.onNodeWithContentDescription("Computer skill level").performScrollTo().performSemanticsAction(
                    androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(7f) }
                compose.onNode(hasText("Advanced") and hasAnyAncestor(isDialog())).performScrollTo().performClick()
                compose.onNodeWithText("Skill Level (0 to 20)").performScrollTo().assertIsDisplayed()
                capture("03-difficulty")
                compose.onNodeWithContentDescription("Close Start a new game").performClick()
                compose.runOnIdle { vm.setTheme("#a2c7eb") }
                openMainAction("Theme")
                compose.onNodeWithText("Custom RGB").assertIsDisplayed()
                capture("04-themes")
                compose.onNodeWithContentDescription("Close Color theme").performClick()
                compose.runOnIdle { vm.cancel() }
            }
            File(output, "capture-manifest.json").writeText(JSONObject()
                .put("source", BuildConfig.VERSION_NAME)
                .put("captures", captures).toString(2))
        } finally {
            shell("wm size reset")
            shell("wm density reset")
        }
    }
}
