package io.github.upasnarayan.midnightchess

import com.github.bhlangonijr.chesslib.Piece
import com.github.bhlangonijr.chesslib.Square
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class GameTest {
    @Test fun replayPreservesSpecialMovesAndHistory() {
        val enPassant = replay(listOf("e2e4", "a7a6", "e4e5", "d7d5"))
        assertTrue(enPassant.legalMoves().any { it.uci() == "e5d6" })
        val castled = replay(listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1c4", "g8f6", "e1g1"))
        assertEquals(Piece.WHITE_KING, castled.getPiece(Square.G1))
        assertEquals(Piece.WHITE_ROOK, castled.getPiece(Square.F1))
        assertEquals("O-O", sanHistory(listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1c4", "g8f6", "e1g1")).last())
    }

    @Test fun promotionsAndFinishedPositionsUseRulesLibrary() {
        val board = replay(listOf("a2a4", "h7h5", "a4a5", "h5h4", "a5a6", "h4h3", "a6b7", "h3g2"))
        assertEquals(4, board.legalMoves().count { it.from == Square.B7 && it.to == Square.A8 })
        val mate = replay(listOf("f2f3", "e7e5", "g2g4", "d8h4"))
        assertTrue(mate.finished)
        assertEquals("Black wins · Checkmate", mate.status())
    }

    @Test fun restoredHistoryRetainsRepetitionAndSettings() {
        val moves = listOf("g1f3", "g8f6", "f3g1", "f6g8", "g1f3", "g8f6", "f3g1", "f6g8")
        val saved = SavedState(computer = false, moves = moves, engine = EngineSettings(3, false, 1500, 900),
            hints = HintSettings(150, 4), theme = "#123456")
        val restored = Json.decodeFromString<SavedState>(Json.encodeToString(saved)).validated()
        assertEquals(saved, restored)
        assertTrue(replay(restored.moves).isRepetition)
    }

    @Test fun invalidSettingsAndHistoriesAreRejected() {
        listOf(
            SavedState(moves = listOf("e2e5")), SavedState(version = 2), SavedState(theme = "red"),
            SavedState(engine = EngineSettings(skill = 21)), SavedState(engine = EngineSettings(elo = 500)),
            SavedState(hints = HintSettings(99, 20)), SavedState(hints = HintSettings(600, 65))
        ).forEach { state ->
            assertThrows(IllegalArgumentException::class.java) { state.validated() }
        }
    }

    @Test fun resetThresholdAndMateDistanceHaveCorrectSemantics() {
        assertFalse(significantLoss(Evaluation(99), Evaluation(0)))
        assertTrue(significantLoss(Evaluation(100), Evaluation(0)))
        assertFalse(significantLoss(Evaluation(3, true), Evaluation(8, true)))
        assertTrue(significantLoss(Evaluation(3, true), Evaluation(-2, true)))
    }
}

