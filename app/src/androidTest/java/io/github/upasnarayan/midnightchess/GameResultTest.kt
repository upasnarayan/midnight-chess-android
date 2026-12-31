package io.github.upasnarayan.midnightchess

import android.graphics.Bitmap
import android.animation.ValueAnimator
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.github.bhlangonijr.chesslib.Square
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class GameResultTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val mate = listOf("f2f3", "e7e5", "g2g4", "d8h4")

    private fun render(saved: SavedState): ChessViewModel {
        lateinit var vm: ChessViewModel
        compose.activityRule.scenario.onActivity { activity ->
            vm = ChessViewModel(activity.application) { saved }
            activity.setContent { MidnightApp(vm) }
        }
        compose.waitUntil(10000) { vm.loaded }
        compose.waitForIdle()
        return vm
    }

    @Test fun resultBarUsesExplicitOutcomeTextAndConsistentColorsAcrossThemes() {
        val repetition = listOf("g1f3", "g8f6", "f3g1", "f6g8", "g1f3", "g8f6", "f3g1", "f6g8")
        val cases = listOf(
            Triple(SavedState(moves = mate, humanWhite = false), "You won · Checkmate", 0xfff2c14e.toInt()),
            Triple(SavedState(moves = mate, theme = "#a2c7eb"), "You lost · Checkmate", 0xff9db4d0.toInt()),
            Triple(SavedState(moves = mate, computer = false), "Black wins · Checkmate", 0xfff2c14e.toInt()),
            Triple(SavedState(moves = repetition, theme = "#c7a2eb"), "Draw by repetition", 0xffd0d3d8.toInt())
        )
        for ((index, case) in cases.withIndex()) {
            val (saved, label, expected) = case
            render(saved)
            compose.onNodeWithText(label).assertIsDisplayed()
            val image = compose.onNodeWithTag("game-status").captureToImage().toPixelMap()
            var colored = 0
            for (y in 0 until image.height) for (x in 0 until image.width) {
                if (image[x, y].toArgb() == expected) colored++
            }
            assertTrue("Result color should fill the status bar", colored > image.width * image.height / 3)
            assertTrue(androidx.core.graphics.ColorUtils.calculateContrast(0xff141817.toInt(), expected) >= 4.5)
            compose.mainClock.advanceTimeBy(100)
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            android.os.SystemClock.sleep(300)
            val bitmap = checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
            saveValidationArtifact("game-result-$index.png", "image/png") {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            bitmap.recycle()
        }
    }

    @Test fun gameOverColorDoesNotChangeBoardBoundsAndUndoClearsTheResult() {
        val vm = render(SavedState(computer = false, moves = mate.dropLast(1)))
        val before = compose.onNodeWithTag("chessboard").getUnclippedBoundsInRoot()
        compose.runOnIdle { vm.tap(Square.D8); vm.tap(Square.H4) }
        compose.onNodeWithText("Black wins · Checkmate").assertIsDisplayed()
        assertEquals(before, compose.onNodeWithTag("chessboard").getUnclippedBoundsInRoot())
        compose.runOnIdle { vm.undo() }
        compose.onNodeWithText("Black wins · Checkmate").assertDoesNotExist()
        assertEquals(before, compose.onNodeWithTag("chessboard").getUnclippedBoundsInRoot())
    }

    @Test fun newResultRevealsLeftToRightAndDisabledAnimationShowsItImmediately() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val resolver = instrumentation.targetContext.contentResolver
        val original = Settings.Global.getString(resolver, Settings.Global.ANIMATOR_DURATION_SCALE)
        instrumentation.uiAutomation.adoptShellPermissionIdentity("android.permission.WRITE_SECURE_SETTINGS")
        try {
            for (enabled in listOf(true, false)) {
                Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, if (enabled) 1f else 0f)
                compose.waitUntil(10000) { ValueAnimator.areAnimatorsEnabled() == enabled }
                val vm = render(SavedState(computer = false, moves = mate.dropLast(1)))
                val before = compose.onNodeWithTag("chessboard").getUnclippedBoundsInRoot()
                val bounds = compose.onNodeWithTag("game-status").fetchSemanticsNode().boundsInWindow
                compose.mainClock.autoAdvance = false
                compose.activityRule.scenario.onActivity { vm.tap(Square.D8); vm.tap(Square.H4) }
                compose.mainClock.advanceTimeByFrame()
                compose.mainClock.advanceTimeByFrame()
                val amounts = mutableListOf<Int>()
                repeat(if (enabled) 11 else 1) { frame ->
                    SystemClock.sleep(if (enabled) 60 else 100)
                    compose.mainClock.advanceTimeByFrame()
                    instrumentation.waitForIdleSync()
                    val image = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
                    val y = bounds.top.toInt() + 2
                    var gold = 0
                    var rightmost = -1
                    for (x in bounds.left.toInt() + 5 until bounds.right.toInt() - 5) {
                        if (image.getPixel(x, y) == 0xfff2c14e.toInt()) {
                            gold++
                            rightmost = x - bounds.left.toInt()
                        }
                    }
                    amounts += gold
                    if (enabled) {
                        saveValidationArtifact("result-sweep-$frame.png", "image/png") {
                            image.compress(Bitmap.CompressFormat.PNG, 100, it)
                        }
                        if (gold > 0) assertTrue("Gold must extend from the left",
                            rightmost <= gold + 12)
                    } else assertTrue("Reduced motion must show the complete bar", gold > bounds.width * .9f)
                    image.recycle()
                }
                compose.mainClock.autoAdvance = true
                if (enabled) {
                    val maximum = amounts.max()
                    assertTrue("Must render intermediate sweep frames: $amounts", amounts.any { it in 1 until maximum - 20 })
                    assertTrue("Sweep must progress left to right: $amounts", amounts.zipWithNext().all { (a, b) -> b >= a })
                }
                assertEquals(before, compose.onNodeWithTag("chessboard").getUnclippedBoundsInRoot())
            }
        } finally {
            compose.mainClock.autoAdvance = true
            Settings.Global.putString(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, original)
            instrumentation.uiAutomation.dropShellPermissionIdentity()
        }
    }
}
