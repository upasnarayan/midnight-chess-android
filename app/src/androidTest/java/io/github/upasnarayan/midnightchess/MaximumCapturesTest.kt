package io.github.upasnarayan.midnightchess

import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.github.bhlangonijr.chesslib.Board
import com.github.bhlangonijr.chesslib.Piece
import com.github.bhlangonijr.chesslib.Side
import com.github.bhlangonijr.chesslib.move.Move
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class MaximumCapturesTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun shell(command: String) {
        val fd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.readBytes() }
    }

    @Test fun allFifteenCapturesRemainAccessibleWithoutChangingBoardSizeAcrossLayouts() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val moves = instrumentation.context.assets.open("max-captures.txt").bufferedReader()
            .use { it.readText().trim().split(Regex("\\s+")) }
        val game = Board()
        moves.forEach { uci ->
            assertFalse("Fixture must not continue after a game over: $uci", game.finished)
            assertTrue(game.doMove(Move(uci, game.sideToMove), true))
        }
        assertTrue(game.hasInsufficientMaterial)
        assertEquals(15, game.capturedBy(Side.WHITE).size)
        assertEquals(15, game.capturedBy(Side.BLACK).size)
        assertFalse(game.capturedBy(Side.WHITE).contains(Piece.NONE))
        val density = compose.activity.resources.displayMetrics.density
        val originalScale = compose.activity.resources.configuration.fontScale
        try {
            for ((width, height) in listOf(320 to 568, 411 to 891, 600 to 960, 960 to 600,
                800 to 1280, 1280 to 800)) {
                shell("wm size ${(width * density).toInt()}x${(height * density).toInt()}")
                compose.waitUntil(10000) {
                    val config = compose.activity.resources.configuration
                    kotlin.math.abs(config.screenWidthDp - width) <= 2 &&
                        kotlin.math.abs(config.screenHeightDp - height) <= 2
                }
                lateinit var vm: ChessViewModel
                compose.activityRule.scenario.onActivity { activity ->
                    vm = ChessViewModel(activity.application) { SavedState(computer = false, moves = moves) }
                    activity.setContent { MidnightApp(vm) }
                }
                compose.waitUntil(10000) { vm.loaded }
                val before = compose.onNodeWithTag("chessboard").getUnclippedBoundsInRoot()
                for (side in listOf(Side.WHITE, Side.BLACK)) {
                    val node = compose.onNodeWithTag("captured-${side.name.lowercase()}").assertIsDisplayed()
                    node.assertContentDescriptionEquals(
                        "${side.label()} captured: ${game.capturedBy(side).joinToString { it.description() }}")
                    val captures = node.getUnclippedBoundsInRoot()
                    val labelTag = if (side == Side.BLACK) "opponent-label" else "player-label"
                    val strip = compose.onNodeWithTag(labelTag).getUnclippedBoundsInRoot()
                    assertTrue(captures.left >= strip.left - 1.dp && captures.right <= strip.right + 1.dp)
                    for (index in 0 until 15) {
                        val piece = compose.onNodeWithTag("captured-${side.name.lowercase()}-$index",
                            useUnmergedTree = true).assertIsDisplayed().getUnclippedBoundsInRoot()
                        assertTrue("Every captured piece must fit inside the strip",
                            piece.left >= strip.left - 1.dp && piece.right <= strip.right + 1.dp &&
                                piece.top >= strip.top - 1.dp && piece.bottom <= strip.bottom + 1.dp)
                    }
                }
                capture("maximum-captures-${width}x$height.png")
                compose.runOnIdle { vm.newGame(false, true, EngineSettings()) }
                assertEquals("Maximum captures cannot shrink or move the board", before,
                    compose.onNodeWithTag("chessboard").getUnclippedBoundsInRoot())
            }
        } finally {
            shell("settings put system font_scale $originalScale")
            shell("wm size reset")
        }
    }

    private fun capture(name: String) {
        compose.mainClock.advanceTimeBy(100)
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        android.os.SystemClock.sleep(300)
        val bitmap = checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        saveValidationArtifact(name, "image/png") {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()
    }
}
