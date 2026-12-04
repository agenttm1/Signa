package com.tmmedia.watermark.processing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.tmmedia.watermark.model.ColorMode
import com.tmmedia.watermark.model.WatermarkSettings
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class LuminanceAnalyzerTest {

    /** Crna slika 400x400 s bijelim kvadratom u gornjem lijevom kutu (0..100). */
    private fun blackWithWhiteSquare(): Bitmap {
        val bmp = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.BLACK)
        Canvas(bmp).drawRect(0f, 0f, 100f, 100f, Paint().apply { color = Color.WHITE })
        return bmp
    }

    @Test
    fun only_the_given_region_is_measured() {
        val bmp = blackWithWhiteSquare()
        assertEquals(1f, LuminanceAnalyzer.averageLuminance(bmp, PxRect(0, 0, 100, 100)), 1e-4f)
        assertEquals(0f, LuminanceAnalyzer.averageLuminance(bmp, PxRect(200, 200, 150, 150)), 1e-4f)
        // Pola bijelo, pola crno.
        assertEquals(0.5f, LuminanceAnalyzer.averageLuminance(bmp, PxRect(50, 0, 100, 100)), 0.02f)
    }

    @Test
    fun large_region_with_stride_is_still_accurate() {
        val bmp = Bitmap.createBitmap(2000, 1200, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.BLACK)
        // Desna polovica bijela; uzorkovanje s korakom mora dati ~0.5.
        Canvas(bmp).drawRect(1000f, 0f, 2000f, 1200f, Paint().apply { color = Color.WHITE })
        assertEquals(0.5f, LuminanceAnalyzer.averageLuminance(bmp, PxRect(0, 0, 2000, 1200)), 0.01f)
    }

    @Test
    fun uses_rec709_luma_on_encoded_values() {
        val bmp = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.rgb(128, 128, 128))
        assertEquals(128f / 255f, LuminanceAnalyzer.averageLuminance(bmp, PxRect(0, 0, 10, 10)), 1e-3f)
        bmp.eraseColor(Color.GREEN)
        assertEquals(0.7152f, LuminanceAnalyzer.averageLuminance(bmp, PxRect(0, 0, 10, 10)), 1e-3f)
    }

    @Test
    fun rect_outside_bitmap_is_clipped() {
        val bmp = blackWithWhiteSquare()
        assertEquals(1f, LuminanceAnalyzer.averageLuminance(bmp, PxRect(-50, -50, 150, 150)), 1e-4f)
    }

    @Test
    fun choose_variant_auto_threshold() {
        val s = WatermarkSettings(colorMode = ColorMode.AUTO, luminanceThresholdPercent = 50f)
        assertEquals(WatermarkVariant.WHITE, LuminanceAnalyzer.chooseVariant(0f, s))
        assertEquals(WatermarkVariant.WHITE, LuminanceAnalyzer.chooseVariant(0.499f, s))
        assertEquals(WatermarkVariant.BLACK, LuminanceAnalyzer.chooseVariant(0.5f, s))
        assertEquals(WatermarkVariant.BLACK, LuminanceAnalyzer.chooseVariant(1f, s))

        val low = s.copy(luminanceThresholdPercent = 20f)
        assertEquals(WatermarkVariant.BLACK, LuminanceAnalyzer.chooseVariant(0.3f, low))
        assertEquals(WatermarkVariant.WHITE, LuminanceAnalyzer.chooseVariant(0.1f, low))
    }

    @Test
    fun choose_variant_forced_modes() {
        val white = WatermarkSettings(colorMode = ColorMode.WHITE)
        val black = WatermarkSettings(colorMode = ColorMode.BLACK)
        assertEquals(WatermarkVariant.WHITE, LuminanceAnalyzer.chooseVariant(1f, white))
        assertEquals(WatermarkVariant.BLACK, LuminanceAnalyzer.chooseVariant(0f, black))
    }
}
