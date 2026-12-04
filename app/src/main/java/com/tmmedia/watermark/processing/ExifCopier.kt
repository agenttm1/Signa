package com.tmmedia.watermark.processing

import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * EXIF podaci izvorne fotke pročitani PRIJE dekodiranja (iz zasebnog streama).
 * @param orientation EXIF orijentacija izvora (ORIENTATION_NORMAL ako je nema)
 * @param attributes sve kopirljive EXIF vrijednosti (naziv taga -> tekstualna vrijednost)
 */
data class SourceExif(val orientation: Int, val attributes: Map<String, String>) {

    /** Vrijeme snimanja u milisekundama (lokalna zona) za MediaStore DATE_TAKEN, ako postoji. */
    val dateTakenMillis: Long?
        get() {
            val raw = attributes[ExifInterface.TAG_DATETIME_ORIGINAL]
                ?: attributes[ExifInterface.TAG_DATETIME]
                ?: return null
            return try {
                SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).apply { isLenient = false }
                    .parse(raw.trim())?.time
            } catch (_: ParseException) {
                null
            }
        }

    companion object {
        val EMPTY = SourceExif(ExifInterface.ORIENTATION_NORMAL, emptyMap())
    }
}

/**
 * Kopiranje EXIF metapodataka s izvorne fotke na novu datoteku.
 *
 * Koristi se eksplicitan popis tagova (umjesto refleksije), jer R8 u release
 * buildu smije ukloniti/preimenovati neiskorištena statička polja biblioteke.
 *
 * Namjerno se NE kopiraju:
 * - strukturni tagovi i tagovi sličice (thumbnail) – opisuju stari zapis, novi ih nema
 * - MakerNote – binarni podatak koji ExifInterface čita kao ASCII tekst pa bi se oštetio
 * - XMP – UTF-8 paket koji bi se pri kopiranju kroz ASCII String oštetio, a može sadržavati
 *   i GPS koordinate (što bi zaobišlo opciju uklanjanja GPS-a)
 * - Software – postavlja se na [SOFTWARE_NAME]
 */
object ExifCopier {

    const val SOFTWARE_NAME = "TM Media Watermark"

    /** Svi GPS tagovi koje ExifInterface 1.3.7 poznaje. */
    val GPS_TAGS: List<String> = listOf(
        ExifInterface.TAG_GPS_VERSION_ID,
        ExifInterface.TAG_GPS_LATITUDE_REF,
        ExifInterface.TAG_GPS_LATITUDE,
        ExifInterface.TAG_GPS_LONGITUDE_REF,
        ExifInterface.TAG_GPS_LONGITUDE,
        ExifInterface.TAG_GPS_ALTITUDE_REF,
        ExifInterface.TAG_GPS_ALTITUDE,
        ExifInterface.TAG_GPS_TIMESTAMP,
        ExifInterface.TAG_GPS_SATELLITES,
        ExifInterface.TAG_GPS_STATUS,
        ExifInterface.TAG_GPS_MEASURE_MODE,
        ExifInterface.TAG_GPS_DOP,
        ExifInterface.TAG_GPS_SPEED_REF,
        ExifInterface.TAG_GPS_SPEED,
        ExifInterface.TAG_GPS_TRACK_REF,
        ExifInterface.TAG_GPS_TRACK,
        ExifInterface.TAG_GPS_IMG_DIRECTION_REF,
        ExifInterface.TAG_GPS_IMG_DIRECTION,
        ExifInterface.TAG_GPS_MAP_DATUM,
        ExifInterface.TAG_GPS_DEST_LATITUDE_REF,
        ExifInterface.TAG_GPS_DEST_LATITUDE,
        ExifInterface.TAG_GPS_DEST_LONGITUDE_REF,
        ExifInterface.TAG_GPS_DEST_LONGITUDE,
        ExifInterface.TAG_GPS_DEST_BEARING_REF,
        ExifInterface.TAG_GPS_DEST_BEARING,
        ExifInterface.TAG_GPS_DEST_DISTANCE_REF,
        ExifInterface.TAG_GPS_DEST_DISTANCE,
        ExifInterface.TAG_GPS_PROCESSING_METHOD,
        ExifInterface.TAG_GPS_AREA_INFORMATION,
        ExifInterface.TAG_GPS_DATESTAMP,
        ExifInterface.TAG_GPS_DIFFERENTIAL,
        ExifInterface.TAG_GPS_H_POSITIONING_ERROR,
    )

