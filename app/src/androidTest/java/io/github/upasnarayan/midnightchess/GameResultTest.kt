package io.github.upasnarayan.midnightchess

import android.graphics.Bitmap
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
}
