package io.github.upasnarayan.midnightchess

import com.github.bhlangonijr.chesslib.Board
import com.github.bhlangonijr.chesslib.Piece
import com.github.bhlangonijr.chesslib.Side
import com.github.bhlangonijr.chesslib.Square
import com.github.bhlangonijr.chesslib.PieceType
import com.github.bhlangonijr.chesslib.move.Move
import com.github.bhlangonijr.chesslib.move.MoveList
import kotlinx.serialization.Serializable

@Serializable
data class EngineSettings(val skill: Int = 0, val limitStrength: Boolean = false, val elo: Int = 1320, val time: Int = 600) {
    fun validated() = apply {
        require(skill in 0..20 && elo in 1320..3190 && time in 100..5000) { "Invalid Stockfish settings." }
    }
}

@Serializable
data class HintSettings(val time: Int = 600, val depth: Int = 20) {
    fun validated() = apply {
        require(time in 100..5000 && depth in 1..64) { "Use 100 to 5000 ms and depth 1 to 64." }
    }
}

@Serializable
data class SavedState(
    val version: Int = 1,
    val computer: Boolean = true,
    val humanWhite: Boolean = true,
    val flipped: Boolean = false,
    val moves: List<String> = emptyList(),
    val engine: EngineSettings = EngineSettings(),
    val hints: HintSettings = HintSettings(),
    val theme: String = "#c5e99a",
    val legalHints: Boolean = true
) {
    fun validated() = apply {
        require(version == 1 && moves.size <= 20000) { "Unsupported saved game." }
        engine.validated()
        hints.validated()
        require(Regex("#[0-9a-fA-F]{6}").matches(theme)) { "Invalid saved theme." }
        replay(moves)
    }
}

private val uciMove = Regex("[a-h][1-8][a-h][1-8][qrbn]?")

fun replay(moves: List<String>): Board = Board().apply {
    moves.forEach { uci ->
        require(uciMove.matches(uci)) { "Invalid saved move." }
        val move = Move(uci, sideToMove)
        require(legalMoves().contains(move) && doMove(move, true)) { "Illegal saved move: $uci" }
    }
}

fun sanHistory(moves: List<String>): List<String> {
    val list = MoveList()
    var side = Side.WHITE
    for (uci in moves) {
        list.add(Move(uci, side))
        side = side.flip()
    }
    return list.toSanArray().toList()
}

fun Board.capturedBy(side: Side): List<Piece> = backup
    .filter { it.sideToMove == side && it.capturedPiece != Piece.NONE }
    .map { it.capturedPiece }

fun Board.resultLabel(computer: Boolean, humanWhite: Boolean): String =
    if (isMated && computer) {
        val humanWon = (sideToMove == Side.BLACK) == humanWhite
        "${if (humanWon) "You won" else "You lost"} · Checkmate"
    } else status()

val Board.hasInsufficientMaterial: Boolean get() {
    val material = (0..63).map { Square.squareAt(it) to getPiece(Square.squareAt(it)) }
        .filter { (_, piece) -> piece != Piece.NONE && piece.pieceType != PieceType.KING }
    if (material.isEmpty()) return true
    val minor = setOf(PieceType.BISHOP, PieceType.KNIGHT)
    if (material.size == 1) return material.single().second.pieceType in minor
    return material.all { it.second.pieceType == PieceType.BISHOP } &&
        material.map { (square, _) -> (square.ordinal / 8 + square.ordinal % 8) % 2 }.distinct().size == 1
}
val Board.drawn: Boolean get() = isStaleMate || isRepetition || hasInsufficientMaterial || halfMoveCounter >= 100
val Board.finished: Boolean get() = isMated || drawn
fun Side.label() = if (this == Side.WHITE) "White" else "Black"
fun Board.status(): String = when {
    isMated -> "${sideToMove.flip().label()} wins · Checkmate"
    isStaleMate -> "Draw by stalemate"
    isRepetition -> "Draw by repetition"
    hasInsufficientMaterial -> "Draw by insufficient material"
    halfMoveCounter >= 100 -> "Draw by fifty-move rule"
    isKingAttacked -> "${sideToMove.label()} to move · Check"
    else -> "${sideToMove.label()} to move"
}

fun Move.uci(): String = toString().lowercase()
fun moveLabel(index: Int, san: String) = "${index / 2 + 1}${if (index % 2 == 0) "." else "..."} $san"
fun Piece.description() = if (this == Piece.NONE) "empty" else
    "${pieceSide.label()} ${pieceType.name.lowercase()}"

data class Evaluation(val value: Int, val mate: Boolean = false) {
    fun forSide(turn: Side, learner: Side) = copy(value = value * if (turn == learner) 1 else -1)
    val comparable: Int get() = if (mate) value.compareTo(0) * (100000 - kotlin.math.abs(value).coerceAtMost(999) * 10) else value
}
data class SearchResult(val move: String, val score: Evaluation, val depth: Int)
data class Mistake(val index: Int, val played: String, val suggested: String, val san: String)

fun significantLoss(before: Evaluation, after: Evaluation): Boolean {
    if (before.mate && after.mate && before.value.compareTo(0) == after.value.compareTo(0)) return false
    return before.comparable - after.comparable >= 100
}