    /** Tagovi koji opisuju fotografiju, fotoaparat, objektiv i snimanje (bez GPS-a). */
    val DESCRIPTIVE_TAGS: List<String> = listOf(
        // IFD0 – osnovni podaci
        ExifInterface.TAG_ORIENTATION,
        ExifInterface.TAG_X_RESOLUTION,
        ExifInterface.TAG_Y_RESOLUTION,
        ExifInterface.TAG_RESOLUTION_UNIT,
        ExifInterface.TAG_DATETIME,
        ExifInterface.TAG_IMAGE_DESCRIPTION,
        ExifInterface.TAG_MAKE,
        ExifInterface.TAG_MODEL,
        ExifInterface.TAG_ARTIST,
        ExifInterface.TAG_COPYRIGHT,
        ExifInterface.TAG_Y_CB_CR_POSITIONING,
        ExifInterface.TAG_WHITE_POINT,
        ExifInterface.TAG_PRIMARY_CHROMATICITIES,
        // Exif IFD – verzije i boja
        ExifInterface.TAG_EXIF_VERSION,
        ExifInterface.TAG_FLASHPIX_VERSION,
        ExifInterface.TAG_COLOR_SPACE,
        ExifInterface.TAG_GAMMA,
        ExifInterface.TAG_COMPONENTS_CONFIGURATION,
        ExifInterface.TAG_COMPRESSED_BITS_PER_PIXEL,
        ExifInterface.TAG_USER_COMMENT,
        ExifInterface.TAG_RELATED_SOUND_FILE,
        // Datumi i vremena
        ExifInterface.TAG_DATETIME_ORIGINAL,
        ExifInterface.TAG_DATETIME_DIGITIZED,
        ExifInterface.TAG_OFFSET_TIME,
        ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
        ExifInterface.TAG_OFFSET_TIME_DIGITIZED,
        ExifInterface.TAG_SUBSEC_TIME,
        ExifInterface.TAG_SUBSEC_TIME_ORIGINAL,
        ExifInterface.TAG_SUBSEC_TIME_DIGITIZED,
        // Ekspozicija
        ExifInterface.TAG_EXPOSURE_TIME,
        ExifInterface.TAG_F_NUMBER,
        ExifInterface.TAG_EXPOSURE_PROGRAM,
        ExifInterface.TAG_SPECTRAL_SENSITIVITY,
        ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
        ExifInterface.TAG_OECF,
        ExifInterface.TAG_SENSITIVITY_TYPE,
        ExifInterface.TAG_STANDARD_OUTPUT_SENSITIVITY,
        ExifInterface.TAG_RECOMMENDED_EXPOSURE_INDEX,
        ExifInterface.TAG_ISO_SPEED,
        ExifInterface.TAG_ISO_SPEED_LATITUDE_YYY,
        ExifInterface.TAG_ISO_SPEED_LATITUDE_ZZZ,
        ExifInterface.TAG_SHUTTER_SPEED_VALUE,
        ExifInterface.TAG_APERTURE_VALUE,
        ExifInterface.TAG_BRIGHTNESS_VALUE,
        ExifInterface.TAG_EXPOSURE_BIAS_VALUE,
        ExifInterface.TAG_MAX_APERTURE_VALUE,
        ExifInterface.TAG_SUBJECT_DISTANCE,
        ExifInterface.TAG_METERING_MODE,
        ExifInterface.TAG_LIGHT_SOURCE,
        ExifInterface.TAG_FLASH,
        ExifInterface.TAG_SUBJECT_AREA,
        ExifInterface.TAG_FOCAL_LENGTH,
        ExifInterface.TAG_FLASH_ENERGY,
        ExifInterface.TAG_SPATIAL_FREQUENCY_RESPONSE,
        ExifInterface.TAG_FOCAL_PLANE_X_RESOLUTION,
        ExifInterface.TAG_FOCAL_PLANE_Y_RESOLUTION,
        ExifInterface.TAG_FOCAL_PLANE_RESOLUTION_UNIT,
        ExifInterface.TAG_SUBJECT_LOCATION,
        ExifInterface.TAG_EXPOSURE_INDEX,
        ExifInterface.TAG_SENSING_METHOD,
        ExifInterface.TAG_FILE_SOURCE,
        ExifInterface.TAG_SCENE_TYPE,
        ExifInterface.TAG_CFA_PATTERN,
        ExifInterface.TAG_CUSTOM_RENDERED,
        ExifInterface.TAG_EXPOSURE_MODE,
        ExifInterface.TAG_WHITE_BALANCE,
        ExifInterface.TAG_DIGITAL_ZOOM_RATIO,
        ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
        ExifInterface.TAG_SCENE_CAPTURE_TYPE,
        ExifInterface.TAG_GAIN_CONTROL,
        ExifInterface.TAG_CONTRAST,
        ExifInterface.TAG_SATURATION,
        ExifInterface.TAG_SHARPNESS,
        ExifInterface.TAG_DEVICE_SETTING_DESCRIPTION,
        ExifInterface.TAG_SUBJECT_DISTANCE_RANGE,
        // Identifikacija fotoaparata i objektiva
        ExifInterface.TAG_IMAGE_UNIQUE_ID,
        ExifInterface.TAG_CAMERA_OWNER_NAME,
        ExifInterface.TAG_BODY_SERIAL_NUMBER,
        ExifInterface.TAG_LENS_SPECIFICATION,
        ExifInterface.TAG_LENS_MAKE,
        ExifInterface.TAG_LENS_MODEL,
        ExifInterface.TAG_LENS_SERIAL_NUMBER,
        // Interoperabilnost
        ExifInterface.TAG_INTEROPERABILITY_INDEX,
    )

