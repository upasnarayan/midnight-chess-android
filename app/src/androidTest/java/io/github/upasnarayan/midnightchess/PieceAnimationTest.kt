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
import org.json.JSONArray
import org.json.JSONObject
import androidx.test.filters.SdkSuppress

@SdkSuppress(minSdkVersion = 29)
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

    private fun renderGame(saved: SavedState): ChessViewModel {
        lateinit var vm: ChessViewModel
        compose.activityRule.scenario.onActivity { activity ->
            vm = ChessViewModel(activity.application) { saved }
            activity.setContent { MidnightApp(vm) }
        }
        compose.waitUntil(10000) { vm.loaded }
        compose.onNodeWithTag("chessboard").assertIsDisplayed()
        assertNull("Restoring a game must not replay old animations", vm.boardMotion)
        return vm
    }

    private fun localGame() = renderGame(SavedState(computer = false))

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

    private fun assertPawnVisibleBetweenSquares(vm: ChessViewModel, from: Rect, to: Rect, direction: String) {
        var observed = false
        val samples = JSONArray()
        val images = mutableListOf<Bitmap>()
        val start = SystemClock.elapsedRealtime()
        repeat(6) { index ->
            SystemClock.sleep(40)
            compose.mainClock.advanceTimeByFrame()
            val screenshot = checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
            images += screenshot
            val center = whitePawnCenter(screenshot, from, to)
            samples.put(JSONObject().put("frame", index).put("elapsedMs", SystemClock.elapsedRealtime() - start)
                .put("whitePieceCenterY", center).put("motionId", vm.boardMotion?.id)
                .put("fromCenterY", from.center.y).put("toCenterY", to.center.y)
                .put("nativeMotionEnabled", ValueAnimator.areAnimatorsEnabled()))
            if (center != null && center > minOf(from.center.y, to.center.y) + 10 &&
                center < maxOf(from.center.y, to.center.y) - 10) observed = true
        }
        images.forEachIndexed { index, image ->
            saveValidationArtifact("piece-$direction-$index.png", "image/png") { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        saveValidationArtifact("piece-$direction-report.json", "application/json") { it.write(samples.toString(2).toByteArray()) }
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
        assertPawnVisibleBetweenSquares(vm, from, to, "forward")
        compose.onNodeWithContentDescription("e4, White pawn", substring = true).assertExists()
        assertEquals(board, compose.onNodeWithTag("chessboard").getUnclippedBoundsInRoot())
        compose.activityRule.scenario.onActivity { vm.undo() }
        assertTrue(vm.state.moves.isEmpty())
        assertPawnVisibleBetweenSquares(vm, to, from, "undo")
        compose.onNodeWithContentDescription("e2, White pawn").assertExists()
        assertEquals(board, compose.onNodeWithTag("chessboard").getUnclippedBoundsInRoot())
    }

    @Test fun reducedMotionSkipsMovementAndFlipOrNewGameCannotLeaveStalePieces() {
        val vm = localGame()
        compose.activityRule.scenario.onActivity { vm.tap(Square.E2); vm.tap(Square.E4) }
        SystemClock.sleep(50)
        compose.activityRule.scenario.onActivity { vm.flip() }
        compose.waitUntil(10000) { vm.boardMotion == null }
        compose.onNodeWithContentDescription("e4, White pawn", substring = true).assertExists()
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
        compose.onNodeWithContentDescription("e4, White pawn", substring = true).assertExists()
        compose.onNodeWithTag("moving-piece-e2-e4", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun resetWithNoQualifyingMistakeShowsAVisibleResultAndKeepsTheGame() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val preferred = kotlinx.coroutines.runBlocking {
            Stockfish(context).search(emptyList(), EngineSettings(20, false, 1320, 300), 18).move
        }
        lateinit var vm: ChessViewModel
        compose.activityRule.scenario.onActivity { activity ->
            vm = ChessViewModel(activity.application) { SavedState(computer = false, moves = listOf(preferred)) }
            activity.setContent { MidnightApp(vm) }
        }
        compose.waitUntil(10000) { vm.loaded }
        if (compose.onAllNodesWithText("Training").fetchSemanticsNodes().isEmpty())
            compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Training").performScrollTo().performClick()
        compose.onNode(hasText("Reset to last good move") and hasAnyAncestor(isDialog())).performClick()
        compose.waitUntil(15000) { vm.busy == null }
        compose.onNodeWithText("Reset analysis").assertIsDisplayed()
        compose.onNodeWithText("No significant mistake found at this search depth. Your game has not changed.").assertIsDisplayed()
        assertEquals(listOf(preferred), vm.state.moves)
        compose.onNodeWithContentDescription("Close Reset analysis").performClick()
    }

    @Test fun flipAnimatesWithinTheSameBoardFrameAndReducedMotionSkipsIt() {
        val vm = localGame()
        val before = checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        compose.activityRule.scenario.onActivity { vm.flip() }
        compose.mainClock.advanceTimeByFrame()
        SystemClock.sleep(100)
        compose.mainClock.advanceTimeByFrame()
        val middle = checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        compose.waitUntil(10000) { vm.boardFlipMotion == null }
        val after = checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        assertTrue(vm.state.flipped)
        assertFalse("The flip must show an intermediate rotated frame", middle.sameAs(before) || middle.sameAs(after))
        assertTrue(vm.state.moves.isEmpty())
        setMotion(0f)
        compose.waitUntil(10000) { !ValueAnimator.areAnimatorsEnabled() }
        compose.activityRule.scenario.onActivity { vm.flip() }
        compose.waitUntil(10000) { vm.boardFlipMotion == null }
        assertFalse(vm.state.flipped)
    }

    @Test fun selectingAPieceOrEmptySquareDoesNotSilentlyCancelAnalysis() {
        val vm = localGame()
        compose.activityRule.scenario.onActivity {
            vm.setHints(HintSettings(1000, 64))
            vm.suggest()
            val search = vm.busy
            assertNotNull(search)
            vm.tap(Square.A3)
            assertEquals(search, vm.busy)
            vm.tap(Square.E2)
            assertEquals(Square.E2, vm.selected)
            assertEquals(search, vm.busy)
            assertTrue(vm.state.moves.isEmpty())
            vm.cancel()
            vm.setHints(HintSettings())
        }
    }

    @Test fun undoChoosesComputerReplyThenHumanMoveButLocalModeOnlyOneMove() {
        for (computer in listOf(false, true)) {
            val vm = renderGame(SavedState(computer = computer, moves = listOf("e2e4", "e7e5")))
            compose.activityRule.scenario.onActivity {
                vm.undo()
                val frames = checkNotNull(vm.boardMotion).frames
                assertEquals(if (computer) 2 else 1, frames.size)
                assertEquals(PieceMotion(Square.E5, Square.E7,
                    com.github.bhlangonijr.chesslib.Piece.BLACK_PAWN), frames[0].motions.single())
                if (computer) {
                    assertEquals(PieceMotion(Square.E4, Square.E2,
                        com.github.bhlangonijr.chesslib.Piece.WHITE_PAWN), frames[1].motions.single())
                }
                assertEquals(if (computer) emptyList<String>() else listOf("e2e4"), vm.state.moves)
            }
            compose.waitUntil(10000) { vm.boardMotion == null }
        }
    }

    @Test fun fastComputerRepliesWaitForHumanAnimationInEitherColorAndThenForBoardFlip() {
        for (white in listOf(true, false)) {
            lateinit var vm: ChessViewModel
            val initial = if (white) emptyList() else listOf("e2e4")
            compose.activityRule.scenario.onActivity { activity ->
                // No renderer: the test explicitly acknowledges each completed animation.
                vm = ChessViewModel(activity.application) {
                    SavedState(computer = true, humanWhite = white, moves = initial,
                        engine = EngineSettings(time = 100))
                }
            }
            compose.waitUntil(10000) { vm.loaded }
            var motion = 0L
            compose.activityRule.scenario.onActivity {
                vm.tap(if (white) Square.D2 else Square.E7)
                vm.tap(if (white) Square.D4 else Square.E5)
                motion = checkNotNull(vm.boardMotion).id
            }
            SystemClock.sleep(1500)
            compose.runOnIdle {
                assertNull(vm.error)
                assertEquals("Computer must not apply a reply before the human animation completes",
                    initial.size + 1, vm.state.moves.size)
                assertEquals(motion, vm.boardMotion!!.id)
                assertNotNull(vm.busy)
                vm.flip()
                vm.finishBoardMotion(motion) // An old callback must not bypass the flip.
            }
            SystemClock.sleep(250)
            compose.runOnIdle {
                assertEquals(initial.size + 1, vm.state.moves.size)
                vm.finishBoardFlip(checkNotNull(vm.boardFlipMotion))
            }
            compose.waitUntil(10000) { vm.state.moves.size == initial.size + 2 && vm.busy == null }
            compose.runOnIdle {
                val reply = checkNotNull(vm.boardMotion)
                assertNotEquals(motion, reply.id)
                assertEquals(1, reply.frames.size)
                vm.finishBoardMotion(reply.id)
                vm.newGame(false, true, EngineSettings())
            }
        }
    }

    @Test fun undoOrNewGameDiscardsAReplyWaitingForHumanAnimation() {
        for (newGame in listOf(false, true)) {
            lateinit var vm: ChessViewModel
            compose.activityRule.scenario.onActivity { activity ->
                vm = ChessViewModel(activity.application) {
                    SavedState(computer = true, engine = EngineSettings(time = 100))
                }
            }
            compose.waitUntil(10000) { vm.loaded }
            var oldMotion = 0L
            compose.activityRule.scenario.onActivity {
                vm.tap(Square.E2)
                vm.tap(Square.E4)
                oldMotion = checkNotNull(vm.boardMotion).id
            }
            SystemClock.sleep(1000)
            compose.runOnIdle {
                assertEquals(listOf("e2e4"), vm.state.moves)
                if (newGame) vm.newGame(false, true, EngineSettings()) else vm.undo()
                vm.finishBoardMotion(oldMotion)
                vm.boardMotion?.let { vm.finishBoardMotion(it.id) }
            }
            SystemClock.sleep(250)
            compose.runOnIdle {
                assertTrue(vm.state.moves.isEmpty())
                assertNull(vm.busy)
                assertNull(vm.error)
            }
        }
    }
}
