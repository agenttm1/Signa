package com.tmmedia.watermark.processing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import com.tmmedia.watermark.model.ColorMode
import com.tmmedia.watermark.model.WatermarkPosition
import com.tmmedia.watermark.model.WatermarkSettings
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ImageProcessorTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun solid(w: Int, h: Int, color: Int) =
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    private fun solidAssets() = WatermarkAssets(solid(100, 50, Color.WHITE), solid(100, 50, Color.BLACK))

    @Test
    fun in_sample_size_keeps_longest_side_at_least_max() {
        assertEquals(1, ImageProcessor.computeInSampleSize(1000, 800, 1600))
        assertEquals(1, ImageProcessor.computeInSampleSize(3000, 2000, 1600))
        assertEquals(2, ImageProcessor.computeInSampleSize(3200, 2000, 1600))
        assertEquals(4, ImageProcessor.computeInSampleSize(8192, 5464, 1600))
        assertEquals(4, ImageProcessor.computeInSampleSize(5464, 8192, 1600))
    }

    @Test
    fun output_file_name() {
        assertEquals("IMG_1234_TM.jpg", OutputNaming.outputFileName("IMG_1234.JPG", "jpg"))
        assertEquals("DSC.0001_TM.png", OutputNaming.outputFileName("DSC.0001.NEF", "png"))
        assertEquals("bez_ekstenzije_TM.jpg", OutputNaming.outputFileName("bez_ekstenzije", "jpg"))
        assertEquals("a_b_TM.jpg", OutputNaming.outputFileName("a/b.jpg", "jpg"))
        val fallback = OutputNaming.outputFileName(null, "jpg", nowMillis = 0L)
        assertTrue(fallback, fallback.matches(Regex("""IMG_\d{8}_\d{6}_TM\.jpg""")))
        assertTrue(OutputNaming.outputFileName("   ", "jpg").startsWith("IMG_"))
    }

    /**
     * Sirovi JPEG 400x200 s EXIF ROTATE_90: prikazuje se kao portret 200x400.
     * Gornja polovica SIROVE slike je bijela, donja crna.
     */
    private fun rotatedSourceJpeg(): File {
        val file = tmp.newFile("rotated.jpg")
        val bmp = solid(400, 200, Color.BLACK)
        Canvas(bmp).drawRect(0f, 0f, 400f, 100f, Paint().apply { color = Color.WHITE })
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        ExifInterface(file).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }
        return file
    }

    @Test
    fun preview_is_upright_downscaled_and_watermarked() = runTest {
        val src = Uri.fromFile(rotatedSourceJpeg())
        val settings = WatermarkSettings(
            position = WatermarkPosition.BOTTOM_LEFT, sizePercent = 40f, marginPercent = 0f,
            opacityPercent = 100f, colorMode = ColorMode.AUTO,
        )
        val preview = ImageProcessor.renderPreview(context, src, settings, null, solidAssets(), maxDimension = 100)

        // Prikaz je portret 200x400 smanjen na najdulju stranicu 100 -> 50x100.
        assertEquals(50, preview.width)
        assertEquals(100, preview.height)
        assertTrue(preview.isMutable)

        // ROTATE_90: gornja (bijela) polovica sirove slike je DESNA polovica prikaza.
        assertTrue(Color.red(preview.getPixel(45, 10)) > 200)
        assertTrue(Color.red(preview.getPixel(45, 90)) > 200)

        // Watermark 20x10 dolje lijevo leži na crnoj podlozi -> bijeli watermark.
        assertTrue(Color.red(preview.getPixel(10, 95)) > 200)
        // Iznad watermarka lijeva strana ostaje crna.
        assertTrue(Color.red(preview.getPixel(10, 50)) < 50)
        preview.recycle()
    }

    @Test
    fun preview_matches_full_render_geometry() = runTest {
        // Isti postoci -> isti relativni položaj u pregledu i u punoj obradi.
        val src = Uri.fromFile(rotatedSourceJpeg())
        val settings = WatermarkSettings(
            position = WatermarkPosition.TOP_RIGHT, sizePercent = 50f, marginPercent = 0f,
            opacityPercent = 100f, colorMode = ColorMode.BLACK,
        )
        val small = ImageProcessor.renderPreview(context, src, settings, null, solidAssets(), maxDimension = 100)
        val full = ImageProcessor.renderPreview(context, src, settings, null, solidAssets(), maxDimension = 400)
        val rSmall = WatermarkGeometry.computeRect(small.width, small.height, 0.5f, settings, null)
        val rFull = WatermarkGeometry.computeRect(full.width, full.height, 0.5f, settings, null)
        assertEquals(rSmall.left * 4, rFull.left)
        assertEquals(rSmall.width * 4, rFull.width)
        // Crni watermark gore desno (na bijeloj podlozi).
        assertTrue(Color.red(small.getPixel(40, 5)) < 50)
        assertTrue(Color.red(full.getPixel(160, 20)) < 50)
    }

    @Test
    fun custom_watermark_is_tinted_preserving_alpha() {
        val file = tmp.newFile("logo.png")
        val logo = Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.TRANSPARENT)
            Canvas(this).drawRect(0f, 0f, 20f, 20f, Paint().apply { color = Color.argb(128, 255, 0, 0) })
        }
        file.outputStream().use { logo.compress(Bitmap.CompressFormat.PNG, 100, it) }

        val assets = WatermarkAssets.load(context, file.absolutePath)
        assertEquals(0.5f, assets.aspect, 1e-6f)
        val w = assets.white.getPixel(5, 5)
        val b = assets.black.getPixel(5, 5)
        assertEquals(128f, Color.alpha(w).toFloat(), 2f)
        assertEquals(255, Color.red(w)); assertEquals(255, Color.green(w)); assertEquals(255, Color.blue(w))
        assertEquals(128f, Color.alpha(b).toFloat(), 2f)
        assertEquals(0, Color.red(b)); assertEquals(0, Color.green(b))
        // Prozirni dio ostaje proziran.
        assertEquals(0, Color.alpha(assets.white.getPixel(30, 5)))
        assertEquals(0, Color.alpha(assets.black.getPixel(30, 5)))
        assets.recycle()
        assertTrue(assets.white.isRecycled)
    }

    @Test
    fun full_resolution_decode_is_not_downscaled() {
        // Provjera da renderiranje na punu bitmapu čuva rezoluciju (bez skaliranja).
        val file = rotatedSourceJpeg()
        val opts = BitmapFactory.Options().apply { inMutable = true }
        val bmp = BitmapFactory.decodeFile(file.path, opts)
        WatermarkRenderer.draw(bmp, ExifInterface.ORIENTATION_ROTATE_90, WatermarkSettings(), null, solidAssets())
        assertEquals(400, bmp.width)
        assertEquals(200, bmp.height)
    }
}
