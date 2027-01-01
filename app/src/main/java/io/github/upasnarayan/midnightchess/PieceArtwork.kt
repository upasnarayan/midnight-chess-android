package io.github.upasnarayan.midnightchess

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import com.github.bhlangonijr.chesslib.Piece
import com.github.bhlangonijr.chesslib.PieceType
import com.github.bhlangonijr.chesslib.Side

internal class PieceArtwork(typeface: Typeface) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.typeface = typeface
        textSize = 64f
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val glyphs = mapOf(
        PieceType.KING to "\u265a", PieceType.QUEEN to "\u265b",
        PieceType.ROOK to "\u265c", PieceType.BISHOP to "\u265d",
        PieceType.KNIGHT to "\u265e", PieceType.PAWN to "\u265f"
    )
    private val bounds = glyphs.mapValues { (_, glyph) ->
        check(paint.hasGlyph(glyph)) { "Bundled chess font is missing $glyph" }
        Rect().also { paint.getTextBounds(glyph, 0, glyph.length, it) }
    }
    private val maximumWidth = bounds.values.maxOf { it.width() }.toFloat()
    private val maximumHeight = bounds.values.maxOf { it.height() }.toFloat()

    @Synchronized
    fun draw(canvas: Canvas, piece: Piece, width: Float, height: Float) {
        if (piece == Piece.NONE || width <= 0f || height <= 0f) return
        val glyph = checkNotNull(glyphs[piece.pieceType])
        val box = checkNotNull(bounds[piece.pieceType])
        val side = minOf(width, height)
        // Leave a pixel margin for small-size font hinting and antialiased outlines.
        val margin = minOf(2f, side * .12f)
        val scale = minOf((side * .76f - margin) / maximumWidth, (side * .78f - margin) / maximumHeight)
        paint.textSize = 64f * scale
        paint.strokeWidth = side * .035f
        val x = width / 2 - (box.left + box.right) * scale / 2
        val y = (height - side) / 2 + side * .46f - (box.top + box.bottom) * scale / 2
        val white = piece.pieceSide == Side.WHITE
        paint.style = Paint.Style.STROKE
        paint.color = if (white) 0xff26312d.toInt() else 0xffd3ddc9.toInt()
        canvas.drawText(glyph, x, y, paint)
        paint.style = Paint.Style.FILL
        paint.color = if (white) 0xfff5f0df.toInt() else 0xff26312d.toInt()
        canvas.drawText(glyph, x, y, paint)
    }

    companion object {
        private var shared: PieceArtwork? = null

        @Synchronized
        fun get(context: Context): PieceArtwork = shared
            ?: PieceArtwork(context.applicationContext.resources.getFont(R.font.chess_symbols)).also { shared = it }
    }
}
