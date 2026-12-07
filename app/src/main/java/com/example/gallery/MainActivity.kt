package com.example.gallery

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.VideoFrameDecoder
import coil.request.ImageRequest
import coil.request.videoFrameMillis

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = if (isSystemDark()) darkColorScheme() else lightColorScheme()) { GalleryApp() } }
    }

    private fun isSystemDark() =
        (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
}

private fun requiredPermissions(): Array<String> =
    if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
    else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)

private fun hasPermission(c: Context) =
    requiredPermissions().all { ContextCompat.checkSelfPermission(c, it) == PackageManager.PERMISSION_GRANTED }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryApp() {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(hasPermission(context)) }
    var items by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var openAlbum by remember { mutableStateOf<String?>(null) }
    var viewerIndex by remember { mutableStateOf<Int?>(null) }
    var tab by remember { mutableIntStateOf(0) }

    val imageLoader = remember { ImageLoader.Builder(context).components { add(VideoFrameDecoder.Factory()) }.build() }

    fun refresh() { if (granted) items = loadMedia(context) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = hasPermission(context); refresh()
    }
    LaunchedEffect(Unit) { if (!granted) permLauncher.launch(requiredPermissions()) else refresh() }

    // Reload when returning to the app
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, granted) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) refresh() }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    val deleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) refresh()
    }

    if (!granted) {
        Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            Text("Gallery needs access to your photos and videos.", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(16.dp))
            Button(onClick = { permLauncher.launch(requiredPermissions()) }) { Text("Grant access") }
        }
        return
    }

    val visible = remember(items, openAlbum) { if (openAlbum == null) items else items.filter { it.album == openAlbum } }

    BackHandler(viewerIndex != null) { viewerIndex = null }
    BackHandler(viewerIndex == null && openAlbum != null) { openAlbum = null }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(openAlbum ?: "Gallery", fontWeight = FontWeight.SemiBold) },
                    navigationIcon = {
                        if (openAlbum != null) IconButton({ openAlbum = null }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                        }
                    },
                )
            },
        ) { pad ->
            Column(Modifier.padding(pad)) {
                if (openAlbum == null) {
                    TabRow(selectedTabIndex = tab) {
                        Tab(tab == 0, { tab = 0 }, text = { Text("Photos") })
                        Tab(tab == 1, { tab = 1 }, text = { Text("Albums") })
                    }
                }
                when {
                    items.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) { Text("No photos or videos found") }
                    tab == 0 || openAlbum != null -> MediaGrid(visible, imageLoader) { viewerIndex = it }
                    else -> AlbumGrid(items, imageLoader) { openAlbum = it }
                }
            }
        }

        viewerIndex?.let { start ->
            Viewer(
                items = visible,
                start = start.coerceIn(0, (visible.size - 1).coerceAtLeast(0)),
                loader = imageLoader,
                onClose = { viewerIndex = null },
                onDelete = { item ->
                    if (Build.VERSION.SDK_INT >= 30) {
                        val sender = MediaStore.createDeleteRequest(context.contentResolver, listOf(item.uri)).intentSender
                        deleteLauncher.launch(IntentSenderRequest.Builder(sender).build())
                    } else {
                        try { context.contentResolver.delete(item.uri, null, null); refresh() } catch (_: Exception) {}
                    }
                },
            )
            if (visible.isEmpty()) viewerIndex = null
        }
    }
}

@Composable
fun Thumb(item: MediaItem, loader: ImageLoader, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    Box(modifier) {
        AsyncImage(
            model = ImageRequest.Builder(ctx).data(item.uri).videoFrameMillis(1000).size(400).crossfade(true).build(),
            imageLoader = loader,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (item.isVideo) Icon(
            Icons.Filled.PlayCircle, null, tint = Color.White,
            modifier = Modifier.align(Alignment.BottomStart).padding(6.dp).size(22.dp),
        )
    }
}

@Composable
fun MediaGrid(list: List<MediaItem>, loader: ImageLoader, onClick: (Int) -> Unit) {
    LazyVerticalGrid(GridCells.Adaptive(110.dp), Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        items(list.size, key = { list[it].id }) { i ->
            Thumb(list[i], loader, Modifier.aspectRatio(1f).clickable { onClick(i) })
        }
    }
}

@Composable
fun AlbumGrid(all: List<MediaItem>, loader: ImageLoader, onOpen: (String) -> Unit) {
    val albums = remember(all) { all.groupBy { it.album }.toList().sortedByDescending { it.second.size } }
    LazyVerticalGrid(GridCells.Adaptive(160.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(albums, key = { it.first }) { (name, media) ->
            Column(Modifier.clickable { onOpen(name) }) {
                Thumb(media.first(), loader, Modifier.aspectRatio(1f).clipToBounds())
                Text(name, Modifier.padding(top = 6.dp), fontWeight = FontWeight.Medium, maxLines = 1)
                Text("${media.size}", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Viewer(items: List<MediaItem>, start: Int, loader: ImageLoader, onClose: () -> Unit, onDelete: (MediaItem) -> Unit) {
    if (items.isEmpty()) return
    val context = LocalContext.current
    val pager = rememberPagerState(initialPage = start) { items.size }
    var zoomed by remember { mutableStateOf(false) }
    val current = items[pager.currentPage.coerceIn(0, items.size - 1)]

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !zoomed, key = { items[it].id }) { page ->
            ZoomableMedia(items[page], loader) { zoomed = it }
        }
        Row(Modifier.fillMaxWidth().align(Alignment.TopStart).padding(8.dp)) {
            IconButton(onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
        }
        Row(
            Modifier.fillMaxWidth().align(Alignment.BottomCenter).background(Color(0x88000000)).navigationBarsPadding().padding(8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            IconButton({
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = if (current.isVideo) "video/*" else "image/*"
                    putExtra(Intent.EXTRA_STREAM, current.uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(send, "Share"))
            }) { Icon(Icons.Filled.Share, "Share", tint = Color.White) }
            if (current.isVideo) IconButton({
                context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(current.uri, "video/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            }) { Icon(Icons.Filled.PlayCircle, "Play", tint = Color.White) }
            IconButton({ onDelete(current) }) { Icon(Icons.Filled.Delete, "Delete", tint = Color.White) }
        }
    }
}
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ZoomableMedia(item: MediaItem, loader: ImageLoader, onZoom: (Boolean) -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    val state = rememberTransformableState { zoom, pan, _ ->
        scale = (scale * zoom).coerceIn(1f, 5f)
        if (scale > 1f) { offsetX += pan.x; offsetY += pan.y } else { offsetX = 0f; offsetY = 0f }
    }
    LaunchedEffect(scale) { onZoom(scale > 1.01f) }

    AsyncImage(
        model = ImageRequest.Builder(LocalContext.current).data(item.uri).videoFrameMillis(1000).build(),
        imageLoader = loader,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    if (scale > 1f) { scale = 1f; offsetX = 0f; offsetY = 0f } else scale = 2.5f
                })
            }
            .transformable(state, canPan = { scale > 1f })
            .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offsetX, translationY = offsetY),
    )
}
