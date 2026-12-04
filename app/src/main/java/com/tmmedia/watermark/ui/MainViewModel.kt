package com.tmmedia.watermark.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import com.tmmedia.watermark.data.CustomWatermarkStore
import com.tmmedia.watermark.data.PresetRepository
import com.tmmedia.watermark.model.PhotoOverride
import com.tmmedia.watermark.model.WatermarkSettings
import com.tmmedia.watermark.processing.ImageProcessor
import com.tmmedia.watermark.processing.WatermarkAssets
import com.tmmedia.watermark.work.WatermarkJobs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app get() = getApplication<Application>()
    private val repository = PresetRepository(application)
    private val customWatermarkStore = CustomWatermarkStore(application)

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    /**
     * Zadnja lokalna izmjena postavki koja još nije potvrđena iz DataStorea.
     * Dok postoji, ima prednost pred vrijednošću iz spremišta, da slideri ne "skaču"
     * natrag na starije vrijednosti tijekom brzog povlačenja.
     */
    private val pendingSettingsWrite = MutableStateFlow<PendingWrite?>(null)

    /** Povećava se kad se promijeni sadržaj datoteke watermarka (ista putanja, nova slika). */
    private val assetsVersion = MutableStateFlow(0)

    private val assetsMutex = Mutex()
    private var cachedAssets: CachedAssets? = null

    /** ID zadnjeg viđenog posla u WorkManageru. */
    private var lastWorkId: UUID? = null

    /** ID završenog posla čiji je rezultat korisnik već zatvorio (ne prikazuje se ponovno). */
    private var dismissedWorkId: UUID? = null

    init {
        observePresets()
        persistSettingsWrites()
        observeProcessing()
        renderPreviews()
    }

    // ---------------------------------------------------------------- fotke

    fun addPhotos(uris: List<Uri>) {
        val current = _uiState.value.photos
        val newUris = uris.distinct().filterNot { it in current }
        if (newUris.isEmpty()) return
        _uiState.update { state ->
            state.copy(
                photos = state.photos + newUris,
                previewUri = state.previewUri ?: newUris.first(),
            )
        }
        viewModelScope.launch(Dispatchers.IO) { newUris.forEach(::takeReadPermission) }
    }

    fun removePhoto(uri: Uri) {
        _uiState.update { state ->
            val photos = state.photos - uri
            state.copy(
                photos = photos,
                overrides = state.overrides - uri,
                previewUri = if (state.previewUri == uri) nextPreview(state.photos, uri) else state.previewUri,
            )
        }
        releaseReadPermissions(listOf(uri))
    }

    fun clearPhotos() {
        val removed = _uiState.value.photos
        _uiState.update { it.copy(photos = emptyList(), overrides = emptyMap(), previewUri = null) }
        releaseReadPermissions(removed)
    }

    fun selectPreview(uri: Uri) {
        if (uri in _uiState.value.photos) _uiState.update { it.copy(previewUri = uri) }
    }

    fun setOverride(uri: Uri, override: PhotoOverride?) {
        _uiState.update { state ->
            val overrides = if (override == null) state.overrides - uri else state.overrides + (uri to override)
            state.copy(overrides = overrides)
        }
    }

    // ------------------------------------------------------ postavke i preseti

    fun updateSettings(transform: (WatermarkSettings) -> WatermarkSettings) {
        val state = _uiState.value
        val presetId = state.activePresetId ?: return
        val newSettings = transform(state.settings)
        if (newSettings == state.settings) return
        _uiState.update { it.copy(settings = newSettings) }
        pendingSettingsWrite.value = PendingWrite(presetId, newSettings)
    }

    fun selectPreset(id: String) {
        viewModelScope.launch { repository.selectPreset(id) }
    }

    fun createPreset(name: String) {
        val settings = _uiState.value.settings
        viewModelScope.launch { repository.createPreset(name, settings) }
    }

    fun renamePreset(id: String, name: String) {
        viewModelScope.launch { repository.renamePreset(id, name) }
    }

    fun deletePreset(id: String) {
        viewModelScope.launch { repository.deletePreset(id) }
    }

    fun importCustomWatermark(uri: Uri) {
        viewModelScope.launch {
            try {
                val path = customWatermarkStore.import(uri)
                updateSettings { it.copy(customWatermarkPath = path) }
                assetsVersion.update { it + 1 }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Uvoz watermarka nije uspio", e)
                // MainUiState nema zasebno polje za poruke, pa grešku prikazujemo u pregledu.
                _uiState.update { it.copy(preview = it.preview.copy(error = "Watermark nije moguće uvesti. Odaberite PNG sliku.")) }
            }
        }
    }

    fun clearCustomWatermark() {
        val path = _uiState.value.settings.customWatermarkPath ?: return
        updateSettings { it.copy(customWatermarkPath = null) }
        viewModelScope.launch {
            // Čekamo da se izmjena upiše, pa datoteku brišemo samo ako je više ne koristi nijedan preset.
            pendingSettingsWrite.first { it == null }
            val stillUsed = repository.presets.first().any { it.settings.customWatermarkPath == path }
            if (!stillUsed) {
                customWatermarkStore.clear()
                assetsVersion.update { it + 1 }
            }
        }
    }

    // ---------------------------------------------------------------- obrada

    fun startProcessing() {
        val state = _uiState.value
        if (state.photos.isEmpty() || state.processing is ProcessingState.Running) return
        dismissedWorkId = lastWorkId
        _uiState.update { it.copy(processing = ProcessingState.Running(done = 0, total = state.photos.size)) }
        viewModelScope.launch {
            try {
                WatermarkJobs.enqueue(app, state.photos, state.overrides, state.settings)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Pokretanje obrade nije uspjelo", e)
                _uiState.update { it.copy(processing = ProcessingState.Failed("Obradu nije moguće pokrenuti")) }
            }
        }
    }

    fun cancelProcessing() {
        WatermarkJobs.cancel(app)
    }

    fun resetResults() {
        val processing = _uiState.value.processing
        if (processing !is ProcessingState.Finished && processing !is ProcessingState.Failed) return
        dismissedWorkId = lastWorkId
        _uiState.update { it.copy(processing = ProcessingState.Idle) }
        viewModelScope.launch { WatermarkJobs.clearFinished(app) }
    }

    // ------------------------------------------------------- interni tokovi

    private fun observePresets() {
        viewModelScope.launch {
            combine(repository.presets, repository.activePresetId, pendingSettingsWrite) { presets, activeId, pending ->
                val stored = presets.firstOrNull { it.id == activeId }?.settings ?: WatermarkSettings()
                val settings = if (pending != null && pending.presetId == activeId) pending.settings else stored
                Triple(presets, activeId, settings)
            }.collect { (presets, activeId, settings) ->
                _uiState.update { it.copy(presets = presets, activePresetId = activeId, settings = settings) }
            }
        }
    }

    /** Upisuje izmjene postavki redom; međuvrijednosti brzog povlačenja slidera se preskaču. */
    private fun persistSettingsWrites() {
        viewModelScope.launch {
            pendingSettingsWrite.filterNotNull().conflate().collect { write ->
                try {
                    repository.updatePresetSettings(write.presetId) { write.settings }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Spremanje postavki nije uspjelo", e)
                }
                // Očisti samo ako u međuvremenu nije stigla novija izmjena.
                pendingSettingsWrite.compareAndSet(write, null)
            }
        }
    }

    private fun observeProcessing() {
        viewModelScope.launch {
            WatermarkJobs.observe(app)
                .map(::pickRelevant)
                .distinctUntilChanged()
                .collectLatest { info ->
                    val state = toProcessingState(info) ?: return@collectLatest
                    _uiState.update { it.copy(processing = state) }
                }
        }
    }

    /** Ako ih ima više, bitan je posao koji još traje, inače zadnji završeni. */
    private fun pickRelevant(infos: List<WorkInfo>): WorkInfo? =
        infos.firstOrNull { !it.state.isFinished } ?: infos.lastOrNull()

    /**
     * Vraća null kad stanje ne treba mijenjati: nakon startProcessing posao možda još
     * nije upisan, pa zadržavamo optimistični Running umjesto starog rezultata.
     */
    private suspend fun toProcessingState(info: WorkInfo?): ProcessingState? {
        val waitingForNewJob = _uiState.value.processing is ProcessingState.Running
        if (info == null || (info.state.isFinished && info.id == dismissedWorkId)) {
            return if (waitingForNewJob) null else ProcessingState.Idle
        }
        lastWorkId = info.id
        return when (info.state) {
            WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED, WorkInfo.State.RUNNING -> {
                val progress = WatermarkJobs.progressOf(info)
                ProcessingState.Running(done = progress.done, total = progress.total)
            }
            WorkInfo.State.SUCCEEDED -> {
                val result = WatermarkJobs.readResult(info.outputData)
                ProcessingState.Finished(result.outputUris.map(Uri::parse), result.failedCount)
            }
            WorkInfo.State.FAILED ->
                ProcessingState.Failed(WatermarkJobs.errorOf(info.outputData) ?: "Obrada nije uspjela")
            WorkInfo.State.CANCELLED -> ProcessingState.Idle
        }
    }

    @OptIn(FlowPreview::class)
    private fun renderPreviews() {
        viewModelScope.launch {
            combine(_uiState, assetsVersion) { state, version ->
                state.previewUri?.let { uri ->
                    PreviewRequest(uri, state.settings, state.overrides[uri], version)
                }
            }
                .distinctUntilChanged()
                .debounce(PREVIEW_DEBOUNCE_MS)
                .collectLatest(::render)
        }
    }

    private suspend fun render(request: PreviewRequest?) {
        if (request == null) {
            _uiState.update { it.copy(preview = PreviewState()) }
            return
        }
        // Stari pregled ostaje vidljiv dok se računa novi.
        _uiState.update { it.copy(preview = it.preview.copy(loading = true, error = null)) }
        try {
            val bitmap = withContext(Dispatchers.Default) {
                val assets = assetsFor(request.settings.customWatermarkPath)
                ImageProcessor.renderPreview(
                    context = app,
                    source = request.uri,
                    settings = request.settings,
                    override = request.override,
                    assets = assets,
                    maxDimension = PREVIEW_MAX_DIMENSION,
                )
            }
            _uiState.update { it.copy(preview = PreviewState(bitmap = bitmap)) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Pregled nije uspio", e)
            _uiState.update { it.copy(preview = PreviewState(error = "Pregled nije moguće prikazati")) }
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "Nedovoljno memorije za pregled", e)
            _uiState.update { it.copy(preview = PreviewState(error = "Fotka je prevelika za pregled")) }
        }
    }

    /**
     * Vraća keširane watermark bitmape; ponovno ih učitava samo kad se promijeni
     * datoteka vlastitog watermarka. Stari se recikliraju – sigurno je jer collectLatest
     * čeka da prethodni render završi prije pokretanja novoga.
     */
    private suspend fun assetsFor(customPath: String?): WatermarkAssets = assetsMutex.withLock {
        val key = AssetsKey(customPath, customPath?.let { File(it).lastModified() })
        cachedAssets?.takeIf { it.key == key }?.let { return@withLock it.assets }
        val loaded = withContext(Dispatchers.IO) { WatermarkAssets.load(app, customPath) }
        cachedAssets?.assets?.recycle()
        cachedAssets = CachedAssets(key, loaded)
        loaded
    }

    // ------------------------------------------------- dozvole za Uri-je

    /** Uri-ji iz "Podijeli" mogu izgubiti dozvolu; trajna dozvola gdje je moguće. */
    private fun takeReadPermission(uri: Uri) {
        try {
            app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: SecurityException) {
            // Pružatelj ne nudi trajnu dozvolu; privremena vrijedi dok aplikacija radi.
        }
    }

    /** Oslobađa trajne dozvole (ograničen broj po aplikaciji), osim dok obrada traje. */
    private fun releaseReadPermissions(uris: List<Uri>) {
        if (uris.isEmpty() || _uiState.value.processing is ProcessingState.Running) return
        viewModelScope.launch(Dispatchers.IO) {
            val persisted = app.contentResolver.persistedUriPermissions.map { it.uri }.toSet()
            uris.filter { it in persisted }.forEach { uri ->
                try {
                    app.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (e: SecurityException) {
                    // Dozvola je već nestala.
                }
            }
        }
    }

    private fun nextPreview(photos: List<Uri>, removed: Uri): Uri? {
        val index = photos.indexOf(removed)
        val remaining = photos - removed
        return remaining.getOrNull(index) ?: remaining.lastOrNull()
    }

    // Bitmape pregleda i keširani watermark ne recikliramo ručno: render možda još
    // završava na pozadinskoj niti, a od Androida 8 GC sam oslobađa memoriju bitmapa.

    private data class PendingWrite(val presetId: String, val settings: WatermarkSettings)

    private data class PreviewRequest(
        val uri: Uri,
        val settings: WatermarkSettings,
        val override: PhotoOverride?,
        val assetsVersion: Int,
    )

    private data class AssetsKey(val path: String?, val lastModified: Long?)

    private class CachedAssets(val key: AssetsKey, val assets: WatermarkAssets)

    private companion object {
        const val TAG = "MainViewModel"
        const val PREVIEW_DEBOUNCE_MS = 150L
        const val PREVIEW_MAX_DIMENSION = 1600
    }
}
