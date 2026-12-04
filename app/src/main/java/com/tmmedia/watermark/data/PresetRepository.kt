package com.tmmedia.watermark.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.tmmedia.watermark.model.Preset
import com.tmmedia.watermark.model.WatermarkSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

/** Jedina instanca DataStorea u aplikaciji (smije se definirati samo jednom). */
private val Context.tmDataStore: DataStore<Preferences> by preferencesDataStore(name = "tm_settings")

/**
 * Spremište preseta u Preferences DataStoreu. Preseti se čuvaju kao JSON popis,
 * a uz njih i ID aktivnog preseta. Pri prvom pokretanju se koriste početni preseti
 * koji se trajno upisuju kod prve izmjene.
 */
class PresetRepository(context: Context) {

    private val dataStore = context.applicationContext.tmDataStore

    private val safeData: Flow<Preferences> = dataStore.data.catch { e ->
        // Oštećena datoteka ili I/O greška: nastavljamo s početnim vrijednostima.
        if (e is IOException) emit(emptyPreferences()) else throw e
    }

    val presets: Flow<List<Preset>> = safeData
        .map { PresetCodec.decode(it[KEY_PRESETS]) }
        .distinctUntilChanged()

    val activePresetId: Flow<String?> = safeData
        .map { PresetCodec.resolveActiveId(PresetCodec.decode(it[KEY_PRESETS]), it[KEY_ACTIVE_ID]) }
        .distinctUntilChanged()

    /** Mijenja postavke aktivnog preseta. */
    suspend fun updateActiveSettings(transform: (WatermarkSettings) -> WatermarkSettings) {
        editPresets { presets, activeId ->
            val id = activeId ?: return@editPresets presets to null
            PresetCodec.updateSettings(presets, id, transform) to id
        }
    }

    /** Mijenja postavke točno određenog preseta (bez obzira koji je trenutno aktivan). */
    suspend fun updatePresetSettings(id: String, transform: (WatermarkSettings) -> WatermarkSettings) {
        editPresets { presets, activeId -> PresetCodec.updateSettings(presets, id, transform) to activeId }
    }

    suspend fun selectPreset(id: String) {
        editPresets { presets, activeId ->
            presets to (presets.firstOrNull { it.id == id }?.id ?: activeId)
        }
    }

    /** Stvara novi preset na temelju danih postavki i odmah ga čini aktivnim. */
    suspend fun createPreset(name: String, basedOn: WatermarkSettings): Preset {
        val preset = PresetCodec.newPreset(name, basedOn)
        editPresets { presets, _ -> (presets + preset) to preset.id }
        return preset
    }

    suspend fun renamePreset(id: String, name: String) {
        editPresets { presets, activeId -> PresetCodec.rename(presets, id, name) to activeId }
    }

    suspend fun deletePreset(id: String) {
        editPresets { presets, activeId -> PresetCodec.delete(presets, activeId, id) }
    }

    /** Atomično čita, mijenja i zapisuje popis preseta i aktivni ID. */
    private suspend fun editPresets(
        change: (presets: List<Preset>, activeId: String?) -> Pair<List<Preset>, String?>,
    ) {
        dataStore.edit { prefs ->
            val presets = PresetCodec.decode(prefs[KEY_PRESETS])
            val activeId = PresetCodec.resolveActiveId(presets, prefs[KEY_ACTIVE_ID])
            val (newPresets, newActiveId) = change(presets, activeId)
            prefs.write(newPresets, PresetCodec.resolveActiveId(newPresets, newActiveId))
        }
    }

    private fun MutablePreferences.write(presets: List<Preset>, activeId: String?) {
        this[KEY_PRESETS] = PresetCodec.encode(presets)
        if (activeId != null) this[KEY_ACTIVE_ID] = activeId else remove(KEY_ACTIVE_ID)
    }

    private companion object {
        val KEY_PRESETS = stringPreferencesKey("presets_json")
        val KEY_ACTIVE_ID = stringPreferencesKey("active_preset_id")
    }
}
