package com.tmmedia.watermark.work

import com.tmmedia.watermark.model.PhotoOverride
import com.tmmedia.watermark.model.WatermarkSettings
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Opis jednog batch posla. Sprema se kao JSON datoteka jer WorkManager `Data`
 * ima ograničenje od 10 KB, što ne stane za stotine Uri-ja.
 * @param overrides ručne iznimke, ključ je Uri fotke kao String
 */
@Serializable
data class WatermarkJob(
    val uris: List<String>,
    val overrides: Map<String, PhotoOverride> = emptyMap(),
    val settings: WatermarkSettings,
)

/** Rezultat posla: Uri-ji spremljenih fotki u galeriji i broj neuspjelih. */
@Serializable
data class WatermarkJobResult(
    val outputUris: List<String>,
    val failedCount: Int,
)

/** Čisto (bez Androida) kodiranje posla i rezultata, radi unit testova. */
object WatermarkJobCodec {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    fun encodeJob(job: WatermarkJob): String = json.encodeToString(WatermarkJob.serializer(), job)

    /** @throws kotlinx.serialization.SerializationException ili IllegalArgumentException za neispravan JSON */
    fun decodeJob(raw: String): WatermarkJob = json.decodeFromString(WatermarkJob.serializer(), raw)

    fun encodeResult(result: WatermarkJobResult): String =
        json.encodeToString(WatermarkJobResult.serializer(), result)

    /** Vraća null ako je rezultat oštećen. */
    fun decodeResult(raw: String): WatermarkJobResult? = try {
        json.decodeFromString(WatermarkJobResult.serializer(), raw)
    } catch (e: IllegalArgumentException) {
        // SerializationException nasljeđuje IllegalArgumentException.
        null
    }
}
