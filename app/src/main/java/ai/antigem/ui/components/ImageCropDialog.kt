package ai.antigem.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private enum class CropAspect(val label: String, val ratio: Float?) {
    FREE("Free", null),
    SQUARE("1:1", 1f),
    FOUR_THREE("4:3", 4f / 3f),
    SIXTEEN_NINE("16:9", 16f / 9f)
}

private enum class DragHandle { NONE, MOVE, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

@Composable
fun ImageCropDialog(
    imageSource: String,
    onCropped: (Uri) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var bitmap by remember(imageSource) { mutableStateOf<Bitmap?>(null) }
    var loadError by remember(imageSource) { mutableStateOf<String?>(null) }
    var aspect by remember { mutableStateOf(CropAspect.FREE) }
    var saving by remember { mutableStateOf(false) }

    // Normalized crop rect [0f..1f] relative to the displayed image bounds
    var normLeft by remember { mutableFloatStateOf(0.08f) }
    var normTop by remember { mutableFloatStateOf(0.08f) }
    var normRight by remember { mutableFloatStateOf(0.92f) }
    var normBottom by remember { mutableFloatStateOf(0.92f) }

    LaunchedEffect(imageSource) {
        loadError = null
        bitmap = withContext(Dispatchers.IO) { loadBitmap(context, imageSource) }
        if (bitmap == null) loadError = "Unable to decode image"
    }

    Dialog(
        onDismissRequest = { if (!saving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xFF0E0F12)
        ) {
            Column(modifier = Modifier.fillMaxSize().systemBarsPadding()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = onDismiss, enabled = !saving) {
                        Icon(Icons.Outlined.Close, contentDescription = "Close", tint = Color.White)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Outlined.Crop, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Text("Crop image", color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                    IconButton(
                        onClick = {
                            normLeft = 0.05f; normTop = 0.05f; normRight = 0.95f; normBottom = 0.95f
                            aspect = CropAspect.FREE
                        },
                        enabled = !saving
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Reset", tint = Color.White)
                    }
                }

                BoxWithConstraints(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = bitmap
                    if (loadError != null) {
                        Text(loadError!!, color = MaterialTheme.colorScheme.error)
                    } else if (bmp == null) {
                        CircularProgressIndicator(color = Color.White)
                    } else {
                        val boxW = constraints.maxWidth.toFloat()
                        val boxH = constraints.maxHeight.toFloat()
                        val scale = min(boxW / bmp.width.toFloat(), boxH / bmp.height.toFloat())
                        val imgW = bmp.width * scale
                        val imgH = bmp.height * scale
                        val offsetX = (boxW - imgW) / 2f
                        val offsetY = (boxH - imgH) / 2f

                        var activeHandle by remember { mutableStateOf(DragHandle.NONE) }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(imgW, imgH, aspect) {
                                    detectDragGestures(
                                        onDragStart = { pos ->
                                            val l = offsetX + normLeft * imgW
                                            val t = offsetY + normTop * imgH
                                            val r = offsetX + normRight * imgW
                                            val b = offsetY + normBottom * imgH
                                            val hit = 48.dp.toPx()
                                            activeHandle = when {
                                                abs(pos.x - l) < hit && abs(pos.y - t) < hit -> DragHandle.TOP_LEFT
                                                abs(pos.x - r) < hit && abs(pos.y - t) < hit -> DragHandle.TOP_RIGHT
                                                abs(pos.x - l) < hit && abs(pos.y - b) < hit -> DragHandle.BOTTOM_LEFT
                                                abs(pos.x - r) < hit && abs(pos.y - b) < hit -> DragHandle.BOTTOM_RIGHT
                                                pos.x in l..r && pos.y in t..b -> DragHandle.MOVE
                                                else -> DragHandle.NONE
                                            }
                                        },
                                        onDragEnd = { activeHandle = DragHandle.NONE },
                                        onDragCancel = { activeHandle = DragHandle.NONE },
                                        onDrag = { change, drag ->
                                            change.consume()
                                            if (imgW <= 0f || imgH <= 0f) return@detectDragGestures
                                            val dx = drag.x / imgW
                                            val dy = drag.y / imgH
                                            val minSpan = 0.08f
                                            when (activeHandle) {
                                                DragHandle.MOVE -> {
                                                    val w = normRight - normLeft
                                                    val h = normBottom - normTop
                                                    val nl = (normLeft + dx).coerceIn(0f, 1f - w)
                                                    val nt = (normTop + dy).coerceIn(0f, 1f - h)
                                                    normLeft = nl
                                                    normTop = nt
                                                    normRight = nl + w
                                                    normBottom = nt + h
                                                }
                                                DragHandle.TOP_LEFT -> {
                                                    normLeft = (normLeft + dx).coerceIn(0f, normRight - minSpan)
                                                    normTop = (normTop + dy).coerceIn(0f, normBottom - minSpan)
                                                }
                                                DragHandle.TOP_RIGHT -> {
                                                    normRight = (normRight + dx).coerceIn(normLeft + minSpan, 1f)
                                                    normTop = (normTop + dy).coerceIn(0f, normBottom - minSpan)
                                                }
                                                DragHandle.BOTTOM_LEFT -> {
                                                    normLeft = (normLeft + dx).coerceIn(0f, normRight - minSpan)
                                                    normBottom = (normBottom + dy).coerceIn(normTop + minSpan, 1f)
                                                }
                                                DragHandle.BOTTOM_RIGHT -> {
                                                    normRight = (normRight + dx).coerceIn(normLeft + minSpan, 1f)
                                                    normBottom = (normBottom + dy).coerceIn(normTop + minSpan, 1f)
                                                }
                                                DragHandle.NONE -> Unit
                                            }
                                            if (activeHandle != DragHandle.MOVE && activeHandle != DragHandle.NONE) {
                                                aspect.ratio?.let { targetRatio ->
                                                    val curW = (normRight - normLeft) * imgW
                                                    val desiredH = (curW / targetRatio) / imgH
                                                    val clampedH = desiredH.coerceIn(minSpan, 1f - normTop)
                                                    normBottom = (normTop + clampedH).coerceAtMost(1f)
                                                }
                                            }
                                        }
                                    )
                                }
                        ) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val cropRect = Rect(
                                    offset = Offset(offsetX + normLeft * imgW, offsetY + normTop * imgH),
                                    size = Size((normRight - normLeft) * imgW, (normBottom - normTop) * imgH)
                                )
                                val overlayPath = Path().apply {
                                    fillType = PathFillType.EvenOdd
                                    addRect(Rect(Offset.Zero, size))
                                    addRect(cropRect)
                                }
                                drawPath(overlayPath, color = Color.Black.copy(alpha = 0.58f))
                                drawRect(
                                    color = Color.White,
                                    topLeft = cropRect.topLeft,
                                    size = cropRect.size,
                                    style = Stroke(width = 2.dp.toPx())
                                )
                                // Rule-of-thirds guides
                                for (i in 1..2) {
                                    val x = cropRect.left + cropRect.width * i / 3f
                                    drawLine(Color.White.copy(alpha = 0.35f), Offset(x, cropRect.top), Offset(x, cropRect.bottom), 1f)
                                    val y = cropRect.top + cropRect.height * i / 3f
                                    drawLine(Color.White.copy(alpha = 0.35f), Offset(cropRect.left, y), Offset(cropRect.right, y), 1f)
                                }
                                val r = 7.dp.toPx()
                                listOf(cropRect.topLeft, cropRect.topRight, cropRect.bottomLeft, cropRect.bottomRight).forEach { corner ->
                                    drawCircle(Color.White, radius = r, center = corner)
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                ) {
                    CropAspect.entries.forEach { preset ->
                        FilterChip(
                            selected = aspect == preset,
                            onClick = {
                                aspect = preset
                                val bmp = bitmap ?: return@FilterChip
                                preset.ratio?.let { r ->
                                    val imgAspect = bmp.width.toFloat() / bmp.height.toFloat()
                                    val normW = normRight - normLeft
                                    val normH = (normW * imgAspect / r).coerceIn(0.1f, 0.9f)
                                    val centerY = (normTop + normBottom) / 2f
                                    normTop = (centerY - normH / 2f).coerceIn(0f, 1f - normH)
                                    normBottom = normTop + normH
                                }
                            },
                            label = { Text(preset.label) }
                        )
                    }
                }

                Button(
                    onClick = {
                        val bmp = bitmap ?: return@Button
                        saving = true
                        scope.launch {
                            val uri = withContext(Dispatchers.IO) {
                                saveCroppedBitmap(context, bmp, normLeft, normTop, normRight, normBottom)
                            }
                            saving = false
                            if (uri != null) onCropped(uri) else loadError = "Failed to save cropped image"
                        }
                    },
                    enabled = bitmap != null && !saving,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    if (saving) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(if (saving) "Cropping…" else "Apply Crop")
                }
            }
        }
    }
}

private fun loadBitmap(context: Context, source: String): Bitmap? = runCatching {
    val uri = when {
        source.startsWith("content://") || source.startsWith("file://") -> Uri.parse(source)
        else -> Uri.fromFile(File(source))
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && uri.scheme == "content") {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, _, _ ->
            decoder.isMutableRequired = true
        }
    } else if (uri.scheme == "content") {
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
    } else {
        BitmapFactory.decodeFile(uri.path)
    }
}.getOrNull()

private fun saveCroppedBitmap(
    context: Context,
    src: Bitmap,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float
): Uri? = runCatching {
    val x = (left * src.width).toInt().coerceIn(0, max(0, src.width - 1))
    val y = (top * src.height).toInt().coerceIn(0, max(0, src.height - 1))
    val w = ((right - left) * src.width).toInt().coerceIn(1, src.width - x)
    val h = ((bottom - top) * src.height).toInt().coerceIn(1, src.height - y)
    val cropped = Bitmap.createBitmap(src, x, y, w, h)
    val outFile = File(context.cacheDir, "crop_${System.currentTimeMillis()}.jpg")
    FileOutputStream(outFile).use { fos ->
        cropped.compress(Bitmap.CompressFormat.JPEG, 92, fos)
    }
    if (cropped !== src) cropped.recycle()
    Uri.fromFile(outFile)
}.getOrNull()
