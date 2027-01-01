package io.github.upasnarayan.midnightchess

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import androidx.core.graphics.PathParser
import com.github.bhlangonijr.chesslib.Piece
import com.github.bhlangonijr.chesslib.PieceType
import com.github.bhlangonijr.chesslib.Side

private enum class Layer { BODY, DETAIL, DOT }

private data class PieceShape(val path: Path, val layer: Layer, val strokeWidth: Float)

// Shapes are authored on a 100-unit grid and mapped to the 64-unit drawing space.
private const val GRID_SCALE = 0.64f

private fun pieceShape(path: Path, layer: Layer = Layer.BODY, strokeWidth: Float = 3.4f): PieceShape {
    path.transform(Matrix().apply { setScale(GRID_SCALE, GRID_SCALE) })
    return PieceShape(path, layer, strokeWidth * GRID_SCALE)
}

private fun parse(data: String) = checkNotNull(PathParser.createPathFromPathData(data))

private fun body(data: String) = pieceShape(parse(data))

private fun detail(data: String, strokeWidth: Float = 3.6f) =
    pieceShape(parse(data), Layer.DETAIL, strokeWidth)

private fun circle(x: Float, y: Float, radius: Float, layer: Layer = Layer.BODY) =
    pieceShape(Path().apply { addCircle(x, y, radius, Path.Direction.CW) }, layer)

private fun roundRect(x: Float, y: Float, width: Float, height: Float, radius: Float) =
    pieceShape(Path().apply {
        addRoundRect(x, y, x + width, y + height, radius, radius, Path.Direction.CW)
    })

private val base = listOf(roundRect(22f, 72f, 56f, 12f, 5f), roundRect(14f, 82f, 72f, 13f, 5.5f))

// Original Staunton-inspired Android artwork, independent of device fonts.
private val artwork = mapOf(
    PieceType.PAWN to listOf(
        body("M39 46C40 60 33 68 24 79H76C67 68 60 60 61 46Z"),
        roundRect(30f, 41f, 40f, 11f, 5.5f),
        circle(50f, 28f, 17f),
        roundRect(18f, 78f, 64f, 17f, 7.5f)),
    PieceType.ROOK to listOf(
        body("M21 13H34V23H43V13H57V23H66V13H79V34Q79 39 69 43Q68 61 76 74H24Q32 61 31 43Q21 39 21 34Z"),
        detail("M31 42H69M30 65H70")) + base,
    PieceType.KNIGHT to listOf(
        body("M28 74C28 63 37 57 47 48C40 52 34 50 30 54C27 62 19 65 13 59C8 54 10 49 14 44" +
            "L31 23Q33 20 37 19L38 6Q47 9 50 17L59 8L61 20C76 25 84 39 82 54C81 63 74 67 74 74Z"),
        detail("M60 28C70 36 72 50 64 64M16 55Q21 55 24 50"),
        circle(37f, 31f, 3.8f, Layer.DOT)) + base,
    PieceType.BISHOP to listOf(
        circle(50f, 11f, 7f),
        body("M50 18C63 25 76 38 76 51C76 61 68 65 63 68Q63 72 69 74H31Q37 72 37 68" +
            "C32 65 24 61 24 51C24 38 37 25 50 18Z"),
        detail("M59 31L45 50", strokeWidth = 5f),
        detail("M35 63Q50 57 65 63")) + base,
    PieceType.QUEEN to listOf(
        body("M28 74C27 62 20 46 14 31L32 47L31 22Q38 35 43 44L50 15L57 44Q62 35 69 22" +
            "L68 47L86 31C80 46 73 62 72 74Z"),
        circle(13f, 28f, 6.5f), circle(31f, 18f, 6.5f), circle(50f, 11f, 7f),
        circle(69f, 18f, 6.5f), circle(87f, 28f, 6.5f),
        detail("M29 63Q50 55 71 63")) + base,
    PieceType.KING to listOf(
        body("M43.5 3H56.5V10H65V22H56.5V34H43.5V22H35V10H43.5Z"),
        body("M50 29C58 29 63 34 62 42C70 32 88 35 88 49C88 60 75 63 71 74H29" +
            "C25 63 12 60 12 49C12 35 30 32 38 42C37 34 42 29 50 29Z"),
        detail("M50 44V61M29 65Q50 59 71 65")) + base
)

internal fun drawPieceArtwork(canvas: Canvas, piece: Piece, width: Float, height: Float) {
    if (piece == Piece.NONE || width <= 0f || height <= 0f) return
    val shapes = checkNotNull(artwork[piece.pieceType])
    val white = piece.pieceSide == Side.WHITE
    val fill = if (white) 0xfff5f0df.toInt() else 0xff26312d.toInt()
    val outline = if (white) 0xff4e5947.toInt() else 0xffb0bba3.toInt()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    val side = minOf(width, height)
    val saved = canvas.save()
    try {
        canvas.translate((width - side) / 2, (height - side) / 2)
        canvas.scale(side / 64f, side / 64f)
        for (shape in shapes) {
            if (shape.layer != Layer.DETAIL) {
                paint.style = Paint.Style.FILL
                paint.color = if (shape.layer == Layer.DOT) outline else fill
                canvas.drawPath(shape.path, paint)
            }
            if (shape.layer != Layer.DOT) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = shape.strokeWidth
                paint.color = outline
                canvas.drawPath(shape.path, paint)
            }
        }
    } finally { canvas.restoreToCount(saved) }
}
