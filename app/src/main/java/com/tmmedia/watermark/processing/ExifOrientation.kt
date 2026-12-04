package com.tmmedia.watermark.processing

import android.graphics.Matrix
import android.graphics.RectF
import androidx.exifinterface.media.ExifInterface
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Pretvorbe između "sirovih" koordinata piksela (kako su zapisani u datoteci)
 * i ORIJENTIRANIH koordinata (kako preglednik prikazuje fotku nakon EXIF orijentacije).
 *
 * Fotka se nikad ne rotira u memoriji (to bi zahtijevalo drugu bitmapu pune veličine),
 * nego se watermark crta kroz matricu orijentirano -> sirovo, pa nakon što preglednik
 * primijeni EXIF orijentaciju watermark izgleda uspravno i u pravom kutu.
 *
 * Koordinate su kontinuirane (rubovi piksela 0..W), pa su sve preslikavanja točna.
 */
object ExifOrientation {

    /** Orijentacije 5–8 zamjenjuju širinu i visinu. */
    fun swapsDimensions(orientation: Int): Boolean = when (orientation) {
        ExifInterface.ORIENTATION_TRANSPOSE,
        ExifInterface.ORIENTATION_ROTATE_90,
        ExifInterface.ORIENTATION_TRANSVERSE,
        ExifInterface.ORIENTATION_ROTATE_270 -> true
        else -> false
    }

    /** Širina slike kakvu korisnik vidi. */
    fun orientedWidth(rawWidth: Int, rawHeight: Int, orientation: Int): Int =
        if (swapsDimensions(orientation)) rawHeight else rawWidth

    /** Visina slike kakvu korisnik vidi. */
    fun orientedHeight(rawWidth: Int, rawHeight: Int, orientation: Int): Int =
        if (swapsDimensions(orientation)) rawWidth else rawHeight

    /**
     * Matrica sirovo -> orijentirano (ono što preglednik primjenjuje pri prikazu).
     * Za x' = a*x + b*y + c, y' = d*x + e*y + f vrijednosti su [a, b, c, d, e, f, 0, 0, 1].
     */
    fun rawToOriented(rawWidth: Int, rawHeight: Int, orientation: Int): Matrix {
        val w = rawWidth.toFloat()
        val h = rawHeight.toFloat()
        val v = when (orientation) {
            // Zrcaljenje vodoravno: x' = W - x
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> floatArrayOf(-1f, 0f, w, 0f, 1f, 0f)
            // Rotacija 180°: x' = W - x, y' = H - y
            ExifInterface.ORIENTATION_ROTATE_180 -> floatArrayOf(-1f, 0f, w, 0f, -1f, h)
            // Zrcaljenje okomito: y' = H - y
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> floatArrayOf(1f, 0f, 0f, 0f, -1f, h)
            // Transpozicija (zrcaljenje preko glavne dijagonale): x' = y, y' = x
            ExifInterface.ORIENTATION_TRANSPOSE -> floatArrayOf(0f, 1f, 0f, 1f, 0f, 0f)
            // Rotacija 90° u smjeru kazaljke: x' = H - y, y' = x
            ExifInterface.ORIENTATION_ROTATE_90 -> floatArrayOf(0f, -1f, h, 1f, 0f, 0f)
            // Transverzala (zrcaljenje preko sporedne dijagonale): x' = H - y, y' = W - x
            ExifInterface.ORIENTATION_TRANSVERSE -> floatArrayOf(0f, -1f, h, -1f, 0f, w)
            // Rotacija 270° u smjeru kazaljke: x' = y, y' = W - x
            ExifInterface.ORIENTATION_ROTATE_270 -> floatArrayOf(0f, 1f, 0f, -1f, 0f, w)
            // NORMAL, UNDEFINED i nepoznate vrijednosti: bez promjene
            else -> floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f)
        }
        return Matrix().apply { setValues(v + floatArrayOf(0f, 0f, 1f)) }
    }

    /** Matrica orijentirano -> sirovo (inverz od [rawToOriented]); koristi se za crtanje na sirovu bitmapu. */
    fun orientedToRaw(rawWidth: Int, rawHeight: Int, orientation: Int): Matrix {
        val inverse = Matrix()
        check(rawToOriented(rawWidth, rawHeight, orientation).invert(inverse)) {
            "Matrica orijentacije nije invertibilna"
        }
        return inverse
    }

    /**
     * Preslikava pravokutnik iz orijentiranih u sirove koordinate i obrezuje ga
     * na granice sirove slike. Svi podržani zapisi su rotacije/zrcaljenja za
     * višekratnik od 90°, pa je rezultat opet osno poravnat pravokutnik.
     */
    fun mapOrientedRectToRaw(rect: PxRect, rawWidth: Int, rawHeight: Int, orientation: Int): PxRect {
        val r = RectF(rect.left.toFloat(), rect.top.toFloat(), rect.right.toFloat(), rect.bottom.toFloat())
        orientedToRaw(rawWidth, rawHeight, orientation).mapRect(r)
        val left = floor(r.left + EPS).toInt().coerceIn(0, rawWidth)
        val top = floor(r.top + EPS).toInt().coerceIn(0, rawHeight)
        val right = ceil(r.right - EPS).toInt().coerceIn(left, rawWidth)
        val bottom = ceil(r.bottom - EPS).toInt().coerceIn(top, rawHeight)
        return PxRect(left, top, right - left, bottom - top)
    }

    // Tolerancija za zaokruživanje float pogreške pri preslikavanju cijelih brojeva.
    private const val EPS = 1e-3f
}
