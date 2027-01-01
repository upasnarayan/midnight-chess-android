package io.github.upasnarayan.midnightchess

import com.github.bhlangonijr.chesslib.Piece
import com.github.bhlangonijr.chesslib.Square
import com.github.bhlangonijr.chesslib.Board
import com.github.bhlangonijr.chesslib.Side
import com.github.bhlangonijr.chesslib.move.Move
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class GameTest {
    @Test fun resultLabelsDistinguishTheHumanPerspectiveFromLocalPlay() {
        val mate = replay(listOf("f2f3", "e7e5", "g2g4", "d8h4"))
        assertEquals("You lost · Checkmate", mate.resultLabel(true, true))
        assertEquals("You won · Checkmate", mate.resultLabel(true, false))
        assertEquals("Black wins · Checkmate", mate.resultLabel(false, true))
        val draw = replay(listOf("g1f3", "g8f6", "f3g1", "f6g8", "g1f3", "g8f6", "f3g1", "f6g8"))
        assertEquals(draw.status(), draw.resultLabel(true, true))
    }

    @Test fun capturedListsFollowTheCapturingSideAndRewoundHistory() {
        val moves = listOf("e2e4", "d7d5", "e4d5", "d8d5", "b1c3", "d5e5", "f1e2", "e5e2")
        val board = replay(moves)
        assertEquals(listOf(Piece.BLACK_PAWN), board.capturedBy(Side.WHITE))
        assertEquals(listOf(Piece.WHITE_PAWN, Piece.WHITE_BISHOP), board.capturedBy(Side.BLACK))
        assertEquals(listOf(Piece.WHITE_PAWN), replay(moves.dropLast(1)).capturedBy(Side.BLACK))
        val restored = Json.decodeFromString<SavedState>(Json.encodeToString(SavedState(moves = moves))).validated()
        assertEquals(board.capturedBy(Side.BLACK), replay(restored.moves).capturedBy(Side.BLACK))
        assertTrue(replay(moves.take(2)).capturedBy(Side.WHITE).isEmpty())
        assertTrue(replay(emptyList()).capturedBy(Side.BLACK).isEmpty())
    }

    @Test fun capturedListsUseEnPassantAndActualPromotedPiecesNotMissingStartingMaterial() {
        val enPassant = listOf("e2e4", "a7a6", "e4e5", "d7d5", "e5d6")
        assertEquals(listOf(Piece.BLACK_PAWN), replay(enPassant).capturedBy(Side.WHITE))
        assertTrue(replay(enPassant.dropLast(1)).capturedBy(Side.WHITE).isEmpty())
        val board = Board().apply { loadFromFen("1r2k3/P7/8/8/8/8/8/4K3 w - - 0 1") }
        assertTrue(board.doMove(Move("a7a8q", Side.WHITE), true))
        assertTrue(board.capturedBy(Side.WHITE).isEmpty())
        assertTrue(board.doMove(Move("b8a8", Side.BLACK), true))
        assertEquals(listOf(Piece.WHITE_QUEEN), board.capturedBy(Side.BLACK))
        val castled = replay(listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1c4", "g8f6", "e1g1"))
        assertTrue(castled.capturedBy(Side.WHITE).isEmpty())
        assertTrue(castled.capturedBy(Side.BLACK).isEmpty())
    }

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
        val existingEloSave = saved.copy(engine = EngineSettings(0, true, 1500, 600))
        assertTrue(Json.decodeFromString<SavedState>(Json.encodeToString(existingEloSave)).validated().engine.limitStrength)
        assertFalse(EngineSettings().limitStrength)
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

    @Test fun ordinaryMovesAndTwoPlyUndoHaveCorrectAnimationFramesWithoutChangingHistory() {
        val history = listOf("e2e4", "e7e5")
        val forward = moveFrames(history.take(1), history).single()
        assertEquals(listOf(PieceMotion(Square.E7, Square.E5, Piece.BLACK_PAWN)), forward.motions)
        assertEquals(Piece.NONE, forward.pieces[Square.E7])
        assertEquals(Piece.BLACK_PAWN, forward.pieces[Square.E5])
        val undo = moveFrames(history, emptyList())
        assertEquals(2, undo.size)
        assertEquals(PieceMotion(Square.E5, Square.E7, Piece.BLACK_PAWN), undo[0].motions.single())
        assertEquals(Piece.WHITE_PAWN, undo[0].pieces[Square.E4])
        assertEquals(PieceMotion(Square.E4, Square.E2, Piece.WHITE_PAWN), undo[1].motions.single())
        assertEquals(Piece.WHITE_PAWN, undo[1].pieces[Square.E2])
        assertEquals(listOf("e2e4", "e7e5"), history)
        assertThrows(IllegalArgumentException::class.java) {
            moveFrames(history, listOf("d2d4"))
        }
    }

    @Test fun castlingAnimatesBothPiecesInBothDirectionsAndOnBothWings() {
        val kingSide = listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1c4", "g8f6", "e1g1")
        val queenSide = listOf("d2d4", "d7d5", "b1c3", "b8c6", "c1f4", "c8f5", "d1d2", "d8d7", "e1c1")
        for ((moves, rookFrom, rookTo) in listOf(
            Triple(kingSide, Square.H1, Square.F1),
            Triple(queenSide, Square.A1, Square.D1)
        )) {
            val paths = moveFrames(moves.dropLast(1), moves).single().motions
            assertEquals(2, paths.size)
            assertEquals(Piece.WHITE_KING, paths[0].piece)
            assertEquals(PieceMotion(rookFrom, rookTo, Piece.WHITE_ROOK), paths[1])
            val reverse = moveFrames(moves, moves.dropLast(1)).single().motions
            assertEquals(paths.map { PieceMotion(it.to, it.from, it.piece) }, reverse)
        }
    }

    @Test fun capturesEnPassantAndPromotionsUseTheCorrectAnimationPiecesAndRestoredBoards() {
        val enPassant = listOf("e2e4", "a7a6", "e4e5", "d7d5", "e5d6")
        val capture = moveFrames(enPassant.dropLast(1), enPassant).single()
        assertEquals(PieceMotion(Square.E5, Square.D6, Piece.WHITE_PAWN), capture.motions.single())
        assertEquals(Piece.NONE, capture.pieces[Square.D5])
        val undo = moveFrames(enPassant, enPassant.dropLast(1)).single()
        assertEquals(Piece.BLACK_PAWN, undo.pieces[Square.D5])
        val promotion = listOf("a2a4", "h7h5", "a4a5", "h5h4", "a5a6", "h4h3", "a6b7", "h3g2", "b7a8q")
        val promoted = moveFrames(promotion.dropLast(1), promotion).single()
        assertEquals(PieceMotion(Square.B7, Square.A8, Piece.WHITE_PAWN), promoted.motions.single())
        assertEquals(Piece.WHITE_QUEEN, promoted.pieces[Square.A8])
        val unpromoted = moveFrames(promotion, promotion.dropLast(1)).single()
        assertEquals(PieceMotion(Square.A8, Square.B7, Piece.WHITE_QUEEN), unpromoted.motions.single())
        assertEquals(Piece.BLACK_ROOK, unpromoted.pieces[Square.A8])
        assertEquals(Piece.WHITE_PAWN, unpromoted.pieces[Square.B7])
    }

    @Test fun twoPlyUndoAcrossSpecialMovesMatchesReplayingEachEarlierPosition() {
        for (history in listOf(
            listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1c4", "g8f6", "e1g1", "f6e4"),
            listOf("e2e4", "a7a6", "e4e5", "d7d5", "e5d6", "c7d6"),
            listOf("a2a4", "h7h5", "a4a5", "h5h4", "a5a6", "h4h3", "a6b7", "h3g2", "b7a8q", "g2h1n")
        )) {
            val frames = moveFrames(history, history.dropLast(2))
            for ((frame, size) in frames.zip(listOf(history.size - 1, history.size - 2))) {
                val expected = replay(history.take(size))
                Square.values().filter { it != Square.NONE }.forEach {
                    assertEquals("$history $it", expected.getPiece(it), frame.pieces[it])
                }
            }
            assertEquals(2, frames.size)
        }
    }

    @Test fun playableMinorPieceEndingsMustNotEndBeforePossibleCheckmate() {
        for (fen in listOf(
            "8/8/8/8/1n6/8/B7/K1k5 b - - 2 1",
            "8/8/8/8/1n6/1k6/8/KN6 b - - 0 1"
        )) {
            val board = Board().apply { loadFromFen(fen) }
            assertFalse(board.hasInsufficientMaterial)
            assertFalse(board.drawn)
            assertFalse(board.finished)
            assertEquals("Black to move", board.status())
            assertTrue(board.doMove(Move("b4c2", board.sideToMove), true))
            assertTrue(board.finished)
            assertEquals("Black wins · Checkmate", board.status())
        }
        for (fen in listOf(
            "7k/8/6K1/8/8/8/8/8 w - - 0 1",
            "7k/8/6K1/8/8/8/8/2B5 w - - 0 1",
            "7k/8/6K1/8/8/8/8/2N5 w - - 0 1",
            "7k/8/6K1/8/8/8/3b4/2B5 w - - 0 1"
        )) {
            val board = Board().apply { loadFromFen(fen) }
            assertTrue(fen, board.hasInsufficientMaterial)
            assertTrue(board.drawn)
            assertTrue(board.finished)
        }
    }
}

