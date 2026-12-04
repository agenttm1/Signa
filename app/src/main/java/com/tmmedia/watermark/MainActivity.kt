package com.tmmedia.watermark

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tmmedia.watermark.ui.MainViewModel
import com.tmmedia.watermark.ui.screens.MainScreen
import com.tmmedia.watermark.ui.theme.TmWatermarkTheme

class MainActivity : ComponentActivity() {

    // Isti ViewModel koji dobiva viewModel() unutar Compose-a (vezan uz ovu aktivnost).
    private val activityViewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Fotke podijeljene iz galerije – samo pri prvom pokretanju, ne nakon rotacije.
        if (savedInstanceState == null) handleShareIntent(intent)

        setContent {
            TmWatermarkTheme {
                val vm: MainViewModel = viewModel()
                NotificationPermissionRequest()
                MainScreen(viewModel = vm)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
    }

    /** Izvlači Uri-je fotki iz ACTION_SEND / ACTION_SEND_MULTIPLE i dodaje ih u listu. */
    private fun handleShareIntent(intent: Intent?) {
        if (intent == null) return
        val uris: List<Uri> = when (intent.action) {
            Intent.ACTION_SEND ->
                listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE ->
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    .orEmpty()
            else -> emptyList()
        }
        if (uris.isEmpty()) return
        uris.forEach { uri ->
            // Trajna dozvola uglavnom nije dostupna za dijeljene Uri-je – pokušamo, ali ne smeta ako ne uspije.
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {
            }
        }
        activityViewModel.addPhotos(uris)
        // Označi intent kao obrađen da se fotke ne dodaju ponovno.
        intent.action = null
    }
}

/** Jednokratno traži dozvolu za obavijesti (API 33+). Ne blokira rad aplikacije. */
@Composable
private fun NotificationPermissionRequest() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    var asked by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted && !asked) {
            asked = true
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
