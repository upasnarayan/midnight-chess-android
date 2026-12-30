package io.github.upasnarayan.midnightchess

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.lifecycle.ViewModelProvider
import androidx.core.graphics.ColorUtils
import androidx.compose.ui.graphics.toArgb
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
        compose.onNodeWithText("New game").performScrollTo().performClick()
        compose.onNodeWithText("Local", useUnmergedTree = true).performClick()
        compose.onNodeWithText("Start game").performScrollTo().performClick()
        compose.onNodeWithContentDescription("e2, White pawn").performScrollTo().performClick()
        compose.onNodeWithContentDescription("e4, empty, legal destination").performScrollTo().performClick()
        compose.onNodeWithContentDescription("e4, White pawn").assertExists()
        compose.onNodeWithText("New game").performScrollTo().performClick()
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
}

