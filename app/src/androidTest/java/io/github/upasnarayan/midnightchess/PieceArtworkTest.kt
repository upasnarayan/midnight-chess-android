package io.github.upasnarayan.midnightchess

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.SystemClock
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.github.bhlangonijr.chesslib.Piece
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PieceArtworkTest {
    @Test fun everyPieceHasExplicitSideColorsAndMatchingSilhouettesAtBoardAndIconSizes() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val artwork = PieceArtwork.get(context)
        val pairs = listOf(Piece.WHITE_PAWN to Piece.BLACK_PAWN, Piece.WHITE_ROOK to Piece.BLACK_ROOK,
            Piece.WHITE_KNIGHT to Piece.BLACK_KNIGHT, Piece.WHITE_BISHOP to Piece.BLACK_BISHOP,
            Piece.WHITE_QUEEN to Piece.BLACK_QUEEN, Piece.WHITE_KING to Piece.BLACK_KING)
        for (size in listOf(18, 40, 88, 128, 129)) for ((white, black) in pairs) {
            fun render(piece: Piece) = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also {
                artwork.draw(Canvas(it), piece, size.toFloat(), size.toFloat())
            }
            val light = render(white)
            val dark = render(black)
            try {
                var whiteFill = 0
                var blackFill = 0
                for (y in 0 until size) for (x in 0 until size) {
                    val a = light.getPixel(x, y)
                    val b = dark.getPixel(x, y)
                    // Text antialiasing adjusts edge alpha for ink luminance; glyph coverage stays the same.
                    assertEquals("$white/$black silhouette at $size", Color.alpha(a) > 0, Color.alpha(b) > 0)
                    val coordinateGutter = y >= size * 9 / 10 || (y >= size * 2 / 3 && x >= size * 7 / 8)
                    if (coordinateGutter)
                        assertEquals("$white must leave board coordinates clear at $size ($x, $y)", 0, Color.alpha(a))
                    fun matches(actual: Int, expected: Int) = Color.alpha(actual) >= 240 &&
                        kotlin.math.abs(Color.red(actual) - Color.red(expected)) <= 8 &&
                        kotlin.math.abs(Color.green(actual) - Color.green(expected)) <= 8 &&
                        kotlin.math.abs(Color.blue(actual) - Color.blue(expected)) <= 8
                    if (matches(a, 0xfff5f0df.toInt())) whiteFill++
                    if (matches(b, 0xff26312d.toInt())) blackFill++
                }
                assertTrue("$white must retain a visible light fill at $size: $whiteFill pixels", whiteFill > size * size / 100)
                assertTrue("$black must retain a visible dark fill at $size: $blackFill pixels", blackFill > size * size / 100)
            } finally { light.recycle(); dark.recycle() }
        }
        val benchmark = Bitmap.createBitmap(80, 80, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(benchmark)
            val original = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.DEFAULT
                textSize = 80f * .92f
                strokeWidth = 80f * .035f
                textAlign = Paint.Align.CENTER
            }
            val glyph = "\u265e"
            val baseline = 40f - (original.ascent() + original.descent()) / 2
            fun originalDraw() {
                original.style = Paint.Style.STROKE
                original.color = 0xff26312d.toInt()
                canvas.drawText(glyph, 40f, baseline, original)
                original.style = Paint.Style.FILL
                original.color = 0xfff5f0df.toInt()
                canvas.drawText(glyph, 40f, baseline, original)
            }
            repeat(500) {
                originalDraw()
                artwork.draw(canvas, Piece.WHITE_KNIGHT, 80f, 80f)
            }
            val startOriginal = SystemClock.elapsedRealtimeNanos()
            repeat(4000) { originalDraw() }
            val originalNs = SystemClock.elapsedRealtimeNanos() - startOriginal
            val startBundled = SystemClock.elapsedRealtimeNanos()
            repeat(4000) { artwork.draw(canvas, Piece.WHITE_KNIGHT, 80f, 80f) }
            val bundledNs = SystemClock.elapsedRealtimeNanos() - startBundled
            Log.i("MidnightChessTest", "Warm software-Canvas draw comparison, 4000 knights: " +
                "original=${originalNs / 1000000.0}ms, bundled=${bundledNs / 1000000.0}ms. " +
                "Diagnostic only; not a physical-device frame-time benchmark.")
        } finally { benchmark.recycle() }
    }
}
