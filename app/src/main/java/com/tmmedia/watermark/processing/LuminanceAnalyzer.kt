package com.tmmedia.watermark.processing

import android.graphics.Bitmap
import com.tmmedia.watermark.model.ColorMode
import com.tmmedia.watermark.model.WatermarkSettings

/** Varijanta boje watermarka. */
enum class WatermarkVariant {
    WHITE,
    BLACK;

    /** Suprotna boja (koristi se za obrub). */
    val opposite: WatermarkVariant get() = if (this == WHITE) BLACK else WHITE
}

/**
 * Mjerenje svjetline podloge ispod watermarka i odabir kontrastne varijante.
 *
 * Odabir formule: koristi se luma Y' s Rec.709 koeficijentima izravno na
 * gama-kodiranim sRGB vrijednostima (bez linearizacije). Takva vrijednost
 * puno bolje prati percipiranu svjetlinu od linearne luminancije (srednje siva
 * 128/255 daje ~0.5, a ne ~0.21), pa korisnički prag od 50 % odgovara intuiciji
 * "tamno ispod pola -> bijeli watermark". Alfa kanal se zanemaruje (fotke su neprozirne).
 */
object LuminanceAnalyzer {

    private const val KR = 0.2126f
    private const val KG = 0.7152f
    private const val KB = 0.0722f

    /** Ciljani broj uzoraka po osi; veća područja se uzorkuju s korakom. */
    private const val TARGET_SAMPLES_PER_AXIS = 256

    /**
     * Prosječna svjetlina (0..1) SAMO zadanog pravokutnika bitmape (u koordinatama
     * piksela te bitmape). Redci se čitaju s getPixels u jedan ponovno korišteni
     * IntArray, a pikseli i redci uzorkuju se s korakom radi brzine.
     */
    fun averageLuminance(bitmap: Bitmap, rect: PxRect): Float {
        val left = rect.left.coerceIn(0, bitmap.width)
        val top = rect.top.coerceIn(0, bitmap.height)
        val right = rect.right.coerceIn(left, bitmap.width)
        val bottom = rect.bottom.coerceIn(top, bitmap.height)
        val width = right - left
        val height = bottom - top
        if (width <= 0 || height <= 0) return 0.5f

        val stepX = (width / TARGET_SAMPLES_PER_AXIS).coerceAtLeast(1)
        val stepY = (height / TARGET_SAMPLES_PER_AXIS).coerceAtLeast(1)
        val row = IntArray(width)
        var sum = 0.0
        var count = 0L

        var y = top
        while (y < bottom) {
            bitmap.getPixels(row, 0, width, left, y, width, 1)
            var x = 0
            while (x < width) {
                val c = row[x]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                sum += KR * r + KG * g + KB * b
                count++
                x += stepX
            }
            y += stepY
        }
        return (sum / (count * 255.0)).toFloat().coerceIn(0f, 1f)
    }

    /** AUTO: svjetlina ispod praga -> BIJELI, inače CRNI. WHITE/BLACK su prisilni odabiri. */
    fun chooseVariant(luminance: Float, settings: WatermarkSettings): WatermarkVariant =
        when (settings.colorMode) {
            ColorMode.WHITE -> WatermarkVariant.WHITE
            ColorMode.BLACK -> WatermarkVariant.BLACK
            ColorMode.AUTO ->
                if (luminance < settings.luminanceThresholdPercent / 100f) WatermarkVariant.WHITE
                else WatermarkVariant.BLACK
        }
}
