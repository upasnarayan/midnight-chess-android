package io.github.upasnarayan.midnightchess

import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

class StoreScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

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
                    for (label in listOf("Theme", "About", "New game", "Training")) {
                        compose.onNodeWithText(label).assertExists()
                    }
                    val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
                    assertEquals(width, bitmap.width)
                    assertEquals(height, bitmap.height)
                    val file = File(output, "$device/$name.png")
                    check(file.parentFile!!.isDirectory || file.parentFile!!.mkdirs())
                    file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                    val board = compose.onNodeWithTag("chessboard").fetchSemanticsNode().boundsInWindow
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
                compose.onNodeWithText("New game").performClick()
                compose.onNodeWithContentDescription("Computer skill level").performScrollTo().performSemanticsAction(
                    androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(7f) }
                compose.onNode(hasText("Advanced") and hasAnyAncestor(isDialog())).performScrollTo().performClick()
                compose.onNodeWithText("Skill Level (0 to 20)").performScrollTo().assertIsDisplayed()
                capture("03-difficulty")
                compose.onNodeWithContentDescription("Close Start a new game").performClick()
                compose.runOnIdle { vm.setTheme("#a2c7eb") }
                compose.onNodeWithText("Theme").performClick()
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
