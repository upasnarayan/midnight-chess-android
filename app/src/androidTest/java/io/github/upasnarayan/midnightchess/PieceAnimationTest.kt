package io.github.upasnarayan.midnightchess

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.github.bhlangonijr.chesslib.Square
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class PieceAnimationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private var originalScale: String? = null

    @Before fun enableAndroidMotion() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        originalScale = Settings.Global.getString(instrumentation.targetContext.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE)
        instrumentation.uiAutomation.adoptShellPermissionIdentity("android.permission.WRITE_SECURE_SETTINGS")
        setMotion(1f)
        compose.waitUntil(10000) { ValueAnimator.areAnimatorsEnabled() }
    }

    @After fun restoreAndroidMotion() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        try {
            Settings.Global.putString(instrumentation.targetContext.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE, originalScale)
        } finally { instrumentation.uiAutomation.dropShellPermissionIdentity() }
    }

    private fun setMotion(scale: Float) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, scale))
    }

    private fun localGame(): ChessViewModel {
        lateinit var vm: ChessViewModel
        compose.activityRule.scenario.onActivity { activity ->
            vm = ChessViewModel(activity.application) { SavedState(computer = false) }
            activity.setContent { MidnightApp(vm) }
        }
        compose.waitUntil(10000) { vm.loaded }
        compose.onNodeWithTag("chessboard").assertIsDisplayed()
        assertNull("Restoring a game must not replay old animations", vm.boardMotion)
        return vm
    }

    private fun whitePawnCenter(bitmap: Bitmap, from: Rect, to: Rect): Float? {
        val x0 = maxOf(0, from.left.toInt() + 4)
        val x1 = minOf(bitmap.width, from.right.toInt() - 4)
        val y0 = maxOf(0, minOf(from.top, to.top).toInt())
        val y1 = minOf(bitmap.height, maxOf(from.bottom, to.bottom).toInt())
        var total = 0L
        var count = 0
        for (y in y0 until y1) for (x in x0 until x1) {
            val pixel = bitmap.getPixel(x, y)
            if (android.graphics.Color.red(pixel) > 225 && android.graphics.Color.green(pixel) > 225 &&
                android.graphics.Color.blue(pixel) in 195..230) {
                total += y
                count++
            }
        }
        return if (count > 20) total.toFloat() / count else null
    }

    private fun assertPawnVisibleBetweenSquares(vm: ChessViewModel, from: Rect, to: Rect) {
        var observed = false
        repeat(6) {
            SystemClock.sleep(40)
            val screenshot = checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
            val center = whitePawnCenter(screenshot, from, to)
            if (center != null && center > minOf(from.center.y, to.center.y) + 10 &&
                center < maxOf(from.center.y, to.center.y) - 10) observed = true
        }
        assertTrue("Actual rendered piece must pass between its source and destination, not jump", observed)
        compose.waitUntil(10000) { vm.boardMotion == null }
    }

    @Test fun forwardAndUndoAnimateRenderedPawnWithoutChangingLayoutOrGameState() {
        val vm = localGame()
        val board = compose.onNodeWithTag("chessboard").getUnclippedBoundsInRoot()
        val from = compose.onNodeWithTag("square-e2").fetchSemanticsNode().boundsInRoot
        val to = compose.onNodeWithTag("square-e4").fetchSemanticsNode().boundsInRoot
        compose.activityRule.scenario.onActivity { vm.tap(Square.E2); vm.tap(Square.E4) }
        assertEquals(listOf("e2e4"), vm.state.moves)
        assertPawnVisibleBetweenSquares(vm, from, to)
        compose.onNodeWithContentDescription("e4, White pawn").assertExists()
        assertEquals(board, compose.onNodeWithTag("chessboard").getUnclippedBoundsInRoot())
        compose.activityRule.scenario.onActivity { vm.undo() }
        assertTrue(vm.state.moves.isEmpty())
        assertPawnVisibleBetweenSquares(vm, to, from)
        compose.onNodeWithContentDescription("e2, White pawn").assertExists()
        assertEquals(board, compose.onNodeWithTag("chessboard").getUnclippedBoundsInRoot())
    }

    @Test fun reducedMotionSkipsMovementAndFlipOrNewGameCannotLeaveStalePieces() {
        val vm = localGame()
        compose.activityRule.scenario.onActivity { vm.tap(Square.E2); vm.tap(Square.E4) }
        SystemClock.sleep(50)
        compose.activityRule.scenario.onActivity { vm.flip() }
        compose.waitUntil(10000) { vm.boardMotion == null }
        compose.onNodeWithContentDescription("e4, White pawn").assertExists()
        compose.onNodeWithTag("moving-piece-e2-e4", useUnmergedTree = true).assertDoesNotExist()
        compose.activityRule.scenario.onActivity {
            vm.newGame(false, true, EngineSettings())
            vm.tap(Square.D2)
            vm.tap(Square.D4)
            vm.newGame(false, true, EngineSettings())
        }
        compose.waitUntil(10000) { vm.boardMotion == null }
        assertTrue(vm.state.moves.isEmpty())
        compose.onNodeWithContentDescription("d2, White pawn").assertExists()
        setMotion(0f)
        compose.waitUntil(10000) { !ValueAnimator.areAnimatorsEnabled() }
        compose.activityRule.scenario.onActivity { vm.tap(Square.E2); vm.tap(Square.E4) }
        compose.waitUntil(10000) { vm.boardMotion == null }
        compose.onNodeWithContentDescription("e4, White pawn").assertExists()
        compose.onNodeWithTag("moving-piece-e2-e4", useUnmergedTree = true).assertDoesNotExist()
    }
}
