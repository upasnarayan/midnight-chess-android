package io.github.upasnarayan.midnightchess

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.LruCache
import androidx.core.graphics.PathParser
import com.github.bhlangonijr.chesslib.Piece
import com.github.bhlangonijr.chesslib.PieceType
import com.github.bhlangonijr.chesslib.Side
import kotlin.math.ceil

private enum class Layer { BODY, DETAIL, DOT }

private data class PieceShape(val path: Path, val layer: Layer, val strokeWidth: Float)

// Shapes are authored on a 100-unit grid and mapped to the 64-unit drawing space.
private const val GRID_SCALE = 0.64f

private fun pieceShape(path: Path, layer: Layer = Layer.BODY, strokeWidth: Float = 3.5f): PieceShape {
    path.transform(Matrix().apply { setScale(GRID_SCALE, GRID_SCALE) })
    return PieceShape(path, layer, strokeWidth * GRID_SCALE)
}

private fun parse(data: String) = checkNotNull(PathParser.createPathFromPathData(data))

private fun body(data: String) = pieceShape(parse(data))

private fun detail(data: String) = pieceShape(parse(data), Layer.DETAIL, 3.2f)

private fun circle(x: Float, y: Float, radius: Float, layer: Layer = Layer.BODY) =
    pieceShape(Path().apply { addCircle(x, y, radius, Path.Direction.CW) }, layer)

private fun roundRect(x: Float, y: Float, width: Float, height: Float, radius: Float) =
    pieceShape(Path().apply {
        addRoundRect(x, y, x + width, y + height, radius, radius, Path.Direction.CW)
    })

// A single slim plinth stays above and inside the board's coordinate labels.
private val base = roundRect(22f, 74f, 56f, 10f, 4.5f)

// Original Staunton-inspired Android artwork, independent of device fonts.
private val artwork = mapOf(
    PieceType.PAWN to listOf(
        body("M41 47C41 59 36 67 29 75H71C64 67 59 59 59 47Z"),
        roundRect(33f, 40f, 34f, 9f, 4.5f),
        circle(50f, 27f, 15f),
        base),
    PieceType.ROOK to listOf(
        body("M24 13H36V22H44V13H56V22H64V13H76V32Q76 37 66 40Q66 61 73 75H27Q34 61 34 40Q24 37 24 32Z"),
        detail("M34 40H66M33 65H67"),
        base),
    PieceType.KNIGHT to listOf(
        body("M31 75C31 64 38 57 47 48C40 52 34 50 30 54C27 62 19 65 14 59C10 54 11 49 15 44" +
            "L31 23Q33 20 37 19L38 6Q47 9 50 17L59 8L61 20C75 25 82 39 80 53C79 63 72 68 72 75Z"),
        detail("M60 28C70 36 71 51 63 65M17 55Q21 55 24 50"),
        circle(37f, 31f, 3.5f, Layer.DOT),
        base),
    PieceType.BISHOP to listOf(
        circle(50f, 9f, 5.5f),
        // The open notch cut into the pointed mitre sets it apart from the pawn.
        body("M50 15C54 18 60 22 64 27L47 44L54 51L71 34Q74 41 74 47C74 56 66 61 60 64" +
            "H40C34 61 26 56 26 47C26 34 40 22 50 15Z"),
        body("M42 69L35 75H65L58 69Z"),
        roundRect(32f, 62f, 36f, 8f, 4f),
        base),
    PieceType.QUEEN to listOf(
        body("M31 75C30 62 23 47 17 31L33 46L32 21Q38 34 43 43L50 15L57 43Q62 34 68 21" +
            "L67 46L83 31C77 47 70 62 69 75Z"),
        circle(15f, 28f, 5.5f), circle(31f, 18f, 5.5f), circle(50f, 11f, 6f),
        circle(69f, 18f, 5.5f), circle(85f, 28f, 5.5f),
        detail("M31 63Q50 57 69 63"),
        base),
    PieceType.KING to listOf(
        body("M44 3.5H56V10H64V21H56V31H44V21H36V10H44Z"),
        body("M50 28C57 28 62 32 61 39C69 30 85 33 85 46C85 56 74 61 69 75H31" +
            "C26 61 15 56 15 46C15 33 31 30 39 39C38 32 43 28 50 28Z"),
        detail("M50 42V58M31 65Q50 60 69 65"),
        base)
)

