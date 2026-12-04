package com.tmmedia.watermark.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Čuva korisnikov vlastiti watermark (PNG) u internoj pohrani aplikacije,
 * tako da ne ovisi o dozvoli za izvorni Uri.
 */
class CustomWatermarkStore(context: Context) {

    private val appContext = context.applicationContext
    private val target = File(appContext.filesDir, FILE_NAME)

    /**
     * Kopira sliku s [source] u `filesDir/custom_watermark.png` i vraća apsolutnu putanju.
     * Slika se prvo provjerava (mora se dati dekodirati); prevelika se smanjuje na
     * najviše [MAX_DIMENSION] px po dužoj stranici.
     * @throws IOException ako se slika ne može pročitati ili nije valjana.
     */
    suspend fun import(source: Uri): String = withContext(Dispatchers.IO) {
        val (width, height) = readBounds(source)
        if (width <= 0 || height <= 0) throw IOException("Odabrana datoteka nije valjana slika")

        val temp = File(appContext.filesDir, "$FILE_NAME.tmp")
        try {
            if (max(width, height) <= MAX_DIMENSION) {
                copyRaw(source, temp)
                // Provjera da se kopija stvarno može dekodirati (ne samo zaglavlje).
                val check = BitmapFactory.decodeFile(temp.absolutePath)
                    ?: throw IOException("Odabrana slika se ne može učitati")
                check.recycle()
            } else {
                writeDownscaled(source, width, height, temp)
            }
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
            }
        } finally {
            temp.delete()
        }
        target.absolutePath
    }

    /** Briše spremljeni vlastiti watermark. */
    suspend fun clear() = withContext(Dispatchers.IO) {
        target.delete()
        Unit
    }

    private fun readBounds(source: Uri): Pair<Int, Int> {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        openInput(source).use { BitmapFactory.decodeStream(it, null, options) }
        return options.outWidth to options.outHeight
    }

    private fun copyRaw(source: Uri, destination: File) {
        openInput(source).use { input -> destination.outputStream().use { input.copyTo(it) } }
    }

    /** Dekodira uz poduzorkovanje (štedi memoriju) pa precizno skalira na najviše MAX_DIMENSION. */
    private fun writeDownscaled(source: Uri, width: Int, height: Int, destination: File) {
        var sampleSize = 1
        while (max(width, height) / (sampleSize * 2) >= MAX_DIMENSION) sampleSize *= 2

        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = openInput(source).use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IOException("Odabrana slika se ne može učitati")

        val scale = MAX_DIMENSION.toFloat() / max(decoded.width, decoded.height)
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * scale).roundToInt().coerceAtLeast(1),
                (decoded.height * scale).roundToInt().coerceAtLeast(1),
                true,
            )
        } else {
            decoded
        }
        try {
            destination.outputStream().use { out ->
                if (!scaled.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    throw IOException("Spremanje watermarka nije uspjelo")
                }
            }
        } finally {
            if (scaled !== decoded) scaled.recycle()
            decoded.recycle()
        }
    }

    private fun openInput(source: Uri) =
        appContext.contentResolver.openInputStream(source)
            ?: throw IOException("Datoteku nije moguće otvoriti")

    companion object {
        const val FILE_NAME = "custom_watermark.png"
        const val MAX_DIMENSION = 4096
    }
}
