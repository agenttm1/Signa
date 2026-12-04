package com.tmmedia.watermark.processing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.exifinterface.media.ExifInterface
import com.tmmedia.watermark.model.ColorMode
import com.tmmedia.watermark.model.PhotoOverride
import com.tmmedia.watermark.model.WatermarkPosition
import com.tmmedia.watermark.model.WatermarkSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class WatermarkRendererTest {

    private fun solid(w: Int, h: Int, color: Int) =
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    /** Jednobojni par watermarka 100x50 (omjer 0.5). */
    private fun solidAssets() = WatermarkAssets(solid(100, 50, Color.WHITE), solid(100, 50, Color.BLACK))

    // Slika 200x100, watermark 20 % = 40x20, margina 5 % = 10 -> dolje desno (150, 70, 40, 20).
    private val baseSettings = WatermarkSettings(
        position = WatermarkPosition.BOTTOM_RIGHT,
        sizePercent = 20f,
        marginPercent = 5f,
        opacityPercent = 100f,
        colorMode = ColorMode.AUTO,
        luminanceThresholdPercent = 50f,
    )

    private fun assertRgb(expected: Int, actual: Int, tolerance: Int = 2, msg: String = "") {
        val ok = listOf(16, 8, 0).all { shift ->
            kotlin.math.abs(((expected shr shift) and 0xFF) - ((actual shr shift) and 0xFF)) <= tolerance
        }
        assertTrue("$msg očekivano ${Integer.toHexString(expected)}, dobiveno ${Integer.toHexString(actual)}", ok)
    }

    @Test
    fun dark_image_gets_white_watermark_only_inside_rect() {
        val img = solid(200, 100, Color.BLACK)
        val variant = WatermarkRenderer.draw(img, ExifInterface.ORIENTATION_NORMAL, baseSettings, null, solidAssets())

        assertEquals(WatermarkVariant.WHITE, variant)
        // Unutrašnjost pravokutnika je bijela.
        assertRgb(Color.WHITE, img.getPixel(170, 80))
        assertRgb(Color.WHITE, img.getPixel(151, 71))
        // Izvan pravokutnika ništa se ne mijenja.
        for ((x, y) in listOf(0 to 0, 10 to 10, 148 to 80, 170 to 68, 192 to 80, 170 to 92, 199 to 99)) {
            assertEquals("($x,$y)", Color.BLACK, img.getPixel(x, y))
        }
    }

    @Test
    fun light_image_gets_black_watermark() {
        val img = solid(200, 100, Color.WHITE)
        val variant = WatermarkRenderer.draw(img, ExifInterface.ORIENTATION_NORMAL, baseSettings, null, solidAssets())
        assertEquals(WatermarkVariant.BLACK, variant)
        assertRgb(Color.BLACK, img.getPixel(170, 80))
        assertEquals(Color.WHITE, img.getPixel(10, 10))
    }

    @Test
    fun contrast_uses_only_the_area_under_the_watermark() {
        // Uglavnom bijela slika, ali tamna točno ispod watermarka -> bijeli watermark.
        val img = solid(200, 100, Color.WHITE)
        Canvas(img).drawRect(150f, 70f, 190f, 90f, Paint().apply { color = Color.BLACK })
        val variant = WatermarkRenderer.draw(img, ExifInterface.ORIENTATION_NORMAL, baseSettings, null, solidAssets())
        assertEquals(WatermarkVariant.WHITE, variant)
    }

    @Test
    fun opacity_blends_with_background() {
        val img = solid(200, 100, Color.BLACK)
        WatermarkRenderer.draw(img, 1, baseSettings.copy(opacityPercent = 50f), null, solidAssets())
        val gray = Color.red(img.getPixel(170, 80))
        assertTrue("dobiveno $gray", gray in 120..135)
    }

    @Test
    fun disabled_override_draws_nothing() {
        val img = solid(200, 100, Color.BLACK)
        val variant = WatermarkRenderer.draw(img, 1, baseSettings, PhotoOverride(enabled = false), solidAssets())
        assertNull(variant)
        assertEquals(Color.BLACK, img.getPixel(170, 80))
    }

    @Test
    fun outline_draws_opposite_color_around_watermark() {
        // Široka slika da polumjer obruba bude nekoliko piksela: 2500 * 0.12 % = 3 px.
        val img = solid(2500, 1000, Color.GRAY)
        val settings = baseSettings.copy(
            colorMode = ColorMode.WHITE, outlineEnabled = true, position = WatermarkPosition.TOP_LEFT,
            sizePercent = 20f, marginPercent = 4f,
        )
        // Watermark: (100, 100, 500, 250).
        WatermarkRenderer.draw(img, 1, settings, null, solidAssets())
        assertRgb(Color.WHITE, img.getPixel(300, 200), msg = "unutrašnjost")
        assertRgb(Color.BLACK, img.getPixel(98, 200), msg = "obrub lijevo")
        assertRgb(Color.BLACK, img.getPixel(300, 352), msg = "obrub dolje")
        assertEquals(Color.GRAY, img.getPixel(90, 200))
    }

    /**
     * Watermark kojem je samo lijeva polovica neprozirna – po tome provjeravamo da je
     * nakon primjene EXIF orijentacije uspravan (nije zrcaljen ni rotiran).
     */
    private fun leftHalfAssets(): WatermarkAssets {
        fun make(color: Int) = Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.TRANSPARENT)
            Canvas(this).drawRect(0f, 0f, 20f, 20f, Paint().apply { this.color = color })
        }
        return WatermarkAssets(make(Color.WHITE), make(Color.BLACK))
    }

    @Test
    fun watermark_is_upright_and_in_correct_corner_for_all_8_orientations() {
        // Sirova slika 120x80; watermark 50 % orijentirane širine, gore lijevo, bez margine.
        val settings = baseSettings.copy(
            position = WatermarkPosition.TOP_LEFT, sizePercent = 50f, marginPercent = 0f,
        )
        for (orientation in 1..8) {
            val raw = solid(120, 80, Color.BLACK)
            val variant = WatermarkRenderer.draw(raw, orientation, settings, null, leftHalfAssets())
            assertEquals(WatermarkVariant.WHITE, variant)

            // Simuliramo preglednik: primijeni EXIF orijentaciju.
            val shown = ImageProcessor.toUprightScaled(raw, orientation, Int.MAX_VALUE)
            val ow = shown.width
            val wmW = ow / 2
            val wmH = wmW / 2
            val msg = "orijentacija $orientation"
            // Lijeva (neprozirna) četvrtina watermarka je bijela, desna polovica ostaje crna.
            assertRgb(Color.WHITE, shown.getPixel(wmW / 4, wmH / 2), msg = "$msg lijevo")
            assertRgb(Color.BLACK, shown.getPixel(wmW * 3 / 4, wmH / 2), msg = "$msg desno")
            // Ostatak slike netaknut.
            assertRgb(Color.BLACK, shown.getPixel(ow - 2, shown.height - 2), msg = "$msg ostatak")
            assertRgb(Color.BLACK, shown.getPixel(wmW / 4, wmH + 3), msg = "$msg ispod")
            raw.recycle()
            shown.recycle()
        }
    }

    @Test
    fun luminance_is_measured_on_mapped_raw_region() {
        // ROTATE_90: gornji lijevi kut prikaza je donji lijevi kut sirove slike.
        // Sirova slika je crna, osim bijelog donjeg lijevog dijela -> mora se odabrati CRNI watermark.
        val raw = solid(120, 80, Color.BLACK)
        Canvas(raw).drawRect(0f, 40f, 60f, 80f, Paint().apply { color = Color.WHITE })
        val settings = baseSettings.copy(position = WatermarkPosition.TOP_LEFT, sizePercent = 50f, marginPercent = 0f)
        val variant = WatermarkRenderer.draw(raw, ExifInterface.ORIENTATION_ROTATE_90, settings, null, solidAssets())
        assertEquals(WatermarkVariant.BLACK, variant)
        // Gornji lijevi sirovi kut (orijentirano: gore desno) ostaje crn i netaknut.
        assertEquals(Color.BLACK, raw.getPixel(5, 5))
    }

    @Test
    fun big_watermark_asset_is_downscaled_cleanly() {
        val bigAssets = WatermarkAssets(solid(4000, 2000, Color.WHITE), solid(4000, 2000, Color.BLACK))
        val img = solid(200, 100, Color.BLACK)
        WatermarkRenderer.draw(img, 1, baseSettings, null, bigAssets)
        assertRgb(Color.WHITE, img.getPixel(170, 80))
        // Originalne bitmape iz assets ne smiju biti oslobođene.
        assertTrue(!bigAssets.white.isRecycled && !bigAssets.black.isRecycled)
    }
}
