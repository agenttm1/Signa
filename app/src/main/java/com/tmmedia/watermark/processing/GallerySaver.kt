package com.tmmedia.watermark.processing

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Imenovanje izlaznih datoteka. */
object OutputNaming {

    private const val SUFFIX = "_TM"
    private val ILLEGAL_CHARS = Regex("""[\\/:*?"<>|\u0000-\u001F]""")

    /**
     * "<izvorno ime bez ekstenzije>_TM.<ekstenzija>", npr. "IMG_1234.JPG" -> "IMG_1234_TM.jpg".
     * Ako izvorno ime nije poznato, koristi se vremenska oznaka.
     */
    fun outputFileName(originalDisplayName: String?, extension: String, nowMillis: Long = System.currentTimeMillis()): String {
        val base = originalDisplayName
            ?.substringBeforeLast('.', originalDisplayName)
            ?.replace(ILLEGAL_CHARS, "_")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: ("IMG_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(nowMillis)))
        return "$base$SUFFIX.$extension"
    }
}

/**
 * Sprema gotovu datoteku u galeriju (Pictures/TM Media) kao NOVU sliku.
 * - API 29+: MediaStore s RELATIVE_PATH i IS_PENDING (bez dozvola za pohranu)
 * - API 26–28: izravno u javnu mapu Pictures/TM Media + upis u MediaStore preko DATA
 *   (zahtijeva WRITE_EXTERNAL_STORAGE s maxSdkVersion=28)
 */
internal object GallerySaver {

    const val ALBUM = "TM Media"

    fun save(context: Context, file: File, displayName: String, mimeType: String, dateTakenMillis: Long?): Uri =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveScoped(context, file, displayName, mimeType, dateTakenMillis)
        } else {
            saveLegacy(context, file, displayName, mimeType, dateTakenMillis)
        }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveScoped(context: Context, file: File, displayName: String, mimeType: String, dateTakenMillis: Long?): Uri {
        val resolver = context.contentResolver
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, mimeType)
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$ALBUM")
            put(MediaStore.Images.Media.IS_PENDING, 1)
            dateTakenMillis?.let { put(MediaStore.Images.Media.DATE_TAKEN, it) }
        }
        val uri = resolver.insert(collection, values)
            ?: throw IOException("MediaStore nije stvorio novi zapis za $displayName")
        try {
            val out = resolver.openOutputStream(uri, "w")
                ?: throw IOException("Nije moguće otvoriti izlaz za $uri")
            out.use { output -> file.inputStream().use { it.copyTo(output, BUFFER_SIZE) } }
            // Datoteka je gotova – tek sada postaje vidljiva drugim aplikacijama.
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            return uri
        } catch (t: Throwable) {
            // Ne ostavljamo napola zapisane zapise u galeriji.
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
    }

    @Suppress("DEPRECATION")
    private fun saveLegacy(context: Context, file: File, displayName: String, mimeType: String, dateTakenMillis: Long?): Uri {
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), ALBUM)
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Nije moguće stvoriti mapu ${dir.path}")
        val target = uniqueFile(dir, displayName)
        try {
            file.inputStream().use { input -> target.outputStream().use { input.copyTo(it, BUFFER_SIZE) } }
            val now = System.currentTimeMillis()
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DATA, target.absolutePath)
                put(MediaStore.Images.Media.DISPLAY_NAME, target.name)
                put(MediaStore.Images.Media.MIME_TYPE, mimeType)
                put(MediaStore.Images.Media.SIZE, target.length())
                put(MediaStore.Images.Media.DATE_ADDED, now / 1000)
                put(MediaStore.Images.Media.DATE_MODIFIED, now / 1000)
                dateTakenMillis?.let { put(MediaStore.Images.Media.DATE_TAKEN, it) }
            }
            return context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("MediaStore nije prihvatio ${target.path}")
        } catch (t: Throwable) {
            target.delete()
            throw t
        }
    }

    /** Na API < 29 MediaStore ne preimenuje duplikate, pa to radimo sami: "ime (1).jpg". */
    private fun uniqueFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        val base = name.substringBeforeLast('.')
        val ext = name.substringAfterLast('.', "")
        var i = 1
        while (candidate.exists()) {
            candidate = File(dir, if (ext.isEmpty()) "$base ($i)" else "$base ($i).$ext")
            i++
        }
        return candidate
    }

    private const val BUFFER_SIZE = 256 * 1024
}
