package io.github.upasnarayan.midnightchess

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.github.bhlangonijr.chesslib.Piece
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PieceArtworkTest {
    @Test fun transparentSamplesReduceAlphaWithoutDarkeningColor() {
        val samples = IntArray(16) { if (it < 4) 0xfff5f0df.toInt() else Color.TRANSPARENT }
        assertEquals(Color.argb(64, 0xf5, 0xf0, 0xdf), averageArgb(samples))
        // Hidden RGB in a fully transparent sample must not tint the result.
        assertEquals(Color.argb(128, 200, 100, 50),
            averageArgb(intArrayOf(Color.argb(255, 200, 100, 50), Color.argb(0, 0, 0, 255))))
    }

    @Test fun colorsAreWeightedByAlphaAndInvisibleResultsAreCleared() {
        assertEquals(Color.argb(192, 133, 167, 183),
            averageArgb(intArrayOf(Color.argb(128, 200, 100, 50), Color.argb(255, 100, 200, 250))))
        val faint = IntArray(16).also { it[0] = Color.argb(7, 255, 255, 255) }
        assertEquals(0, averageArgb(faint))
    }

    @Test fun everyPieceHasExplicitSideColorsAndMatchingSilhouettesAtBoardAndIconSizes() {
        val pairs = listOf(Piece.WHITE_PAWN to Piece.BLACK_PAWN, Piece.WHITE_ROOK to Piece.BLACK_ROOK,
            Piece.WHITE_KNIGHT to Piece.BLACK_KNIGHT, Piece.WHITE_BISHOP to Piece.BLACK_BISHOP,
            Piece.WHITE_QUEEN to Piece.BLACK_QUEEN, Piece.WHITE_KING to Piece.BLACK_KING)
        for (size in listOf(18, 40, 88, 128, 129)) for ((white, black) in pairs) {
            fun render(piece: Piece) = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also {
                drawPieceArtwork(Canvas(it), piece, size.toFloat(), size.toFloat())
            }
            val light = render(white)
            val dark = render(black)
            try {
                var whiteFill = 0
                var blackFill = 0
                for (y in 0 until size) for (x in 0 until size) {
                    val a = light.getPixel(x, y)
                    val b = dark.getPixel(x, y)
                    assertEquals("$white/$black silhouette at $size", a ushr 24, b ushr 24)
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
    }
}
