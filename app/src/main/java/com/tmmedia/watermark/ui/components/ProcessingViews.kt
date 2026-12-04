package com.tmmedia.watermark.ui.components

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tmmedia.watermark.ui.ProcessingState

/**
 * Donja traka: gumb "Obradi N fotki" ili napredak obrade s gumbom "Odustani".
 */
@Composable
fun ProcessingBar(
    processing: ProcessingState,
    photoCount: Int,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        if (processing is ProcessingState.Running) {
            val progress = if (processing.total > 0) processing.done.toFloat() / processing.total else 0f
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Obrađujem ${processing.done} / ${processing.total}",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(onClick = onCancel) { Text("Odustani") }
            }
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        } else {
            Button(
                onClick = onStart,
                enabled = photoCount > 0,
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) {
                Icon(Icons.Filled.AutoFixHigh, contentDescription = null)
                Spacer(Modifier.width(10.dp))
                Text(
                    "Obradi ${fotkeLabel(photoCount, accusative = true)}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

/** Dijalozi za završetak ili grešku obrade. */
@Composable
fun ProcessingResultDialog(processing: ProcessingState, onDismiss: () -> Unit) {
    val context = LocalContext.current
    when (processing) {
        is ProcessingState.Finished -> {
            val saved = processing.outputUris.size
            AlertDialog(
                onDismissRequest = onDismiss,
                icon = { Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                title = { Text("Gotovo!") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Spremljeno ${fotkeLabel(saved)} u Pictures/TM Media")
                        if (processing.failedCount > 0) {
                            Text(
                                "Nije uspjelo: ${fotkeLabel(processing.failedCount)}",
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                },
                confirmButton = { TextButton(onClick = onDismiss) { Text("U redu") } },
                dismissButton = if (saved > 0) {
                    {
                        TextButton(onClick = { shareImages(context, processing.outputUris) }) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Podijeli")
                        }
                    }
                } else null,
            )
        }
        is ProcessingState.Failed -> AlertDialog(
            onDismissRequest = onDismiss,
            icon = { Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Obrada nije uspjela") },
            text = { Text(processing.message) },
            confirmButton = { TextButton(onClick = onDismiss) { Text("U redu") } },
        )
        else -> Unit
    }
}

/** Otvara Androidov izbornik za dijeljenje s obrađenim fotkama (npr. Instagram). */
private fun shareImages(context: Context, uris: List<Uri>) {
    if (uris.isEmpty()) return
    val intent = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.first())
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
    }.apply {
        type = "image/*"
        // ClipData osigurava da se dozvola za čitanje prenese na sve odabrane fotke.
        clipData = ClipData.newRawUri(null, uris.first()).also { clip ->
            uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
        }
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(intent, "Podijeli fotke").apply {
        if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(chooser)
}