private const val SUPERSAMPLE = 4
private const val MAX_SUPERSAMPLED_SIZE = 128

// Evicted bitmaps are not recycled: hardware display lists may still reference them.
private val rasterCache = object : LruCache<Pair<Piece, Int>, Bitmap>(4 * 1024 * 1024) {
    override fun sizeOf(key: Pair<Piece, Int>, value: Bitmap) = value.byteCount
}

internal fun drawPieceArtwork(canvas: Canvas, piece: Piece, width: Float, height: Float) {
    if (piece == Piece.NONE || width <= 0f || height <= 0f) return
    val side = minOf(width, height)
    val size = ceil(side).toInt()
    if (size > MAX_SUPERSAMPLED_SIZE) {
        drawPieceVectors(canvas, piece, width, height)
        return
    }
    val key = piece to size
    val bitmap = rasterCache.get(key) ?: supersample(piece, size).also { rasterCache.put(key, it) }
    val left = (width - side) / 2
    val top = (height - side) / 2
    canvas.drawBitmap(bitmap, null, RectF(left, top, left + side, top + side), Paint(Paint.FILTER_BITMAP_FLAG))
}

private fun supersample(piece: Piece, size: Int): Bitmap {
    val largeSize = size * SUPERSAMPLE
    val source = IntArray(largeSize * largeSize)
    val large = Bitmap.createBitmap(largeSize, largeSize, Bitmap.Config.ARGB_8888)
    try {
        drawPieceVectors(Canvas(large), piece, largeSize.toFloat(), largeSize.toFloat())
        large.getPixels(source, 0, largeSize, 0, 0, largeSize, largeSize)
    } finally { large.recycle() }

    val samples = IntArray(SUPERSAMPLE * SUPERSAMPLE)
    val pixels = IntArray(size * size) { index ->
        val x = index % size * SUPERSAMPLE
        val y = index / size * SUPERSAMPLE
        for (row in 0 until SUPERSAMPLE) {
            val start = (y + row) * largeSize + x
            source.copyInto(samples, row * SUPERSAMPLE, start, start + SUPERSAMPLE)
        }
        averageArgb(samples)
    }
    return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
}

// Weighting RGB by alpha keeps transparent samples from darkening the edges.
internal fun averageArgb(samples: IntArray): Int {
    var alpha = 0
    var red = 0
    var green = 0
    var blue = 0
    for (color in samples) {
        val a = color ushr 24
        alpha += a
        red += (color shr 16 and 0xff) * a
        green += (color shr 8 and 0xff) * a
        blue += (color and 0xff) * a
    }
    val averageAlpha = (alpha + samples.size / 2) / samples.size
    if (averageAlpha == 0) return 0
    val half = alpha / 2
    return (averageAlpha shl 24) or ((red + half) / alpha shl 16) or
        ((green + half) / alpha shl 8) or ((blue + half) / alpha)
}

private fun drawPieceVectors(canvas: Canvas, piece: Piece, width: Float, height: Float) {
    val shapes = checkNotNull(artwork[piece.pieceType])
    val white = piece.pieceSide == Side.WHITE
    val fill = if (white) 0xfff5f0df.toInt() else 0xff26312d.toInt()
    val outline = if (white) 0xff26312d.toInt() else 0xffd3ddc9.toInt()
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
            // Stroke first so the fill covers its inner half, leaving a crisp outer contour.
            if (shape.layer != Layer.DOT) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = shape.strokeWidth
                paint.color = outline
                canvas.drawPath(shape.path, paint)
            }
            if (shape.layer != Layer.DETAIL) {
                paint.style = Paint.Style.FILL
                paint.color = if (shape.layer == Layer.DOT) outline else fill
                canvas.drawPath(shape.path, paint)
            }
        }
    } finally { canvas.restoreToCount(saved) }
}
