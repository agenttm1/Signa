package com.tmmedia.watermark.ui

import android.graphics.Bitmap
import android.net.Uri
import com.tmmedia.watermark.model.PhotoOverride
import com.tmmedia.watermark.model.Preset
import com.tmmedia.watermark.model.WatermarkSettings

/** Stanje cijelog sučelja koje izlaže MainViewModel. */
data class MainUiState(
    val photos: List<Uri> = emptyList(),
    /** Ručne iznimke po fotki (ključ = Uri fotke). */
    val overrides: Map<Uri, PhotoOverride> = emptyMap(),
    /** Fotka prikazana u pregledu uživo. */
    val previewUri: Uri? = null,
    val presets: List<Preset> = emptyList(),
    val activePresetId: String? = null,
    val settings: WatermarkSettings = WatermarkSettings(),
    val preview: PreviewState = PreviewState(),
    val processing: ProcessingState = ProcessingState.Idle,
)

/** Pregled uživo: smanjena verzija fotke s već nacrtanim watermarkom. */
data class PreviewState(
    val bitmap: Bitmap? = null,
    val loading: Boolean = false,
    val error: String? = null,
)

sealed interface ProcessingState {
    data object Idle : ProcessingState
    data class Running(val done: Int, val total: Int) : ProcessingState
    data class Finished(val outputUris: List<Uri>, val failedCount: Int) : ProcessingState
    data class Failed(val message: String) : ProcessingState
}
