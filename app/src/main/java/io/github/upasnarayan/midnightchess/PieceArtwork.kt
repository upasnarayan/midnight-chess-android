package io.github.upasnarayan.midnightchess

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.core.graphics.PathParser
import com.github.bhlangonijr.chesslib.Piece
import com.github.bhlangonijr.chesslib.PieceType
import com.github.bhlangonijr.chesslib.Side

private data class PieceShape(val path: Path, val filled: Boolean = true)

private fun shape(data: String, filled: Boolean = true) =
    PieceShape(checkNotNull(PathParser.createPathFromPathData(data)), filled)

private fun circle(x: Float, y: Float, radius: Float) =
    PieceShape(Path().apply { addCircle(x, y, radius, Path.Direction.CW) })

// Project-authored geometry shared with the web app, independent of device fonts.
private val artwork = mapOf(
    PieceType.PAWN to listOf(circle(32f, 18f, 8f),
        shape("M25 29h14l-3 7 6 13H22l6-13z"), shape("M20 50h24v6H20z")),
    PieceType.ROOK to listOf(shape("M19 11h7v8h6v-8h6v8h7v-8h4v17l-7 5 2 17H20l2-17-7-5V11z"),
        shape("M18 50h28v6H18zM23 32h18")),
    PieceType.KNIGHT to listOf(shape("m22 13 3-7 9 9 9 4 5 11-2 20H20l2-11 13-9-11 3-9-5 5-10z"),
        shape("m22 13 10 5-9 12M35 30l-1 13M18 50h30v6H18z")),
    PieceType.BISHOP to listOf(shape("M32 9c-15 12-14 21-4 26l-6 14h20l-6-14c10-5 11-14-4-26z"),
        shape("m36 17-8 12M24 37h16M18 50h28v6H18z"), circle(32f, 8f, 3f)),
    PieceType.QUEEN to listOf(shape("m17 23 7 6 8-12 8 12 7-6-7 23H24z"),
        shape("M23 43h18l3 7H20zM18 50h28v6H18z"),
        circle(15f, 19f, 4f), circle(32f, 12f, 4f), circle(49f, 19f, 4f)),
    PieceType.KING to listOf(shape("M32 7v14M26 12h12", filled = false),
        shape("M32 26c-10-13-24 0-13 12l5 9h16l5-9c11-12-3-25-13-12z"),
        shape("M32 25v15M24 44h16l4 6H20zM18 50h28v6H18z"))
)

internal fun drawPieceArtwork(canvas: Canvas, piece: Piece, width: Float, height: Float) {
    if (piece == Piece.NONE || width <= 0f || height <= 0f) return
    val shapes = checkNotNull(artwork[piece.pieceType])
    val white = piece.pieceSide == Side.WHITE
    val fill = if (white) 0xfff5f0df.toInt() else 0xff26312d.toInt()
    val outline = if (white) 0xff4e5947.toInt() else 0xffb0bba3.toInt()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 1.8f
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    val side = minOf(width, height)
    val saved = canvas.save()
    try {
        canvas.translate((width - side) / 2, (height - side) / 2)
        canvas.scale(side / 64f, side / 64f)
        for (shape in shapes) {
            if (shape.filled) {
                paint.style = Paint.Style.FILL
                paint.color = fill
                canvas.drawPath(shape.path, paint)
            }
            paint.style = Paint.Style.STROKE
            paint.color = outline
            canvas.drawPath(shape.path, paint)
        }
        if (piece.pieceType == PieceType.KNIGHT) {
            paint.style = Paint.Style.FILL
            paint.color = outline
            canvas.drawCircle(30f, 23f, 1.5f, paint)
        }
    } finally { canvas.restoreToCount(saved) }
}
