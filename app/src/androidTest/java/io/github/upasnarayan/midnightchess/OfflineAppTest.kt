package io.github.upasnarayan.midnightchess

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.lifecycle.ViewModelProvider
import androidx.core.graphics.ColorUtils
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.github.bhlangonijr.chesslib.Square
import java.io.File

@RunWith(AndroidJUnit4::class)
class OfflineAppTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun nativeStockfishWorksWithBundledAssets() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val engine = Stockfish(context)
        val result = engine.search(emptyList(), EngineSettings(20, false, 1320, 150), 4)
        assertTrue(replay(emptyList()).legalMoves().any { it.uci() == result.move })
        assertTrue(result.depth in 1..4)
        val mateMoves = listOf("f2f3", "e7e5", "g2g4")
        val mate = engine.search(mateMoves, EngineSettings(20, false, 1320, 600), 12)
        assertEquals("d8h4", mate.move)
        assertTrue(replay(mateMoves + mate.move).isMated)
        val limited = engine.search(emptyList(), EngineSettings(), 0)
        assertTrue(replay(emptyList()).legalMoves().any { it.uci() == limited.move })
    }

    @Test fun localGameAndDialogCloseAreNativeAndPlayable() {
        compose.waitUntil(10000) { compose.onAllNodesWithText("New game").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("New game").assertIsDisplayed().performClick()
        compose.onNodeWithText("Local", useUnmergedTree = true).performClick()
        compose.onNodeWithText("Start game").performScrollTo().performClick()
        compose.onNodeWithContentDescription("e2, White pawn").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("e4, empty, legal destination").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("e4, White pawn").assertExists()
        compose.onNodeWithText("New game").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("Close Start a new game").performClick()
        compose.onNodeWithContentDescription("e4, White pawn").assertExists()
        compose.activityRule.scenario.recreate()
        compose.waitUntil(10000) {
            compose.onAllNodesWithContentDescription("e4, White pawn").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun computerRepliesAndTrainingRemainIndependentOfOpponentSettings() {
        lateinit var vm: ChessViewModel
        compose.runOnIdle {
            vm = ViewModelProvider(compose.activity)[ChessViewModel::class.java]
        }
        compose.waitUntil(10000) { vm.loaded }
        compose.runOnIdle {
            vm.newGame(true, true, EngineSettings(time = 100))
            vm.tap(Square.E2)
            vm.tap(Square.E4)
        }
        compose.waitUntil(15000) { vm.state.moves.size == 2 && vm.busy == null }
        compose.runOnIdle {
            assertFalse(vm.computerTurn)
            vm.setHints(HintSettings(150, 4))
            vm.suggest()
        }
        compose.waitUntil(15000) { vm.hint != null && vm.busy == null }
        compose.runOnIdle {
            assertEquals(2, vm.state.moves.size)
            assertEquals(100, vm.state.engine.time)
            assertEquals(150, vm.state.hints.time)
            assertTrue(vm.board.legalMoves().any { it.uci() == vm.hint })
            vm.undo()
            assertTrue(vm.state.moves.isEmpty())
            vm.newGame(false, true, EngineSettings())
        }
    }

    @Test fun noInternetPermissionAndReadableCustomColors() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        @Suppress("DEPRECATION")
        val permissions = context.packageManager.getPackageInfo(context.packageName,
            android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        assertFalse(permissions.contains("android.permission.INTERNET"))
        for (hex in listOf("#000000", "#ffffff", "#0000ff", "#ff0000", "#00ff00", "#123456", "#808080")) {
            val palette = boardPalette(hex)
            assertTrue(ColorUtils.calculateContrast(palette.accent.toArgb(), palette.panel.toArgb()) >= 4.5)
            for (square in listOf(palette.light, palette.dark, palette.whiteTrail, palette.blackTrail)) {
                assertTrue(ColorUtils.calculateContrast(0xff141817.toInt(), square.toArgb()) >= 4.5)
            }
        }
    }

    @Test fun compressedNetworkPreparationIsOfflineAndReused() {
        runBlocking {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val file = File(context.filesDir, "stockfish/nn-1a298aa575a0.nnue")
            if (file.exists()) assertTrue(file.delete())
            val start = android.os.SystemClock.elapsedRealtime()
            Stockfish(context).prepare()
            val unpackedMs = android.os.SystemClock.elapsedRealtime() - start
            val modified = file.lastModified()
            val length = file.length()
            assertTrue(length > 90_000_000L)
            val reuseStart = android.os.SystemClock.elapsedRealtime()
            Stockfish(context).prepare()
            val reuseMs = android.os.SystemClock.elapsedRealtime() - reuseStart
            assertEquals(modified, file.lastModified())
            assertEquals(length, file.length())
            android.util.Log.i("MidnightChessTest", "Offline model preparation: ${unpackedMs}ms; verified reuse: ${reuseMs}ms")
        }
    }

    private fun assertMainControlsFit() {
        compose.waitUntil(10000) { compose.onAllNodesWithTag("game-screen").fetchSemanticsNodes().isNotEmpty() }
        val screen = compose.onNodeWithTag("game-screen").getUnclippedBoundsInRoot()
        val labels = listOf("New game", "Training", "History", "Suggest move", "Undo move", "Flip board", "Theme", "About")
        for (label in labels) {
            val node = compose.onNodeWithText(label).assertIsDisplayed()
            val bounds = node.getUnclippedBoundsInRoot()
            assertTrue("Control exceeds screen: $bounds", bounds.left >= screen.left - 1.dp &&
                bounds.top >= screen.top - 1.dp && bounds.right <= screen.right + 1.dp && bounds.bottom <= screen.bottom + 1.dp)
            val layouts = mutableListOf<TextLayoutResult>()
            val text = compose.onNodeWithText(label, useUnmergedTree = true)
            text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val textBounds = text.getUnclippedBoundsInRoot()
            val density = compose.activity.resources.displayMetrics.density
            val widthPx = (textBounds.right - textBounds.left).value * density
            val heightPx = (textBounds.bottom - textBounds.top).value * density
            // Compose's fast text path can round fractional line widths down by one pixel.
            val complete = layouts.isNotEmpty() && layouts.all { layout ->
                !layout.multiParagraph.didExceedMaxLines && layout.lineCount > 0 &&
                    layout.getLineBottom(layout.lineCount - 1) <= heightPx + 1 &&
                    (0 until layout.lineCount).all { line ->
                        layout.getLineLeft(line) >= -1 && layout.getLineRight(line) <= widthPx + 1
                    }
            }
            assertTrue("Control '$label' text is clipped: ${layouts.map {
                "size=${it.size}, paragraph=${it.multiParagraph.width}x${it.multiParagraph.height}, lines=${it.lineCount}"
            }}, visible=${widthPx}x$heightPx", complete)
        }
        val board = compose.onNodeWithTag("chessboard").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Board exceeds screen", board.left >= screen.left - 1.dp && board.top >= screen.top - 1.dp &&
            board.right <= screen.right + 1.dp && board.bottom <= screen.bottom + 1.dp)
        val width = board.right - board.left
        val height = board.bottom - board.top
        assertTrue("Board must stay square", kotlin.math.abs(width.value - height.value) <= .75f)
        val config = compose.activity.resources.configuration
        android.util.Log.i("MidnightChessTest",
            "All main actions and board fully visible: ${config.screenWidthDp}x${config.screenHeightDp}dp, font scale ${config.fontScale}")
    }

    private fun shell(command: String) {
        val descriptor = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.readBytes() }
    }

    @Test fun entryButtonsAndBoardFitSmallPortraitAndLandscapeWithoutScrolling() {
        compose.waitUntil(10000) { compose.onAllNodesWithText("New game").fetchSemanticsNodes().isNotEmpty() }
        assertMainControlsFit()
        val density = compose.activity.resources.displayMetrics.density
        val originalFontScale = compose.activity.resources.configuration.fontScale
        try {
            shell("wm size ${(320 * density).toInt()}x${(568 * density).toInt()}")
            compose.waitUntil(10000) { compose.activity.resources.configuration.screenWidthDp <= 330 }
            compose.waitForIdle()
            assertMainControlsFit()
            compose.onNodeWithText("Training").performClick()
            compose.onNodeWithText("Reset to last good move").assertIsDisplayed()
            compose.onNodeWithText("Suggestion settings").assertIsDisplayed().performClick()
            compose.onNodeWithContentDescription("Close Suggestion settings").performClick()
            compose.onNodeWithContentDescription("Close Training tools").performClick()
            compose.onNodeWithText("History").performClick()
            compose.onNodeWithText("Move history").assertIsDisplayed()
            compose.onNodeWithContentDescription("Close Move history").performClick()
            assertMainControlsFit()
            shell("settings put system font_scale 1.3")
            compose.waitUntil(10000) { compose.activity.resources.configuration.fontScale >= 1.29f }
            compose.waitForIdle()
            assertMainControlsFit()
            compose.activityRule.scenario.onActivity {
                it.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }
            compose.waitUntil(10000) {
                compose.activity.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
            }
            compose.waitForIdle()
            assertMainControlsFit()
            lateinit var vm: ChessViewModel
            compose.runOnIdle {
                vm = ViewModelProvider(compose.activity)[ChessViewModel::class.java]
                vm.newGame(false, true, EngineSettings())
                vm.setHints(HintSettings(5000, 64))
                vm.suggest()
            }
            try {
                compose.onNodeWithText("Cancel search").assertIsDisplayed()
                assertMainControlsFit()
            } finally {
                compose.runOnIdle { vm.cancel(); vm.setHints(HintSettings()) }
                runBlocking {
                    Stockfish(InstrumentationRegistry.getInstrumentation().targetContext).prepare()
                }
            }
        } finally {
            compose.activityRule.scenario.onActivity {
                it.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            shell("settings put system font_scale $originalFontScale")
            shell("wm size reset")
        }
        compose.activityRule.scenario.onActivity {
            it.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
        try {
            compose.waitUntil(10000) {
                val config = compose.activity.resources.configuration
                config.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE && config.screenWidthDp >= 600
            }
            compose.waitForIdle()
            assertMainControlsFit()
        } finally {
            compose.activityRule.scenario.onActivity {
                it.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }
}

