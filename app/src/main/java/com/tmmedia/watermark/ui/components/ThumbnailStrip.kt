package com.tmmedia.watermark.ui.components

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.tmmedia.watermark.model.PhotoOverride

private val ThumbSize = 72.dp

/**
 * Vodoravna traka sličica. Dodir = pregled te fotke, dugi pritisak ili × = ukloni.
 * Značka u kutu označava fotku s ručnom iznimkom (pomaknut ili isključen watermark).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ThumbnailStrip(
    photos: List<Uri>,
    selected: Uri?,
    overrides: Map<Uri, PhotoOverride>,
    editingEnabled: Boolean,
    onSelect: (Uri) -> Unit,
    onRemove: (Uri) -> Unit,
    onAddMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    LazyRow(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "add") {
            OutlinedCard(
                onClick = onAddMore,
                enabled = editingEnabled,
                modifier = Modifier.size(ThumbSize),
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.AddPhotoAlternate, contentDescription = "Dodaj fotke")
                }
            }
        }
        items(photos, key = { it.toString() }) { uri ->
            val isSelected = uri == selected
            val override = overrides[uri]
            Box(
                modifier = Modifier
                    .size(ThumbSize)
                    .clip(RoundedCornerShape(10.dp))
                    .border(
                        BorderStroke(
                            if (isSelected) 3.dp else 1.dp,
                            if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        ),
                        RoundedCornerShape(10.dp),
                    )
                    .combinedClickable(
                        onClick = { onSelect(uri) },
                        onLongClick = { if (editingEnabled) onRemove(uri) },
                        onLongClickLabel = "Ukloni fotku",
                    ),
            ) {
                AsyncImage(
                    // Mala sličica (256 px) da se ne troši memorija na pune rezolucije.
                    model = ImageRequest.Builder(context)
                        .data(uri)
                        .size(256)
                        .crossfade(true)
                        .build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                if (override != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(4.dp)
                            .size(20.dp)
                            .background(MaterialTheme.colorScheme.primary, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (!override.enabled) Icons.Filled.VisibilityOff else Icons.Filled.OpenWith,
                            contentDescription = if (!override.enabled) "Bez watermarka" else "Pomaknut watermark",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
                if (editingEnabled) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(3.dp)
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(Color(0xB3000000))
                            .clickable { onRemove(uri) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = "Ukloni fotku",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }
    }
}
