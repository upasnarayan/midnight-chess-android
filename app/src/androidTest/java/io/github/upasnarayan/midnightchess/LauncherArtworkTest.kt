package io.github.upasnarayan.midnightchess

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherArtworkTest {
    @Test fun launcherBrandingDrawsAtSmallAndStoreSizes() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val icon = context.packageManager.getApplicationIcon(context.applicationInfo)
        for (size in listOf(48, 108, 512)) {
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            try {
                icon.setBounds(0, 0, size, size)
                icon.draw(Canvas(bitmap))
                assertEquals(0xff1d221a.toInt(), bitmap.getPixel(0, 0))
                val pixels = IntArray(size * size)
                bitmap.getPixels(pixels, 0, size, 0, 0, size, size)
                assertTrue(pixels.any { it == 0xffc5e99a.toInt() })
                assertTrue(pixels.any { it == 0xff26312d.toInt() })
                assertTrue(pixels.any { it == 0xffedf0e9.toInt() })
                val file = File("/sdcard/Download/midnight-startup-validation/launcher-branding-$size.png")
                check(file.parentFile!!.isDirectory || file.parentFile!!.mkdirs())
                file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            } finally { bitmap.recycle() }
        }
    }
}
