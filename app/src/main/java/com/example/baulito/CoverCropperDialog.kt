package com.example.baulito

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
fun CoverCropperDialog(
    imageUri: Uri,
    onDismiss: () -> Unit,
    onCropConfirmed: (Bitmap) -> Unit
) {
    val context = LocalContext.current
    var sourceBitmap by remember(imageUri) { mutableStateOf<Bitmap?>(null) }
    var frameSize by remember { mutableStateOf(IntSize.Zero) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(imageUri) {
        sourceBitmap = loadScaledBitmapFromUri(context, imageUri, 1400)
        scale = 1f
        offset = Offset.Zero
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .wrapContentHeight()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Crop,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Ajustar carátula",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Black
                        )
                    }

                    IconButton(onClick = {
                        scale = 1f
                        offset = Offset.Zero
                    }) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = "Restablecer")
                    }
                }

                Text(
                    text = "Pellizca para hacer zoom y arrastra para encuadrar",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp)
                )

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary),
                    color = Color.Black,
                    modifier = Modifier
                        .width(230.dp)
                        .aspectRatio(0.68f)
                        .clip(RoundedCornerShape(20.dp))
                        .onSizeChanged { frameSize = it }
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val newScale = (scale * zoom).coerceIn(1f, 4.5f)
                                scale = newScale
                                val maxOffsetX = (frameSize.width * (newScale - 1f)) / 2f
                                val maxOffsetY = (frameSize.height * (newScale - 1f)) / 2f
                                offset = Offset(
                                    x = (offset.x + pan.x).coerceIn(-maxOffsetX, maxOffsetX),
                                    y = (offset.y + pan.y).coerceIn(-maxOffsetY, maxOffsetY)
                                )
                            }
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        val bmp = sourceBitmap
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Vista previa de recorte",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer(
                                        scaleX = scale,
                                        scaleY = scale,
                                        translationX = offset.x,
                                        translationY = offset.y
                                    )
                            )
                        } else {
                            CircularProgressIndicator()
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)
                ) {
                    TextButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Cancelar")
                    }

                    Button(
                        onClick = {
                            val bmp = sourceBitmap
                            if (bmp != null && frameSize.width > 0 && frameSize.height > 0) {
                                val cropped = cropVisibleRegion(bmp, frameSize, scale, offset)
                                onCropConfirmed(cropped)
                            }
                        },
                        enabled = sourceBitmap != null,
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text("Guardar carátula")
                    }
                }
            }
        }
    }
}

private suspend fun loadScaledBitmapFromUri(
    context: Context,
    uri: Uri,
    maxDimension: Int
): Bitmap? = withContext(Dispatchers.IO) {
    try {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        }
        val largestSide = max(options.outWidth, options.outHeight)
        var sampleSize = 1
        while (largestSide / sampleSize > maxDimension) {
            sampleSize *= 2
        }
        val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOptions)
        }
    } catch (e: Exception) {
        e.printStackTrace()
        null
    }
}

private fun cropVisibleRegion(
    source: Bitmap,
    frameSize: IntSize,
    userScale: Float,
    userOffset: Offset
): Bitmap {
    val frameW = frameSize.width.toFloat()
    val frameH = frameSize.height.toFloat()

    val baseScale = max(frameW / source.width.toFloat(), frameH / source.height.toFloat())
    val totalScale = baseScale * userScale

    val drawnW = source.width * totalScale
    val drawnH = source.height * totalScale

    val leftInFrame = (frameW - drawnW) / 2f + userOffset.x
    val topInFrame = (frameH - drawnH) / 2f + userOffset.y

    val cropX = ((-leftInFrame) / totalScale).roundToInt().coerceIn(0, source.width - 1)
    val cropY = ((-topInFrame) / totalScale).roundToInt().coerceIn(0, source.height - 1)
    val cropW = (frameW / totalScale).roundToInt().coerceIn(1, source.width - cropX)
    val cropH = (frameH / totalScale).roundToInt().coerceIn(1, source.height - cropY)

    val cropped = Bitmap.createBitmap(source, cropX, cropY, cropW, cropH)
    val finalW = 480
    val finalH = (finalW * (frameH / frameW)).roundToInt()
    return Bitmap.createScaledBitmap(cropped, finalW, finalH, true)
}