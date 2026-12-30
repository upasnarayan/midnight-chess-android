package io.github.upasnarayan.midnightchess

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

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
}

