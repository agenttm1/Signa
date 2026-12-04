package com.tmmedia.watermark.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.tmmedia.watermark.ui.PreviewState

/**
 * Pregled uživo s već nacrtanim watermarkom.
 * Povlačenjem ili dodirom prsta korisnik postavlja središte watermarka samo za ovu fotku;
 * [onMoveWatermark] prima normalizirane koordinate (0..1) unutar stvarno prikazane slike.
 */
@Composable
fun PreviewPane(
    preview: PreviewState,
    dragEnabled: Boolean,
    onMoveWatermark: (x: Float, y: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    // Trenutni položaj prsta tijekom povlačenja (za vizualnu povratnu informaciju).
    var dragPoint by remember { mutableStateOf<Offset?>(null) }
    val bitmap = preview.bitmap
    val currentBitmap by rememberUpdatedState(bitmap)
    val currentOnMove by rememberUpdatedState(onMoveWatermark)

    /** Pretvara dodir u normalizirane koordinate slike (uzima u obzir crne rubove kod ContentScale.Fit). */
    fun toNormalized(pos: Offset): Offset? {
        val bmp = currentBitmap ?: return null
        val rect = displayedImageRect(bmp, containerSize) ?: return null
        val x = ((pos.x - rect.left) / rect.width).coerceIn(0f, 1f)
        val y = ((pos.y - rect.top) / rect.height).coerceIn(0f, 1f)
        return Offset(x, y)
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.Black)
            .onSizeChanged { containerSize = it }
            .then(
                if (dragEnabled) {
                    Modifier
                        .pointerInput(Unit) {
                            detectTapGestures { pos ->
                                toNormalized(pos)?.let { currentOnMove(it.x, it.y) }
                            }
                        }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { pos -> dragPoint = pos },
                                onDrag = { change, _ ->
                                    change.consume()
                                    dragPoint = change.position
                                    // ViewModel radi debounce, pa smijemo javljati i tijekom povlačenja.
                                    toNormalized(change.position)?.let { currentOnMove(it.x, it.y) }
                                },
                                onDragEnd = {
                                    dragPoint?.let { p -> toNormalized(p)?.let { currentOnMove(it.x, it.y) } }
                                    dragPoint = null
                                },
                                onDragCancel = { dragPoint = null },
                            )
                        }
                } else Modifier,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
            Image(
                bitmap = imageBitmap,
                contentDescription = "Pregled s watermarkom",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Krug ispod prsta dok se watermark povlači.
        dragPoint?.let { p ->
            val ring = MaterialTheme.colorScheme.primary
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(color = ring, radius = 28.dp.toPx(), center = p, style = Stroke(width = 2.dp.toPx()))
                drawCircle(color = ring.copy(alpha = 0.25f), radius = 28.dp.toPx(), center = p)
            }
        }

        if (preview.loading) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        }

        if (preview.error != null && !preview.loading) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .background(Color(0xCC000000), RoundedCornerShape(8.dp))
                    .padding(16.dp),
            ) {
                Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                Text(
                    text = preview.error,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/** Pravokutnik u kojem je slika stvarno iscrtana unutar spremnika (ContentScale.Fit, centrirano). */
private fun displayedImageRect(bitmap: Bitmap, container: IntSize): Rect? {
    if (container.width == 0 || container.height == 0 || bitmap.width == 0 || bitmap.height == 0) return null
    val scale = minOf(container.width.toFloat() / bitmap.width, container.height.toFloat() / bitmap.height)
    val w = bitmap.width * scale
    val h = bitmap.height * scale
    val left = (container.width - w) / 2f
    val top = (container.height - h) / 2f
    return Rect(left, top, left + w, top + h)
}
