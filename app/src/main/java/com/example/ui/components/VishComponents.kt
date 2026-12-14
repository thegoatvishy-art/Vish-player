package com.example.ui.components

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import coil.compose.SubcomposeAsyncImage
import coil.decode.VideoFrameDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.asImageBitmap
import com.example.R
import com.example.data.model.SortOption
import com.example.data.model.SortOrder
import com.example.data.model.ThumbnailGenerationStrategy
import com.example.data.model.ThumbnailGeneratorMode
import com.example.ui.icons.VishIcons
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.LocalIsAmoledBlack
import com.example.util.FormatUtils
import com.example.util.ThumbnailStrategyMath
import com.example.util.VideoThumbnailEngine

import com.example.util.VishMemoryTrimCoordinator
import com.example.util.VishResourcePolicy

object VishImageLoaderProvider {
    @Volatile
    private var loader: ImageLoader? = null
    @Volatile
    private var cachedAppContext: Context? = null

    private val imageTrimListener = VishMemoryTrimCoordinator.TrimListener { retainFraction, level ->
        val memCache = loader?.memoryCache ?: return@TrimListener
        if (retainFraction <= 0f) {
            memCache.clear()
        } else {
            memCache.trimMemory(level)
        }
    }

    fun get(context: Context): ImageLoader {
        val appCtx = context.applicationContext ?: context
        loader?.let { existing ->
            if (cachedAppContext === appCtx) return existing
        }
        return synchronized(this) {
            val existing = loader
            if (existing != null && cachedAppContext === appCtx) {
                existing
            } else {
                val budget = VishResourcePolicy.currentBudget(appCtx)
                ImageLoader.Builder(appCtx)
                    .components {
                        add(VideoFrameDecoder.Factory())
                    }
                    .allowRgb565(budget.allowRgb565Bitmaps)
                    .memoryCache {
                        MemoryCache.Builder(appCtx)
                            .maxSizePercent(budget.imageMemoryCachePercent)
                            .build()
                    }
                    .diskCache {
                        DiskCache.Builder()
                            .directory(appCtx.cacheDir.resolve("vish_video_thumbs"))
                            .maxSizeBytes(budget.imageDiskCacheBytes)
                            .build()
                    }
                    .crossfade(150)
                    .build()
                    .also { built ->
                        loader = built
                        cachedAppContext = appCtx
                        VishMemoryTrimCoordinator.registerListener(
                            context = appCtx,
                            key = "vish_coil_image_cache",
                            listener = imageTrimListener
                        )
                    }
            }
        }
    }

    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    fun clearVideoThumbnailCache(context: Context) {
        val appCtx = context.applicationContext ?: context
        synchronized(this) {
            loader?.memoryCache?.clear()
            loader?.diskCache?.clear()
        }
        runCatching {
            val thumbDir = appCtx.cacheDir.resolve("vish_video_thumbs")
            if (thumbDir.exists()) {
                thumbDir.listFiles()?.forEach { it.deleteRecursively() }
            }
        }
    }

    @androidx.annotation.VisibleForTesting
    fun resetForTest() {
        synchronized(this) {
            loader?.memoryCache?.clear()
            loader = null
            cachedAppContext = null
        }
    }
}

