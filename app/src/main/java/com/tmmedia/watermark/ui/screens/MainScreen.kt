package com.tmmedia.watermark.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.core.content.ContextCompat
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tmmedia.watermark.model.PhotoOverride
import com.tmmedia.watermark.ui.MainUiState
import com.tmmedia.watermark.ui.MainViewModel
import com.tmmedia.watermark.ui.ProcessingState
import com.tmmedia.watermark.ui.components.PresetMenu
import com.tmmedia.watermark.ui.components.PreviewPane
import com.tmmedia.watermark.ui.components.ProcessingBar
import com.tmmedia.watermark.ui.components.ProcessingResultDialog
import com.tmmedia.watermark.ui.components.SettingsPanel
import com.tmmedia.watermark.ui.components.ThumbnailStrip
import com.tmmedia.watermark.ui.components.fotkeLabel

private const val MAX_PICK = 100

/** Glavni (i jedini) ekran: kartice "Pregled" i "Postavke" te donja traka za obradu. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(viewModel: MainViewModel) {

    // Android 8–9 (API 26–28): za spremanje u Pictures/TM Media treba WRITE_EXTERNAL_STORAGE.
    // Na novijim verzijama MediaStore ne traži nikakvu dozvolu.
    val startContext = LocalContext.current
    val storagePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            viewModel.startProcessing()
        } else {
            Toast.makeText(startContext, "Bez dozvole za pohranu fotke se ne mogu spremiti.", Toast.LENGTH_LONG).show()
        }
    }
    val startWithPermission: () -> Unit = {
        val needsPermission = Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            ContextCompat.checkSelfPermission(
                startContext, Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ) != PackageManager.PERMISSION_GRANTED
        if (needsPermission) {
            storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            viewModel.startProcessing()
        }
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val isRunning = state.processing is ProcessingState.Running
    val editingEnabled = !isRunning

    // Photo Picker – ne traži nikakve dozvole.
    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = MAX_PICK),
    ) { uris ->
        if (uris.isNotEmpty()) {
            takeReadPermission(context, uris)
            viewModel.addPhotos(uris)
        }
    }
    val customWatermarkPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri -> if (uri != null) viewModel.importCustomWatermark(uri) }

    val pickPhotos = {
        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text("TM Media Watermark", fontWeight = FontWeight.SemiBold, maxLines = 1)
                },
                actions = {
                    PresetMenu(
                        presets = state.presets,
                        activePresetId = state.activePresetId,
                        enabled = editingEnabled,
                        onSelect = viewModel::selectPreset,
                        onCreate = viewModel::createPreset,
                        onRename = viewModel::renamePreset,
                        onDelete = viewModel::deletePreset,
                    )
                    if (state.photos.isNotEmpty()) {
                        IconButton(onClick = { confirmClear = true }, enabled = editingEnabled) {
                            Icon(Icons.Filled.DeleteSweep, contentDescription = "Ukloni sve fotke")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        bottomBar = {
            if (state.photos.isNotEmpty()) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 2.dp) {
                    ProcessingBar(
                        processing = state.processing,
                        photoCount = state.photos.size,
                        onStart = startWithPermission,
                        onCancel = viewModel::cancelProcessing,
                        modifier = Modifier.navigationBarsPadding(),
                    )
                }
            }
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            PrimaryTabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.background,
            ) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Pregled") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Postavke") })
            }
            when (selectedTab) {
                0 -> if (state.photos.isEmpty()) {
                    EmptyState(onPick = pickPhotos, modifier = Modifier.fillMaxSize())
                } else {
                    PreviewTab(
                        state = state,
                        editingEnabled = editingEnabled,
                        viewModel = viewModel,
                        onAddMore = pickPhotos,
                    )
                }
                else -> SettingsTab(
                    state = state,
                    editingEnabled = editingEnabled,
                    viewModel = viewModel,
                    onImportCustom = {
                        customWatermarkPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                )
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Ukloniti sve fotke?") },
            text = { Text("Lista će se isprazniti. Originalne fotke ostaju netaknute.") },
            confirmButton = {
                TextButton(onClick = { viewModel.clearPhotos(); confirmClear = false }) { Text("Ukloni") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Odustani") } },
        )
    }

    ProcessingResultDialog(processing = state.processing, onDismiss = viewModel::resetResults)
}

/** Prazno stanje: velik gumb za odabir fotki. */
@Composable
private fun EmptyState(onPick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            Icons.Outlined.PhotoLibrary,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(96.dp),
        )
        Spacer(Modifier.height(20.dp))
        Text("Nema odabranih fotki", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(
            "Odaberi do $MAX_PICK fotki ili ih podijeli iz galerije u ovu aplikaciju.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(28.dp))
        Button(onClick = onPick, modifier = Modifier.height(56.dp)) {
            Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null)
            Spacer(Modifier.width(10.dp))
            Text("Odaberi fotke", style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** Kartica "Pregled": veliki pregled uživo, iznimke za trenutnu fotku i traka sličica. */
@Composable
private fun PreviewTab(
    state: MainUiState,
    editingEnabled: Boolean,
    viewModel: MainViewModel,
    onAddMore: () -> Unit,
) {
    val previewUri = state.previewUri
    val override = previewUri?.let { state.overrides[it] }

    Column(Modifier.fillMaxSize()) {
        PreviewPane(
            preview = state.preview,
            dragEnabled = editingEnabled && previewUri != null,
            onMoveWatermark = { x, y ->
                if (previewUri != null) {
                    viewModel.setOverride(previewUri, PhotoOverride(enabled = true, centerX = x, centerY = y))
                }
            },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
        )

        Text(
            "Povuci prstom za pomicanje watermarka samo na ovoj fotki",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Watermark na ovoj fotki", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Switch(
                checked = override?.enabled ?: true,
                enabled = editingEnabled && previewUri != null,
                onCheckedChange = { checked ->
                    if (previewUri != null) {
                        val updated = (override ?: PhotoOverride()).copy(enabled = checked)
                        // Ako iznimka više ništa ne mijenja, brišemo je.
                        viewModel.setOverride(previewUri, updated.takeIf { it != PhotoOverride() })
                    }
                },
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                fotkeLabel(state.photos.size),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = { previewUri?.let { viewModel.setOverride(it, null) } },
                enabled = editingEnabled && override != null,
            ) {
                Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Vrati na zadano")
            }
        }

        ThumbnailStrip(
            photos = state.photos,
            selected = previewUri,
            overrides = state.overrides,
            editingEnabled = editingEnabled,
            onSelect = viewModel::selectPreview,
            onRemove = viewModel::removePhoto,
            onAddMore = onAddMore,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 12.dp),
        )
    }
}

/** Kartica "Postavke": mali pregled pričvršćen gore, ispod pomične postavke. */
@Composable
private fun SettingsTab(
    state: MainUiState,
    editingEnabled: Boolean,
    viewModel: MainViewModel,
    onImportCustom: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        if (state.photos.isNotEmpty()) {
            PreviewPane(
                preview = state.preview,
                dragEnabled = false,
                onMoveWatermark = { _, _ -> },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
        Box(Modifier.weight(1f)) {
            SettingsPanel(
                settings = state.settings,
                enabled = editingEnabled,
                onUpdate = viewModel::updateSettings,
                onImportCustom = onImportCustom,
                onClearCustom = viewModel::clearCustomWatermark,
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
            )
        }
    }
}

/** Pokušava zadržati pristup odabranim fotkama i nakon ponovnog pokretanja (za obradu u pozadini). */
private fun takeReadPermission(context: Context, uris: List<Uri>) {
    uris.forEach { uri ->
        try {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) {
        }
    }
}
