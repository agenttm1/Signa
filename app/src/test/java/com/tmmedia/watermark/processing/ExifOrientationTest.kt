package com.tmmedia.watermark.processing

import androidx.exifinterface.media.ExifInterface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ExifOrientationTest {

    // Sirova slika 40x20.
    private val w = 40
    private val h = 20

    private enum class Corner { TL, TR, BL, BR }

    /** Koji sirovi kut se prikazuje kao GORNJI LIJEVI kut orijentirane slike. */
    private val expectedRawCornerForOrientedTopLeft = mapOf(
        ExifInterface.ORIENTATION_NORMAL to Corner.TL,
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL to Corner.TR,
        ExifInterface.ORIENTATION_ROTATE_180 to Corner.BR,
        ExifInterface.ORIENTATION_FLIP_VERTICAL to Corner.BL,
        ExifInterface.ORIENTATION_TRANSPOSE to Corner.TL,
        ExifInterface.ORIENTATION_ROTATE_90 to Corner.BL,
        ExifInterface.ORIENTATION_TRANSVERSE to Corner.BR,
        ExifInterface.ORIENTATION_ROTATE_270 to Corner.TR,
    )

    private fun cornerOf(x: Float, y: Float): Corner {
        val left = x < w / 2f
        val top = y < h / 2f
        return when {
            top && left -> Corner.TL
            top -> Corner.TR
            left -> Corner.BL
            else -> Corner.BR
        }
    }

    @Test
    fun oriented_top_left_maps_to_expected_raw_corner_for_all_8_orientations() {
        for ((orientation, expected) in expectedRawCornerForOrientedTopLeft) {
            val pts = floatArrayOf(1f, 1f)
            ExifOrientation.orientedToRaw(w, h, orientation).mapPoints(pts)
            assertEquals("orijentacija $orientation", expected, cornerOf(pts[0], pts[1]))
            // Točka mora ostati unutar sirove slike.
            assertTrue(pts[0] in 0f..w.toFloat() && pts[1] in 0f..h.toFloat())
        }
    }

    @Test
    fun oriented_size_and_round_trip() {
        for (orientation in 1..8) {
            val ow = ExifOrientation.orientedWidth(w, h, orientation)
            val oh = ExifOrientation.orientedHeight(w, h, orientation)
            val swapped = orientation >= 5
            assertEquals(if (swapped) h else w, ow)
            assertEquals(if (swapped) w else h, oh)

            // Cijeli orijentirani pravokutnik se preslikava točno na cijelu sirovu sliku.
            val full = ExifOrientation.mapOrientedRectToRaw(PxRect(0, 0, ow, oh), w, h, orientation)
            assertEquals(PxRect(0, 0, w, h), full)

            // Uzastopna primjena sirovo->orijentirano->sirovo vraća istu točku.
            val pts = floatArrayOf(3f, 7f)
            ExifOrientation.rawToOriented(w, h, orientation).mapPoints(pts)
            assertTrue(pts[0] in 0f..ow.toFloat() && pts[1] in 0f..oh.toFloat())
            ExifOrientation.orientedToRaw(w, h, orientation).mapPoints(pts)
            assertEquals(3f, pts[0], 1e-4f)
            assertEquals(7f, pts[1], 1e-4f)
        }
    }

    @Test
    fun rotate_90_maps_rect_exactly() {
        // Orijentirana slika je 20x40; pravokutnik u gornjem lijevom kutu orijentirane slike.
        val r = ExifOrientation.mapOrientedRectToRaw(
            PxRect(0, 0, 5, 10), w, h, ExifInterface.ORIENTATION_ROTATE_90,
        )
        // x_raw = y_o -> 0..10 ; y_raw = H - x_o -> 15..20
        assertEquals(PxRect(0, 15, 10, 5), r)
    }

    @Test
    fun undefined_orientation_is_identity() {
        val r = ExifOrientation.mapOrientedRectToRaw(PxRect(1, 2, 3, 4), w, h, ExifInterface.ORIENTATION_UNDEFINED)
        assertEquals(PxRect(1, 2, 3, 4), r)
    }
}
