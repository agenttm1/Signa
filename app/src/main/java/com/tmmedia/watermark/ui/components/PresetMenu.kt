package com.tmmedia.watermark.ui.components

import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tmmedia.watermark.model.Preset

private enum class PresetDialog { NONE, CREATE, RENAME, DELETE }

/**
 * Gumb u traci s imenom aktivnog preseta i padajućim izbornikom:
 * odabir preseta, novi preset, preimenovanje i brisanje.
 */
@Composable
fun PresetMenu(
    presets: List<Preset>,
    activePresetId: String?,
    enabled: Boolean,
    onSelect: (String) -> Unit,
    onCreate: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    var dialog by rememberSaveable { mutableStateOf(PresetDialog.NONE) }
    val active = presets.firstOrNull { it.id == activePresetId }

    Box {
        TextButton(onClick = { expanded = true }, enabled = enabled) {
            Text(
                text = active?.name ?: "Preset",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 120.dp),
            )
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            presets.forEach { preset ->
                DropdownMenuItem(
                    text = { Text(preset.name) },
                    onClick = {
                        expanded = false
                        onSelect(preset.id)
                    },
                    trailingIcon = {
                        if (preset.id == activePresetId) {
                            Icon(Icons.Filled.Check, contentDescription = "Aktivan", tint = MaterialTheme.colorScheme.primary)
                        }
                    },
                )
            }
            if (presets.isNotEmpty()) HorizontalDivider()
            DropdownMenuItem(
                text = { Text("Novi preset…") },
                leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null) },
                onClick = { expanded = false; dialog = PresetDialog.CREATE },
            )
            DropdownMenuItem(
                text = { Text("Preimenuj") },
                leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                enabled = active != null,
                onClick = { expanded = false; dialog = PresetDialog.RENAME },
            )
            DropdownMenuItem(
                text = { Text("Obriši") },
                leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                // Zadnji preset se ne može obrisati.
                enabled = active != null && presets.size > 1,
                onClick = { expanded = false; dialog = PresetDialog.DELETE },
            )
        }
    }

    when (dialog) {
        PresetDialog.CREATE -> NameDialog(
            title = "Novi preset",
            confirmText = "Spremi",
            initial = "",
            onConfirm = { onCreate(it); dialog = PresetDialog.NONE },
            onDismiss = { dialog = PresetDialog.NONE },
        )
        PresetDialog.RENAME -> if (active != null) NameDialog(
            title = "Preimenuj preset",
            confirmText = "Preimenuj",
            initial = active.name,
            onConfirm = { onRename(active.id, it); dialog = PresetDialog.NONE },
            onDismiss = { dialog = PresetDialog.NONE },
        )
        PresetDialog.DELETE -> if (active != null) AlertDialog(
            onDismissRequest = { dialog = PresetDialog.NONE },
            title = { Text("Obriši preset?") },
            text = { Text("Preset \"${active.name}\" bit će trajno obrisan.") },
            confirmButton = {
                TextButton(onClick = { onDelete(active.id); dialog = PresetDialog.NONE }) {
                    Text("Obriši", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { dialog = PresetDialog.NONE }) { Text("Odustani") } },
        )
        PresetDialog.NONE -> Unit
    }
}

/** Dijalog za unos imena preseta. */
@Composable
private fun NameDialog(
    title: String,
    confirmText: String,
    initial: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(40) },
                label = { Text("Ime") },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name.trim()) }, enabled = name.isNotBlank()) { Text(confirmText) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Odustani") } },
    )
}
