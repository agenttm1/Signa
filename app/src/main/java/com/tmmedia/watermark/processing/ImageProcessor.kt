package com.tmmedia.watermark.processing

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import com.tmmedia.watermark.model.OutputFormat
import com.tmmedia.watermark.model.PhotoOverride
import com.tmmedia.watermark.model.WatermarkSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Glavni ulaz za obradu fotki.
 *
 * Puna obrada čuva izvornu rezoluciju i ne rotira piksele u memoriji (za JPEG):
 * watermark se crta kroz matricu orijentacije, a izvorni EXIF tag orijentacije
 * prenosi se u izlaz. Izvorna datoteka se nikad ne mijenja.
 */
object ImageProcessor {

    private const val TEMP_PREFIX = "tm_out_"

    /**
     * Obrađuje jednu fotku u punoj kvaliteti i sprema NOVU datoteku u Pictures/TM Media.
     * @return content Uri nove slike
     * @throws IOException ili drugu iznimku ako obrada ne uspije
     */
    suspend fun processToGallery(
        context: Context,
        source: Uri,
        settings: WatermarkSettings,
        override: PhotoOverride?,
        assets: WatermarkAssets,
    ): Uri = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val sourceExif = readSourceExif(resolver, source)
        val format = settings.outputFormat
        val temp = File.createTempFile(TEMP_PREFIX, ".${format.extension}", context.cacheDir)
        try {
            val written = renderFullToFile(resolver, source, sourceExif, settings, override, assets, temp)
            ExifCopier.writeTo(
                file = temp,
                source = sourceExif,
                pixelWidth = written.width,
                pixelHeight = written.height,
                orientation = written.orientation,
                stripGps = settings.stripGps,
            )
            val name = OutputNaming.outputFileName(queryDisplayName(resolver, source), format.extension)
            GallerySaver.save(context, temp, name, format.mimeType, sourceExif.dateTakenMillis)
        } finally {
            temp.delete()
        }
    }

    /**
     * Smanjeni pregled (najdulja stranica <= [maxDimension]), uspravno orijentiran,
     * s watermarkom nacrtanim ISTOM geometrijom i logikom kontrasta kao u punoj obradi.
     */
    suspend fun renderPreview(
        context: Context,
        source: Uri,
        settings: WatermarkSettings,
        override: PhotoOverride?,
        assets: WatermarkAssets,
        maxDimension: Int = 1600,
    ): Bitmap = withContext(Dispatchers.IO) {
        require(maxDimension > 0) { "maxDimension mora biti pozitivan" }
        val resolver = context.contentResolver
        val orientation = readSourceExif(resolver, source).orientation

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        openInput(resolver, source).use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Nepodržan format slike: $source")

        val options = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
        }
        val decoded = openInput(resolver, source).use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IOException("Nije moguće dekodirati sliku: $source")

        val preview = try {
            toUprightScaled(decoded, orientation, maxDimension)
        } finally {
            decoded.recycle()
        }
        try {
            WatermarkRenderer.draw(preview, ExifInterface.ORIENTATION_NORMAL, settings, override, assets)
        } catch (t: Throwable) {
            preview.recycle()
            throw t
        }
        preview
    }

    /** Najveći inSampleSize (potencija broja 2) uz koji najdulja stranica ostaje >= [maxDimension]. */
    fun computeInSampleSize(width: Int, height: Int, maxDimension: Int): Int {
        val longest = max(width, height)
        var sample = 1
        while (longest / (sample * 2) >= maxDimension) sample *= 2
        return sample
    }

    /** Dimenzije i orijentacija stvarno zapisane izlazne slike. */
    private data class WrittenImage(val width: Int, val height: Int, val orientation: Int)

    /**
     * Dekodira izvor u punoj rezoluciji, crta watermark i komprimira u [out].
     * Bitmapa se oslobađa prije povratka kako bi EXIF i kopiranje radili bez 200 MB u memoriji.
     */
    private fun renderFullToFile(
        resolver: ContentResolver,
        source: Uri,
        sourceExif: SourceExif,
        settings: WatermarkSettings,
        override: PhotoOverride?,
        assets: WatermarkAssets,
        out: File,
    ): WrittenImage {
        var bitmap = decodeFullMutable(resolver, source)
        try {
            var orientation = sourceExif.orientation
            if (settings.outputFormat == OutputFormat.PNG && needsRotation(orientation)) {
                // Mnogi preglednici ignoriraju EXIF orijentaciju u PNG-u, pa za PNG piksele
                // uspravljamo (privremeno dvostruka memorija) i zapisujemo NORMAL orijentaciju.
                val upright = toUprightScaled(bitmap, orientation, maxDimension = Int.MAX_VALUE)
                bitmap.recycle()
                bitmap = upright
                orientation = ExifInterface.ORIENTATION_NORMAL
            }

            WatermarkRenderer.draw(bitmap, orientation, settings, override, assets)

            val (compressFormat, quality) = when (settings.outputFormat) {
                OutputFormat.JPEG -> Bitmap.CompressFormat.JPEG to settings.jpegQuality.coerceIn(0, 100)
                OutputFormat.PNG -> Bitmap.CompressFormat.PNG to 100 // PNG je uvijek bez gubitka
            }
            val ok = out.outputStream().buffered(256 * 1024).use { bitmap.compress(compressFormat, quality, it) }
            if (!ok) throw IOException("Kodiranje slike nije uspjelo")
            return WrittenImage(bitmap.width, bitmap.height, orientation)
        } finally {
            bitmap.recycle()
        }
    }

    private fun decodeFullMutable(resolver: ContentResolver, source: Uri): Bitmap {
        val options = BitmapFactory.Options().apply {
            inMutable = true
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = try {
            openInput(resolver, source).use { BitmapFactory.decodeStream(it, null, options) }
        } catch (oom: OutOfMemoryError) {
            throw IOException("Premalo memorije za dekodiranje fotke u punoj rezoluciji", oom)
        } ?: throw IOException("Nije moguće dekodirati sliku: $source")

        if (bitmap.isMutable) return bitmap
        // Rijetko: dekoder vratio nepromjenjivu bitmapu – napravi promjenjivu kopiju.
        try {
            return bitmap.copy(Bitmap.Config.ARGB_8888, true)
                ?: throw IOException("Nije moguće pripremiti bitmapu za crtanje")
        } finally {
            bitmap.recycle()
        }
    }

    private fun needsRotation(orientation: Int): Boolean =
        orientation != ExifInterface.ORIENTATION_NORMAL && orientation != ExifInterface.ORIENTATION_UNDEFINED

    /**
     * Nova, uspravno orijentirana i (po potrebi) smanjena bitmapa: najdulja stranica
     * <= [maxDimension]. Izvor se ne oslobađa – to je odgovornost pozivatelja.
     */
    internal fun toUprightScaled(source: Bitmap, orientation: Int, maxDimension: Int): Bitmap {
        val ow = ExifOrientation.orientedWidth(source.width, source.height, orientation)
        val oh = ExifOrientation.orientedHeight(source.width, source.height, orientation)
        val scale = minOf(1f, maxDimension.toFloat() / max(ow, oh))
        val targetW = (ow * scale).roundToInt().coerceAtLeast(1)
        val targetH = (oh * scale).roundToInt().coerceAtLeast(1)

        val matrix = ExifOrientation.rawToOriented(source.width, source.height, orientation).apply {
            postScale(targetW.toFloat() / ow, targetH.toFloat() / oh)
        }
        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(source, matrix, Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG))
        return out
    }

    private fun readSourceExif(resolver: ContentResolver, source: Uri): SourceExif =
        try {
            openInput(resolver, source).use { ExifCopier.read(it.buffered()) }
        } catch (e: FileNotFoundException) {
            throw e
        } catch (_: IOException) {
            SourceExif.EMPTY
        }

    private fun openInput(resolver: ContentResolver, uri: Uri) =
        resolver.openInputStream(uri) ?: throw FileNotFoundException("Nije moguće otvoriti $uri")

    /** Ime izvorne datoteke (DISPLAY_NAME), ili null ako nije dostupno. */
    private fun queryDisplayName(resolver: ContentResolver, uri: Uri): String? {
        if (uri.scheme == ContentResolver.SCHEME_FILE) return uri.lastPathSegment
        return try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
            }
        } catch (_: RuntimeException) {
            null
        }
    }
}
