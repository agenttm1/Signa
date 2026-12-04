package com.tmmedia.watermark.data

import com.tmmedia.watermark.model.OutputFormat
import com.tmmedia.watermark.model.Preset
import com.tmmedia.watermark.model.WatermarkPosition
import com.tmmedia.watermark.model.WatermarkSettings
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * Čista (bez Android ovisnosti) logika za presete: JSON kodiranje, početni
 * preseti i pravila za odabir/brisanje. Odvojeno od DataStorea radi unit testova.
 */
object PresetCodec {

    const val INSTAGRAM_ID = "preset_instagram"
    const val FULL_RES_ID = "preset_puna_rezolucija"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }
    private val listSerializer = ListSerializer(Preset.serializer())

    /** Preseti koji se upisuju pri prvom pokretanju (ili kad su spremljeni podaci neispravni). */
    fun defaultPresets(): List<Preset> = listOf(
        Preset(
            id = INSTAGRAM_ID,
            name = "Instagram",
            settings = WatermarkSettings(
                position = WatermarkPosition.BOTTOM_RIGHT,
                sizePercent = 20f,
                marginPercent = 3f,
                outputFormat = OutputFormat.JPEG,
                jpegQuality = 95,
            ),
        ),
        Preset(
            id = FULL_RES_ID,
            name = "Puna rezolucija",
            settings = WatermarkSettings(
                sizePercent = 15f,
                marginPercent = 2f,
                outputFormat = OutputFormat.JPEG,
                jpegQuality = 100,
            ),
        ),
    )

    fun encode(presets: List<Preset>): String = json.encodeToString(listSerializer, presets)

    /**
     * Dekodira spremljeni popis. Ako podatak ne postoji, nije valjan JSON ili je
     * popis prazan, vraća početne presete – aplikacija nikad ne ostaje bez preseta.
     */
    fun decode(raw: String?): List<Preset> {
        if (raw.isNullOrBlank()) return defaultPresets()
        val decoded = try {
            json.decodeFromString(listSerializer, raw)
        } catch (e: SerializationException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }
        // Duplikati ID-eva bi zbunili odabir, pa zadržavamo prvi.
        val cleaned = decoded?.distinctBy { it.id }
        return if (cleaned.isNullOrEmpty()) defaultPresets() else cleaned
    }

    /** Aktivni ID ako postoji u popisu, inače prvi preset. */
    fun resolveActiveId(presets: List<Preset>, storedId: String?): String? =
        presets.firstOrNull { it.id == storedId }?.id ?: presets.firstOrNull()?.id

    fun newPreset(name: String, basedOn: WatermarkSettings): Preset =
        Preset(id = UUID.randomUUID().toString(), name = sanitizeName(name), settings = basedOn)

    /** Mijenja postavke jednog preseta, ostale ostavlja netaknute. */
    fun updateSettings(
        presets: List<Preset>,
        id: String,
        transform: (WatermarkSettings) -> WatermarkSettings,
    ): List<Preset> = presets.map { if (it.id == id) it.copy(settings = transform(it.settings)) else it }

    fun rename(presets: List<Preset>, id: String, name: String): List<Preset> =
        presets.map { if (it.id == id) it.copy(name = sanitizeName(name)) else it }

    /**
     * Briše preset. Zadnji preset se ne može obrisati. Vraća novi popis i novi
     * aktivni ID (ako je obrisan aktivni, aktivan postaje prvi preostali).
     */
    fun delete(presets: List<Preset>, activeId: String?, id: String): Pair<List<Preset>, String?> {
        if (presets.size <= 1 || presets.none { it.id == id }) {
            return presets to resolveActiveId(presets, activeId)
        }
        val remaining = presets.filterNot { it.id == id }
        return remaining to resolveActiveId(remaining, activeId)
    }

    private fun sanitizeName(name: String): String = name.trim().ifEmpty { "Novi preset" }
}
