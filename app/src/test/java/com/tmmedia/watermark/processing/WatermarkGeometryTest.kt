package com.tmmedia.watermark.processing

import com.tmmedia.watermark.model.PhotoOverride
import com.tmmedia.watermark.model.WatermarkPosition
import com.tmmedia.watermark.model.WatermarkSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Čisti JVM testovi geometrije (bez Android klasa). */
class WatermarkGeometryTest {

    private fun settings(
        position: WatermarkPosition,
        size: Float = 20f,
        margin: Float = 5f,
    ) = WatermarkSettings(position = position, sizePercent = size, marginPercent = margin)

    // Slika 1000x500, watermark omjera 0.5 -> 200x100, margina 50.
    private fun rect(position: WatermarkPosition, override: PhotoOverride? = null) =
        WatermarkGeometry.computeRect(1000, 500, 0.5f, settings(position), override)

    @Test
    fun corners_and_center() {
        assertEquals(PxRect(50, 50, 200, 100), rect(WatermarkPosition.TOP_LEFT))
        assertEquals(PxRect(750, 50, 200, 100), rect(WatermarkPosition.TOP_RIGHT))
        assertEquals(PxRect(50, 350, 200, 100), rect(WatermarkPosition.BOTTOM_LEFT))
        assertEquals(PxRect(750, 350, 200, 100), rect(WatermarkPosition.BOTTOM_RIGHT))
        assertEquals(PxRect(400, 200, 200, 100), rect(WatermarkPosition.CENTER))
    }

    @Test
    fun size_and_margin_are_relative_to_width() {
        // Portret 600x1200: širina 30 % = 180, visina 180*2 = 360, margina 10 % od 600 = 60.
        val r = WatermarkGeometry.computeRect(
            600, 1200, 2f, settings(WatermarkPosition.BOTTOM_RIGHT, size = 30f, margin = 10f), null,
        )
        assertEquals(PxRect(600 - 180 - 60, 1200 - 360 - 60, 180, 360), r)
    }

    @Test
    fun zero_margin_touches_edges() {
        val r = WatermarkGeometry.computeRect(
            1000, 500, 0.5f, settings(WatermarkPosition.BOTTOM_RIGHT, margin = 0f), null,
        )
        assertEquals(1000, r.right)
        assertEquals(500, r.bottom)
    }

    @Test
    fun override_center_replaces_corner() {
        val r = rect(WatermarkPosition.TOP_LEFT, PhotoOverride(centerX = 0.5f, centerY = 0.5f))
        assertEquals(PxRect(400, 200, 200, 100), r)
    }

    @Test
    fun override_near_edge_is_clamped_inside() {
        val r = rect(WatermarkPosition.TOP_LEFT, PhotoOverride(centerX = 1f, centerY = 0f))
        assertEquals(PxRect(800, 0, 200, 100), r)
    }

    @Test
    fun override_with_only_one_coordinate_is_ignored() {
        val r = rect(WatermarkPosition.TOP_LEFT, PhotoOverride(centerX = 0.5f, centerY = null))
        assertEquals(PxRect(50, 50, 200, 100), r)
    }

    @Test
    fun huge_margin_is_clamped() {
        val r = WatermarkGeometry.computeRect(
            1000, 500, 0.5f, settings(WatermarkPosition.BOTTOM_RIGHT, margin = 90f), null,
        )
        assertEquals(PxRect(0, 0, 200, 100), r)
    }

    @Test
    fun too_tall_watermark_is_shrunk_to_fit_with_aspect() {
        // 100 % širine x omjer 2 = 2000 visine > 500 -> smanji na visinu 500 i širinu 250.
        val r = WatermarkGeometry.computeRect(
            1000, 500, 2f, settings(WatermarkPosition.CENTER, size = 100f, margin = 0f), null,
        )
        assertEquals(250, r.width)
        assertEquals(500, r.height)
        assertTrue(r.left >= 0 && r.right <= 1000 && r.top >= 0 && r.bottom <= 500)
    }

    @Test
    fun result_always_inside_image() {
        for (pos in WatermarkPosition.entries) {
            for (size in listOf(0f, 1f, 50f, 100f, 150f)) {
                for (margin in listOf(0f, 3f, 60f)) {
                    val r = WatermarkGeometry.computeRect(
                        321, 123, 0.37f, settings(pos, size, margin), null,
                    )
                    assertTrue("$pos $size $margin -> $r", r.width >= 1 && r.height >= 1)
                    assertTrue("$pos $size $margin -> $r", r.left >= 0 && r.top >= 0)
                    assertTrue("$pos $size $margin -> $r", r.right <= 321 && r.bottom <= 123)
                }
            }
        }
    }
}
