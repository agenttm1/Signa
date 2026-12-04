package com.tmmedia.watermark.processing

import android.graphics.Bitmap
import android.graphics.Color
import androidx.exifinterface.media.ExifInterface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
class ExifCopierTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun writeImage(name: String, format: Bitmap.CompressFormat, w: Int = 64, h: Int = 48): File {
        val file = tmp.newFile(name)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.DKGRAY) }
        file.outputStream().use { bmp.compress(format, 95, it) }
        bmp.recycle()
        return file
    }

    /** Izvorna "fotka s fotoaparata" s tipičnim EXIF podacima i GPS-om. */
    private fun sourceJpeg(): File {
        val file = writeImage("source.jpg", Bitmap.CompressFormat.JPEG)
        ExifInterface(file).apply {
            setAttribute(ExifInterface.TAG_MAKE, "NIKON CORPORATION")
            setAttribute(ExifInterface.TAG_MODEL, "NIKON Z 8")
            setAttribute(ExifInterface.TAG_LENS_MODEL, "NIKKOR Z 24-70mm f/2.8 S")
            setAttribute(ExifInterface.TAG_F_NUMBER, "2.8")
            setAttribute(ExifInterface.TAG_EXPOSURE_TIME, "0.004")
            setAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, "400")
            setAttribute(ExifInterface.TAG_FOCAL_LENGTH, "50/1")
            setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2024:06:15 18:30:00")
            setAttribute(ExifInterface.TAG_ARTIST, "TM Media")
            setAttribute(ExifInterface.TAG_SOFTWARE, "Camera FW 1.0")
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            setLatLong(45.815, 15.9819)
            setAttribute(ExifInterface.TAG_GPS_ALTITUDE, "120/1")
            saveAttributes()
        }
        return file
    }

    private fun readSource(file: File) = file.inputStream().use { ExifCopier.read(it) }

    @Test
    fun read_source_exif() {
        val src = readSource(sourceJpeg())
        assertEquals(ExifInterface.ORIENTATION_ROTATE_90, src.orientation)
        assertEquals("NIKON Z 8", src.attributes[ExifInterface.TAG_MODEL])
        assertNotNull(src.attributes[ExifInterface.TAG_GPS_LATITUDE])
        assertNotNull(src.dateTakenMillis)
    }

    @Test
    fun jpeg_round_trip_strips_gps_and_keeps_camera_data() {
        val src = readSource(sourceJpeg())
        val out = writeImage("out.jpg", Bitmap.CompressFormat.JPEG)

        ExifCopier.writeTo(out, src, 64, 48, src.orientation, stripGps = true)

        val exif = ExifInterface(out)
        assertEquals("NIKON CORPORATION", exif.getAttribute(ExifInterface.TAG_MAKE))
        assertEquals("NIKON Z 8", exif.getAttribute(ExifInterface.TAG_MODEL))
        assertEquals("NIKKOR Z 24-70mm f/2.8 S", exif.getAttribute(ExifInterface.TAG_LENS_MODEL))
        assertEquals(2.8, exif.getAttributeDouble(ExifInterface.TAG_F_NUMBER, 0.0), 1e-6)
        assertEquals(400, exif.getAttributeInt(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, 0))
        assertEquals("2024:06:15 18:30:00", exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
        assertEquals("TM Media", exif.getAttribute(ExifInterface.TAG_ARTIST))
        assertEquals(ExifCopier.SOFTWARE_NAME, exif.getAttribute(ExifInterface.TAG_SOFTWARE))
        // Izvorna orijentacija je sačuvana (pikseli nisu rotirani).
        assertEquals(
            ExifInterface.ORIENTATION_ROTATE_90,
            exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, 0),
        )
        assertEquals(64, exif.getAttributeInt(ExifInterface.TAG_PIXEL_X_DIMENSION, 0))
        assertEquals(48, exif.getAttributeInt(ExifInterface.TAG_PIXEL_Y_DIMENSION, 0))
        // Nijedan GPS tag ne smije preživjeti.
        for (tag in ExifCopier.GPS_TAGS) assertNull(tag, exif.getAttribute(tag))
        assertNull(exif.latLong)

        // Slika je i dalje ispravan JPEG.
        val decoded = android.graphics.BitmapFactory.decodeFile(out.path)
        assertEquals(64, decoded.width)
    }

    @Test
    fun gps_kept_when_strip_disabled() {
        val src = readSource(sourceJpeg())
        val out = writeImage("out_gps.jpg", Bitmap.CompressFormat.JPEG)
        ExifCopier.writeTo(out, src, 64, 48, src.orientation, stripGps = false)
        val latLong = ExifInterface(out).latLong
        assertNotNull(latLong)
        assertEquals(45.815, latLong!![0], 1e-4)
        assertEquals(15.9819, latLong[1], 1e-4)
    }

    @Test
    fun png_output_gets_exif_with_normal_orientation() {
        val src = readSource(sourceJpeg())
        val out = writeImage("out.png", Bitmap.CompressFormat.PNG)
        ExifCopier.writeTo(out, src, 64, 48, ExifInterface.ORIENTATION_NORMAL, stripGps = true)
        val exif = ExifInterface(out)
        assertEquals("NIKON Z 8", exif.getAttribute(ExifInterface.TAG_MODEL))
        assertEquals(ExifInterface.ORIENTATION_NORMAL, exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, 0))
        assertNull(exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE))
        assertTrue(android.graphics.BitmapFactory.decodeFile(out.path) != null)
    }

    @Test
    fun source_without_exif_gives_empty() {
        val png = writeImage("plain.png", Bitmap.CompressFormat.PNG)
        val src = readSource(png)
        assertEquals(ExifInterface.ORIENTATION_NORMAL, src.orientation)
        assertFalse(src.attributes.containsKey(ExifInterface.TAG_MAKE))
    }
}
