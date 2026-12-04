package com.tmmedia.watermark.processing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import java.io.File
import java.io.IOException

/**
 * Par bitmapa watermarka (bijela i crna varijanta). Obje moraju biti istih dimenzija.
 * Bitmape se učitavaju jednom za cijelu seriju i oslobađaju s [recycle] na kraju.
 */
class WatermarkAssets(val white: Bitmap, val black: Bitmap) {

    /** Omjer visina/širina watermarka. */
    val aspect: Float
        get() = white.height.toFloat() / white.width.toFloat()

    fun get(variant: WatermarkVariant): Bitmap = when (variant) {
        WatermarkVariant.WHITE -> white
        WatermarkVariant.BLACK -> black
    }

    fun recycle() {
        if (!white.isRecycled) white.recycle()
        if (!black.isRecycled) black.recycle()
    }

    companion object {
        const val ASSET_WHITE = "watermark_white.png"
        const val ASSET_BLACK = "watermark_black.png"

        /**
         * Ugrađeni par iz assets mape ili, ako je [customPath] zadan, korisnikov PNG
         * iz kojeg se bojanjem (PorterDuff SRC_IN, alfa se čuva) rade bijela i crna varijanta.
         */
        fun load(context: Context, customPath: String?): WatermarkAssets {
            if (customPath != null) {
                val source = decodeFile(File(customPath))
                try {
                    return fromSingle(source)
                } finally {
                    source.recycle()
                }
            }
            val white = decodeAsset(context, ASSET_WHITE)
            val black = try {
                decodeAsset(context, ASSET_BLACK)
            } catch (t: Throwable) {
                white.recycle()
                throw t
            }
            return WatermarkAssets(white, black)
        }

        /** Iz jednog PNG-a (bilo koje boje) radi bijelu i crnu varijantu iste prozirnosti. */
        fun fromSingle(source: Bitmap): WatermarkAssets {
            val white = tint(source, Color.WHITE)
            val black = try {
                tint(source, Color.BLACK)
            } catch (t: Throwable) {
                white.recycle()
                throw t
            }
            return WatermarkAssets(white, black)
        }

        private fun tint(source: Bitmap, color: Int): Bitmap {
            val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
                // SRC_IN: boja preuzima samo alfa kanal izvora, pa rubovi ostaju glatki.
                colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)
            }
            Canvas(out).drawBitmap(source, 0f, 0f, paint)
            return out
        }

        private fun decodeOptions() = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }

        private fun decodeAsset(context: Context, name: String): Bitmap =
            context.assets.open(name).use { input ->
                BitmapFactory.decodeStream(input, null, decodeOptions())
            } ?: throw IOException("Nije moguće učitati watermark iz assets: $name")

        private fun decodeFile(file: File): Bitmap {
            if (!file.exists()) throw IOException("Datoteka watermarka ne postoji: ${file.path}")
            return BitmapFactory.decodeFile(file.path, decodeOptions())
                ?: throw IOException("Nije moguće dekodirati watermark: ${file.path}")
        }
    }
}
