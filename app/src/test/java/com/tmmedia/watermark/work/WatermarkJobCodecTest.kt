package com.tmmedia.watermark.work

import com.tmmedia.watermark.model.OutputFormat
import com.tmmedia.watermark.model.PhotoOverride
import com.tmmedia.watermark.model.WatermarkSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatermarkJobCodecTest {

    @Test
    fun `posao se cuva bez gubitka podataka`() {
        val job = WatermarkJob(
            uris = listOf("content://media/external/images/media/1", "content://x/2?a=b&c=%20"),
            overrides = mapOf(
                "content://media/external/images/media/1" to PhotoOverride(enabled = false),
                "content://x/2?a=b&c=%20" to PhotoOverride(centerX = 0.25f, centerY = 0.75f),
            ),
            settings = WatermarkSettings(outputFormat = OutputFormat.PNG, customWatermarkPath = "/f/w.png"),
        )

        assertEquals(job, WatermarkJobCodec.decodeJob(WatermarkJobCodec.encodeJob(job)))
    }

    @Test
    fun `velik posao premasuje ogranicenje WorkManager Data`() {
        val uris = (1..500).map { "content://media/external/images/media/$it" }
        val encoded = WatermarkJobCodec.encodeJob(WatermarkJob(uris = uris, settings = WatermarkSettings()))

        // Upravo zato se posao sprema u datoteku, a ne u inputData (limit 10 KB).
        assertTrue(encoded.length > 10 * 1024)
        assertEquals(uris, WatermarkJobCodec.decodeJob(encoded).uris)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `neispravan posao baca iznimku`() {
        WatermarkJobCodec.decodeJob("{\"uris\":")
    }

    @Test
    fun `rezultat se cuva i ostecen rezultat vraca null`() {
        val result = WatermarkJobResult(outputUris = listOf("content://out/1"), failedCount = 2)

        assertEquals(result, WatermarkJobCodec.decodeResult(WatermarkJobCodec.encodeResult(result)))
        assertNull(WatermarkJobCodec.decodeResult("nije json"))
    }
}
