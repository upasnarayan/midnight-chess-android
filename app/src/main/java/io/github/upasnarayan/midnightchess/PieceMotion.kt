package io.github.upasnarayan.midnightchess

import com.github.bhlangonijr.chesslib.Piece
import com.github.bhlangonijr.chesslib.PieceType
import com.github.bhlangonijr.chesslib.Square
import com.github.bhlangonijr.chesslib.move.Move

data class PieceMotion(val from: Square, val to: Square, val piece: Piece)
data class MoveFrame(val pieces: Map<Square, Piece>, val motions: List<PieceMotion>)
data class BoardMotion(val id: Long, val frames: List<MoveFrame>)

fun moveFrames(previous: List<String>, next: List<String>): List<MoveFrame> {
    val reverse = previous.size > next.size
    require(if (reverse) previous.take(next.size) == next
        else next.size == previous.size + 1 && next.dropLast(1) == previous) {
        "Animation requires a played move or an undo of the current history."
    }
    val history = if (reverse) previous else next
    val indices = if (reverse) previous.lastIndex downTo next.size else previous.size..previous.size
    return indices.map { index ->
        val before = replay(history.take(index))
        val move = Move(history[index], before.sideToMove)
        val originalPiece = before.getPiece(move.from)
        val motions = mutableListOf(PieceMotion(move.from, move.to, originalPiece))
        if (originalPiece.pieceType == PieceType.KING && kotlin.math.abs(move.to.ordinal - move.from.ordinal) == 2) {
            val kingSide = move.to.ordinal > move.from.ordinal
            val rank = move.from.ordinal / 8 * 8
            val rookFrom = Square.squareAt(rank + if (kingSide) 7 else 0)
            val rookTo = Square.squareAt(rank + if (kingSide) 5 else 3)
            motions += PieceMotion(rookFrom, rookTo, before.getPiece(rookFrom))
        }
        val after = if (reverse) before else replay(history.take(index + 1))
        val pieces = (0..63).associate { square ->
            Square.squareAt(square).let { it to after.getPiece(it) }
        }
        MoveFrame(pieces, if (reverse) motions.map { motion ->
            PieceMotion(motion.to, motion.from,
                if (motion.from == move.from && move.promotion != Piece.NONE) move.promotion else motion.piece)
        } else motions)
    }
}
