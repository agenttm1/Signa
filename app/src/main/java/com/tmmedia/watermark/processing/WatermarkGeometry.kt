package com.tmmedia.watermark.processing

import com.tmmedia.watermark.model.PhotoOverride
import com.tmmedia.watermark.model.WatermarkPosition
import com.tmmedia.watermark.model.WatermarkSettings
import kotlin.math.roundToInt

/** Jednostavan pravokutnik u pikselima (neovisan o Android klasama radi lakšeg testiranja). */
data class PxRect(val left: Int, val top: Int, val width: Int, val height: Int) {
    val right: Int get() = left + width
    val bottom: Int get() = top + height
    val isEmpty: Boolean get() = width <= 0 || height <= 0
}

/**
 * Čista geometrija watermarka. Sve se računa u ORIJENTIRANIM koordinatama,
 * tj. onako kako korisnik vidi fotku (nakon primjene EXIF orijentacije).
 */
object WatermarkGeometry {

    /**
     * Pravokutnik watermarka u orijentiranim koordinatama slike.
     *
     * - širina = sizePercent % širine slike, visina = širina * wmAspect (visina/širina watermarka)
     * - margina = marginPercent % širine slike od rubova za odabrani kut
     * - ako iznimka ima centerX/centerY (0..1), watermark se centrira na tu točku
     * - rezultat je uvijek u potpunosti unutar slike
     */
    fun computeRect(
        imageWidth: Int,
        imageHeight: Int,
        wmAspect: Float,
        settings: WatermarkSettings,
        override: PhotoOverride?,
    ): PxRect {
        require(imageWidth > 0 && imageHeight > 0) { "Dimenzije slike moraju biti pozitivne" }
        val aspect = if (wmAspect.isFinite() && wmAspect > 0f) wmAspect else 1f

        // Veličina: postotak širine, ali nikad veća od same slike (uz očuvanje omjera).
        var width = (imageWidth * settings.sizePercent.coerceIn(0f, 100f) / 100f)
        var height = width * aspect
        if (height > imageHeight) {
            val shrink = imageHeight / height
            width *= shrink
            height *= shrink
        }
        val w = width.roundToInt().coerceIn(1, imageWidth)
        val h = height.roundToInt().coerceIn(1, imageHeight)

        val margin = (imageWidth * settings.marginPercent.coerceAtLeast(0f) / 100f).roundToInt()
        val maxLeft = imageWidth - w
        val maxTop = imageHeight - h

        val cx = override?.centerX
        val cy = override?.centerY
        val (left, top) = if (cx != null && cy != null) {
            // Ručno postavljeno središte (normalizirano 0..1 u orijentiranoj slici).
            val l = (cx.coerceIn(0f, 1f) * imageWidth - w / 2f).roundToInt()
            val t = (cy.coerceIn(0f, 1f) * imageHeight - h / 2f).roundToInt()
            l to t
        } else {
            when (settings.position) {
                WatermarkPosition.TOP_LEFT -> margin to margin
                WatermarkPosition.TOP_RIGHT -> (maxLeft - margin) to margin
                WatermarkPosition.BOTTOM_LEFT -> margin to (maxTop - margin)
                WatermarkPosition.BOTTOM_RIGHT -> (maxLeft - margin) to (maxTop - margin)
                WatermarkPosition.CENTER -> (maxLeft / 2) to (maxTop / 2)
            }
        }

        // Uvijek potpuno unutar slike.
        return PxRect(left.coerceIn(0, maxLeft), top.coerceIn(0, maxTop), w, h)
    }
}
