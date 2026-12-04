package com.tmmedia.watermark.model

import kotlinx.serialization.Serializable

/** Položaj watermarka na fotki: četiri kuta i sredina. */
@Serializable
enum class WatermarkPosition(val label: String) {
    TOP_LEFT("Gore lijevo"),
    TOP_RIGHT("Gore desno"),
    CENTER("Sredina"),
    BOTTOM_LEFT("Dolje lijevo"),
    BOTTOM_RIGHT("Dolje desno"),
}

/** Način odabira boje watermarka. AUTO = pametan kontrast prema svjetlini ispod watermarka. */
@Serializable
enum class ColorMode(val label: String) { AUTO("Automatski"), WHITE("Bijeli"), BLACK("Crni") }

/** Izlazni format. JPEG s podesivom kvalitetom ili PNG bez gubitka. */
@Serializable
enum class OutputFormat(val label: String, val extension: String, val mimeType: String) {
    JPEG("JPEG", "jpg", "image/jpeg"),
    PNG("PNG (bez gubitka)", "png", "image/png"),
}

/**
 * Sve postavke jednog preseta. Svi postoci su u rasponu 0..100 i računaju se
 * prema ŠIRINI fotke, tako da je watermark jednako velik na svakoj rezoluciji.
 */
@Serializable
data class WatermarkSettings(
    val position: WatermarkPosition = WatermarkPosition.BOTTOM_RIGHT,
    /** Širina watermarka kao % širine fotke. */
    val sizePercent: Float = 20f,
    /** Udaljenost od ruba kao % širine fotke. */
    val marginPercent: Float = 3f,
    /** Prozirnost (neprozirnost) watermarka, 0..100. */
    val opacityPercent: Float = 90f,
    /** Prag svjetline u %: ispod praga = tamno -> bijeli watermark. */
    val luminanceThresholdPercent: Float = 50f,
    val colorMode: ColorMode = ColorMode.AUTO,
    /** Tanki obrub suprotne boje oko watermarka. */
    val outlineEnabled: Boolean = false,
    val outputFormat: OutputFormat = OutputFormat.JPEG,
    /** JPEG kvaliteta 90..100. */
    val jpegQuality: Int = 95,
    /** Ukloni GPS iz EXIF-a (default uključeno jer se fotke objavljuju javno). */
    val stripGps: Boolean = true,
    /** Ako je postavljeno, koristi se korisnikov PNG umjesto ugrađenog para (putanja u internoj pohrani). */
    val customWatermarkPath: String? = null,
)

/** Imenovani preset postavki (npr. "Instagram", "Puna rezolucija"). */
@Serializable
data class Preset(val id: String, val name: String, val settings: WatermarkSettings)

/**
 * Ručna iznimka za pojedinu fotku. Ne utječe na ostale fotke.
 * @param enabled false = na ovoj fotki nema watermarka
 * @param centerX/centerY ako nisu null, središte watermarka u normaliziranim
 *        koordinatama (0..1) orijentirane fotke; zamjenjuje kut iz postavki.
 */
@Serializable
data class PhotoOverride(
    val enabled: Boolean = true,
    val centerX: Float? = null,
    val centerY: Float? = null,
)
