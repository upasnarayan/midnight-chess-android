package io.github.upasnarayan.midnightchess

import android.graphics.Bitmap
import android.graphics.Canvas
import com.github.bhlangonijr.chesslib.Piece
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PieceArtworkTest {
    @Test fun everyPieceHasExplicitSideColorsAndMatchingSilhouettesAtBoardAndIconSizes() {
        val pairs = listOf(Piece.WHITE_PAWN to Piece.BLACK_PAWN, Piece.WHITE_ROOK to Piece.BLACK_ROOK,
            Piece.WHITE_KNIGHT to Piece.BLACK_KNIGHT, Piece.WHITE_BISHOP to Piece.BLACK_BISHOP,
            Piece.WHITE_QUEEN to Piece.BLACK_QUEEN, Piece.WHITE_KING to Piece.BLACK_KING)
        for (size in listOf(18, 40, 88)) for ((white, black) in pairs) {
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
                    if (a == 0xfff5f0df.toInt()) whiteFill++
                    if (b == 0xff26312d.toInt()) blackFill++
                }
                assertTrue("$white must retain a visible light fill at $size", whiteFill > size * size / 20)
                assertTrue("$black must retain a visible dark fill at $size", blackFill > size * size / 20)
            } finally { light.recycle(); dark.recycle() }
        }
    }
}