    /** Minimalni skup koji se pokušava zapisati ako puni zapis ne uspije. */
    private val ESSENTIAL_TAGS: List<String> = listOf(
        ExifInterface.TAG_ORIENTATION,
        ExifInterface.TAG_MAKE,
        ExifInterface.TAG_MODEL,
        ExifInterface.TAG_DATETIME,
        ExifInterface.TAG_DATETIME_ORIGINAL,
        ExifInterface.TAG_ARTIST,
        ExifInterface.TAG_COPYRIGHT,
    )

    /** Čita EXIF izvora iz streama. Ako ga nema ili je nečitljiv, vraća [SourceExif.EMPTY]. */
    fun read(input: InputStream): SourceExif = try {
        val exif = ExifInterface(input)
        val attrs = LinkedHashMap<String, String>()
        for (tag in DESCRIPTIVE_TAGS + GPS_TAGS) {
            exif.getAttribute(tag)?.let { attrs[tag] = it }
        }
        val orientation = exif.getAttributeInt(
            ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL,
        )
        // UNDEFINED (0) i nevaljane vrijednosti tretiramo kao NORMAL, da se u izlaz ne zapiše 0.
        SourceExif(if (orientation in 1..8) orientation else ExifInterface.ORIENTATION_NORMAL, attrs)
    } catch (_: IOException) {
        SourceExif.EMPTY
    } catch (_: RuntimeException) {
        // Neki neispravni zapisi bacaju i neprovjerene iznimke; tretiramo ih kao "bez EXIF-a".
        SourceExif.EMPTY
    }

    /**
     * Zapisuje EXIF u već spremljenu datoteku [file] (JPEG, PNG ili WebP).
     *
     * @param pixelWidth/pixelHeight dimenzije zapisanih (sirovih) piksela
     * @param orientation orijentacija koja se zapisuje (izvorna, ili NORMAL ako je slika već uspravljena)
     * @param stripGps ako je true, ne kopira se nijedan GPS tag
     * @throws IOException ako se ni minimalni skup ne može zapisati
     */
    fun writeTo(
        file: File,
        source: SourceExif,
        pixelWidth: Int,
        pixelHeight: Int,
        orientation: Int,
        stripGps: Boolean,
    ) {
        val fullTags = if (stripGps) DESCRIPTIVE_TAGS else DESCRIPTIVE_TAGS + GPS_TAGS
        try {
            save(file, source, fullTags, pixelWidth, pixelHeight, orientation, stripGps)
        } catch (first: IOException) {
            // Neke vrijednosti (npr. predugi komentari) mogu srušiti zapis; probaj s osnovnim skupom.
            try {
                save(file, source, ESSENTIAL_TAGS, pixelWidth, pixelHeight, orientation, stripGps)
            } catch (second: IOException) {
                second.addSuppressed(first)
                throw second
            }
        }
    }

    private fun save(
        file: File,
        source: SourceExif,
        tags: List<String>,
        pixelWidth: Int,
        pixelHeight: Int,
        orientation: Int,
        stripGps: Boolean,
    ) {
        val exif = ExifInterface(file)
        for (tag in tags) {
            val value = source.attributes[tag] ?: continue
            try {
                exif.setAttribute(tag, value)
            } catch (_: RuntimeException) {
                // Vrijednost koju ExifInterface ne zna pretvoriti preskačemo, ostatak ide dalje.
            }
        }
        if (stripGps) {
            // Za svaki slučaj eksplicitno brišemo sve GPS tagove (null = ukloni).
            for (tag in GPS_TAGS) exif.setAttribute(tag, null)
        }
        exif.setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
        exif.setAttribute(ExifInterface.TAG_PIXEL_X_DIMENSION, pixelWidth.toString())
        exif.setAttribute(ExifInterface.TAG_PIXEL_Y_DIMENSION, pixelHeight.toString())
        exif.setAttribute(ExifInterface.TAG_IMAGE_WIDTH, pixelWidth.toString())
        exif.setAttribute(ExifInterface.TAG_IMAGE_LENGTH, pixelHeight.toString())
        exif.setAttribute(ExifInterface.TAG_SOFTWARE, SOFTWARE_NAME)
        exif.saveAttributes()
    }
}
