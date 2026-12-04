package com.tmmedia.watermark.processing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import com.tmmedia.watermark.model.PhotoOverride
import com.tmmedia.watermark.model.WatermarkSettings
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Crtanje watermarka na bitmapu. Zajednička logika za punu obradu i za pregled,
 * tako da pregled uvijek točno odgovara konačnom rezultatu.
 */
object WatermarkRenderer {

    /** Polumjer obruba kao udio orijentirane širine slike (0,12 %). */
    private const val OUTLINE_RADIUS_FRACTION = 0.0012f

    /** Broj smjerova u kojima se crta obrub (ravnomjerno po kružnici). */
    private const val OUTLINE_DIRECTIONS = 12

    /**
     * Crta watermark na [target] (promjenjivu bitmapu u SIROVOJ orijentaciji piksela).
     *
     * Položaj se računa u orijentiranom prostoru (kako će korisnik vidjeti fotku nakon
     * primjene [exifOrientation]), svjetlina se mjeri na odgovarajućem sirovom području,
     * a crtanje ide kroz matricu orijentirano -> sirovo pa watermark izgleda uspravno.
     *
     * @return korištena varijanta, ili null ako je watermark za ovu fotku isključen
     */
    fun draw(
        target: Bitmap,
        exifOrientation: Int,
        settings: WatermarkSettings,
        override: PhotoOverride?,
        assets: WatermarkAssets,
    ): WatermarkVariant? {
        if (override?.enabled == false) return null
        require(target.isMutable) { "Ciljna bitmapa mora biti promjenjiva" }

        val rawW = target.width
        val rawH = target.height
        val orientedW = ExifOrientation.orientedWidth(rawW, rawH, exifOrientation)
        val orientedH = ExifOrientation.orientedHeight(rawW, rawH, exifOrientation)

        val rect = WatermarkGeometry.computeRect(orientedW, orientedH, assets.aspect, settings, override)
        val rawRect = ExifOrientation.mapOrientedRectToRaw(rect, rawW, rawH, exifOrientation)
        val luminance = LuminanceAnalyzer.averageLuminance(target, rawRect)
        val variant = LuminanceAnalyzer.chooseVariant(luminance, settings)

        val canvas = Canvas(target)
        canvas.concat(ExifOrientation.orientedToRaw(rawW, rawH, exifOrientation))
        val outlineRadius = if (settings.outlineEnabled) {
            max(1f, orientedW * OUTLINE_RADIUS_FRACTION)
        } else {
            0f
        }
        drawWatermark(canvas, rect, variant, assets, settings.opacityPercent, outlineRadius)
        return variant
    }

    /**
     * Crta watermark u [rect] (u trenutnim koordinatama platna). Cijeli watermark
     * (s obrubom) crta se u zaseban sloj koji se jednom stapa s [opacityPercent],
     * pa se preklapanja obruba ne "zbrajaju" u tamnije/svjetlije mrlje.
     */
    private fun drawWatermark(
        canvas: Canvas,
        rect: PxRect,
        variant: WatermarkVariant,
        assets: WatermarkAssets,
        opacityPercent: Float,
        outlineRadius: Float,
    ) {
        val dst = RectF(rect.left.toFloat(), rect.top.toFloat(), rect.right.toFloat(), rect.bottom.toFloat())
        val alpha = (opacityPercent.coerceIn(0f, 100f) / 100f * 255f).roundToInt()
        if (alpha == 0) return

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        val layerBounds = RectF(dst).apply { inset(-outlineRadius - 2f, -outlineRadius - 2f) }
        val main = BitmapScaler.downscaleForTarget(assets.get(variant), rect.width, rect.height)
        val outline = if (outlineRadius > 0f) {
            BitmapScaler.downscaleForTarget(assets.get(variant.opposite), rect.width, rect.height)
        } else {
            null
        }

        val save = canvas.saveLayerAlpha(layerBounds, alpha)
        try {
            if (outline != null) {
                val src = Rect(0, 0, outline.width, outline.height)
                val shifted = RectF()
                for (i in 0 until OUTLINE_DIRECTIONS) {
                    val angle = 2.0 * PI * i / OUTLINE_DIRECTIONS
                    shifted.set(dst)
                    shifted.offset((cos(angle) * outlineRadius).toFloat(), (sin(angle) * outlineRadius).toFloat())
                    canvas.drawBitmap(outline, src, shifted, paint)
                }
            }
            canvas.drawBitmap(main, Rect(0, 0, main.width, main.height), dst, paint)
        } finally {
            canvas.restoreToCount(save)
            // Privremene smanjene kopije (ne i originalne bitmape iz assets) odmah oslobađamo.
            if (main !== assets.get(variant)) main.recycle()
            if (outline != null && outline !== assets.get(variant.opposite)) outline.recycle()
        }
    }
}

/** Kvalitetno smanjivanje bitmape (bez aliasinga pri velikim omjerima smanjenja). */
internal object BitmapScaler {

    /**
     * Ako je [source] više od 2× veća od ciljne veličine, uzastopno je prepolovljuje
     * (bilinearno, slično mipmapama) dok ne bude najviše 2× veća. Završno skaliranje
     * radi drawBitmap s filtriranjem, što je tada kvalitetno.
     * Vraća [source] ako smanjivanje nije potrebno, inače NOVU bitmapu (pozivatelj je oslobađa).
     */
    fun downscaleForTarget(source: Bitmap, targetWidth: Int, targetHeight: Int): Bitmap {
        var current = source
        while (current.width > 2 * targetWidth.coerceAtLeast(1) &&
            current.height > 2 * targetHeight.coerceAtLeast(1)
        ) {
            val next = Bitmap.createScaledBitmap(
                current,
                (current.width / 2).coerceAtLeast(1),
                (current.height / 2).coerceAtLeast(1),
                true,
            )
            if (current !== source) current.recycle()
            current = next
        }
        return current
    }
}