@Composable
fun VideoThumbnailBox(
    uri: String?,
    durationMs: Long = 0L,
    lastPositionMs: Long = 0L,
    isOnline: Boolean = false,
    showThumbnails: Boolean = true,
    showNetworkThumbnails: Boolean = false,
    generatorMode: ThumbnailGeneratorMode = ThumbnailGeneratorMode.ANDROID_FIRST,
    strategy: ThumbnailGenerationStrategy = ThumbnailGenerationStrategy.SMART_EMBEDDED_36,
    cacheEpoch: Int = 0,
    onThumbnailClick: (() -> Unit)? = null,
    thumbnailClickTestTag: String? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val imageLoader = remember(context) { VishImageLoaderProvider.get(context) }
    val shouldLoadThumbnail = showThumbnails && !uri.isNullOrBlank() && (!isOnline || showNetworkThumbnails)

    val nativeBitmap by produceState<Bitmap?>(
        initialValue = null,
        key1 = uri,
        key2 = shouldLoadThumbnail,
        key3 = Triple(generatorMode, strategy, cacheEpoch)
    ) {
        value = if (shouldLoadThumbnail && !uri.isNullOrBlank()) {
            VideoThumbnailEngine.loadThumbnail(
                context = context,
                uriString = uri,
                durationMs = durationMs,
                isOnline = isOnline,
                generatorMode = generatorMode,
                strategy = strategy
            )
        } else {
            null
        }
    }

    val boxModifier = modifier
        .clip(RoundedCornerShape(12.dp))
        .background(MaterialTheme.colorScheme.surfaceVariant)
        .let { base ->
            if (onThumbnailClick != null) {
                base.clickable(onClick = onThumbnailClick)
            } else {
                base
            }
        }
        .let { base ->
            if (thumbnailClickTestTag != null) {
                base.testTag(thumbnailClickTestTag)
            } else {
                base
            }
        }

    Box(
        modifier = boxModifier,
        contentAlignment = Alignment.Center
    ) {
        when {
            !shouldLoadThumbnail -> {
                ThumbnailFallbackIcon(isOnline = isOnline)
            }
            nativeBitmap != null && !nativeBitmap!!.isRecycled -> {
                Image(
                    bitmap = nativeBitmap!!.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            !uri.isNullOrBlank() && !isOnline -> {
                val frameMs = remember(durationMs, strategy) {
                    ThumbnailStrategyMath.computeFrameTimeMs(durationMs, strategy)
                }
                val request = remember(uri, frameMs, cacheEpoch) {
                    ImageRequest.Builder(context)
                        .data(Uri.parse(uri))
                        .videoFrameMillis(frameMs)
                        .size(320, 180)
                        .build()
                }
                SubcomposeAsyncImage(
                    model = request,
                    imageLoader = imageLoader,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    loading = {
                        ThumbnailFallbackIcon(isOnline = false)
                    },
                    error = {
                        ThumbnailFallbackIcon(isOnline = false)
                    }
                )
            }
            else -> {
                ThumbnailFallbackIcon(isOnline = isOnline)
            }
        }

        if (durationMs > 0L) {
            Surface(
                color = Color(0xCC000000),
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(5.dp)
            ) {
                Text(
                    text = FormatUtils.formatDuration(durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
        }

        if (durationMs > 0L && lastPositionMs > 1000L) {
            val progress = (lastPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(Color(0x66000000))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .height(3.dp)
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
        }
    }
}

@Composable
private fun ThumbnailFallbackIcon(isOnline: Boolean) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (isOnline) VishIcons.Link else VishIcons.Movie,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
            modifier = Modifier.size(26.dp)
        )
    }
}

@Composable
fun MetadataChip(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    accent: Boolean = false
) {
    Surface(
        color = if (accent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(12.dp)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = if (accent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SortBottomSheet(
    currentOption: SortOption,
    currentOrder: SortOrder,
    onSelectSort: (SortOption, SortOrder) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isAmoledBlack = LocalIsAmoledBlack.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = if (isAmoledBlack) AmoledBlack else MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = if (isAmoledBlack) 0.dp else 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.sort_by_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )

            // Order toggle row
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                SortOrder.entries.forEach { order ->
                    val selected = order == currentOrder
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectSort(currentOption, order) },
                        label = { Text(order.label) },
                        leadingIcon = {
                            Icon(
                                imageVector = if (order == SortOrder.ASCENDING) {
                                    VishIcons.ArrowUpward
                                } else {
                                    VishIcons.ArrowDownward
                                },
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.primary,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("sort_order_${order.name.lowercase()}")
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SortOption.entries.forEach { option ->
                    val selected = option == currentOption
                    Surface(
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(14.dp),
                        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                onSelectSort(option, currentOrder)
                                onDismiss()
                            }
                            .testTag("sort_option_${option.name.lowercase()}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                        ) {
                            Text(
                                text = option.label,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class SampleStream(val label: String, val url: String)

private val QuickTestStreams = listOf(
    SampleStream(
        label = "Big Buck Bunny (MP4)",
        url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4"
    ),
    SampleStream(
        label = "Sintel (MP4)",
        url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4"
    ),
    SampleStream(
        label = "Mux Test (HLS)",
        url = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8"
    )
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OpenLinkDialog(
    onPlayUrl: (url: String, title: String) -> Unit,
    onDismiss: () -> Unit
) {
    var urlText by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    val clipboard = LocalClipboardManager.current
    val invalidMsg = stringResource(R.string.open_link_invalid)

    fun submitUrl() {
        val trimmed = urlText.trim()
        val isValid = (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)) && trimmed.length > 10
        if (!isValid) {
            errorText = invalidMsg
            return
        }
        val title = Uri.parse(trimmed).lastPathSegment
            ?.substringBefore('?')
            ?.takeIf { it.isNotBlank() }
            ?: "Network Stream"
        onPlayUrl(trimmed, title)
    }

    val isAmoledBlack = LocalIsAmoledBlack.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = if (isAmoledBlack) AmoledBlack else MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = if (isAmoledBlack) 0.dp else 6.dp,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = VishIcons.Link,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = stringResource(R.string.open_link_title),
                    style = MaterialTheme.typography.titleLarge
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = urlText,
                    onValueChange = {
                        urlText = it
                        errorText = null
                    },
                    label = { Text(stringResource(R.string.open_link_label)) },
                    placeholder = { Text(stringResource(R.string.open_link_hint)) },
                    singleLine = true,
                    isError = errorText != null,
                    supportingText = errorText?.let { msg -> { Text(msg) } },
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                clipboard.getText()?.text?.let { pasted ->
                                    urlText = pasted.trim()
                                    errorText = null
                                }
                            },
                            modifier = Modifier.testTag("paste_url_button")
                        ) {
                            Icon(
                                imageVector = VishIcons.ContentPaste,
                                contentDescription = "Paste URL",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Go
                    ),
                    keyboardActions = KeyboardActions(onGo = { submitUrl() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        focusedLabelColor = MaterialTheme.colorScheme.primary,
                        cursorColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("stream_url_input")
                )

                Text(
                    text = stringResource(R.string.open_link_sample_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    QuickTestStreams.forEach { sample ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    urlText = sample.url
                                    errorText = null
                                }
                        ) {
                            Text(
                                text = sample.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { submitUrl() },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.testTag("play_link_confirm_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.open_link_play))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.open_link_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )
}
