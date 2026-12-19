package com.workineh.zippeek.ui.filepreview

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.navigation.NavController
import com.workineh.zippeek.core.preview.PreviewResolver
import com.workineh.zippeek.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PreviewScreen(initialPath: String, nav: NavController, vm: PreviewViewModel = hiltViewModel()) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var path by remember { mutableStateOf(initialPath) }
    LaunchedEffect(path) { vm.load(path) }
    val st by vm.state.collectAsState()
    val item = vm.item(path)
    val sib = remember(path) { vm.siblings(path) }
    val idx = sib.indexOfFirst { it.path == path }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { u -> if (u != null && item != null) vm.saveAs(item, u) }

    fun external(send: Boolean) = scope.launch {
        val it = item ?: return@launch
        if (it.ext in PreviewResolver.blockedOpenWith) { Toast.makeText(ctx, "ZipPeek never opens executable or installable files.", Toast.LENGTH_LONG).show(); return@launch }
        val f = vm.file(it)
        val u = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        val mime = PreviewResolver.mime(it.ext)
        val intent = if (send) Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, u)
        else Intent(Intent.ACTION_VIEW).setDataAndType(u, mime)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri("", u) }
        try { ctx.startActivity(Intent.createChooser(intent, if (send) "Share" else "Open with")) }
        catch (e: ActivityNotFoundException) { Toast.makeText(ctx, "No app can open this file type.", Toast.LENGTH_LONG).show() }
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(item?.name ?: "", maxLines = 1) },
                    navigationIcon = { IconButton({ nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                    actions = {
                        IconButton({ external(false) }) { Icon(Icons.Default.OpenInNew, "Open with") }
                        IconButton({ external(true) }) { Icon(Icons.Default.Share, "Share") }
                        IconButton({ save.launch(item?.name ?: "file") }) { Icon(Icons.Default.Download, "Extract file") }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.primary, titleContentColor = androidx.compose.ui.graphics.Color.White, navigationIconContentColor = androidx.compose.ui.graphics.Color.White, actionIconContentColor = androidx.compose.ui.graphics.Color.White),
                )
                // Full path bar: tap a folder to go back to it.
                val parts = path.split('/')
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ vm.session.dir.value = ""; nav.popBackStack() }) { Text("Root") }
                    parts.forEachIndexed { i, p ->
                        Text("›")
                        if (i < parts.lastIndex) TextButton({ vm.session.dir.value = parts.take(i + 1).joinToString("/") + "/"; nav.popBackStack() }) { Text(p) } else Text(" $p", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        },
        bottomBar = {
            BottomAppBar {
                IconButton({ sib.getOrNull(idx - 1)?.let { path = it.path } }, enabled = idx > 0) { Icon(Icons.Default.ChevronLeft, "Previous file") }
                Text("${idx + 1}/${sib.size}", Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                IconButton({ sib.getOrNull(idx + 1)?.let { path = it.path } }, enabled = idx in 0 until sib.lastIndex) { Icon(Icons.Default.ChevronRight, "Next file") }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (val s = st) {
                Preview.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                is Preview.Error -> Text(s.msg, Modifier.padding(24.dp), color = MaterialTheme.colorScheme.error)
                is Preview.Text -> TextView(s.text)
                is Preview.Table -> LazyColumn(Modifier.horizontalScroll(rememberScrollState()).padding(8.dp)) {
                    itemsIndexed(s.rows) { r, row -> Row { row.forEach { c -> Text(c, Modifier.width(140.dp).padding(4.dp), maxLines = 2, style = MaterialTheme.typography.bodySmall, color = if (r == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface) } } }
                }
                is Preview.Image -> ImageView(s.bmp)
                is Preview.Pdf -> PdfView(s.file)
                is Preview.Media -> MediaView(s.file, s.video)
                is Preview.Html -> HtmlView(s.html)
                is Preview.Unknown -> Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp)) {
                    Text("No built-in viewer for this file type. Showing the first bytes. Use Open with or Extract.", style = MaterialTheme.typography.bodySmall)
                    Text(s.hex, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun TextView(text: String) {
    var size by remember { mutableStateOf(14f) }
    var q by remember { mutableStateOf("") }
    val clip = LocalClipboardManager.current
    val shown = remember(text, q) {
        if (q.isBlank()) AnnotatedString(text) else buildAnnotatedString {
            var i = 0
            while (true) {
                val j = text.indexOf(q, i, ignoreCase = true)
                if (j < 0) { append(text.substring(i)); break }
                append(text.substring(i, j)); withStyle(SpanStyle(background = androidx.compose.ui.graphics.Color(0xFFFFD84D), color = androidx.compose.ui.graphics.Color.Black)) { append(text.substring(j, j + q.length)) }; i = j + q.length
            }
        }
    }
    Column {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(q, { q = it }, Modifier.weight(1f), singleLine = true, placeholder = { Text("Find") })
            TextButton({ size = (size - 2).coerceAtLeast(9f) }) { Text("A−") }
            TextButton({ size = (size + 2).coerceAtMost(32f) }) { Text("A+") }
            IconButton({ clip.setText(AnnotatedString(text)) }) { Icon(Icons.Default.ContentCopy, "Copy text") }
        }
        SelectionContainer { Text(shown, Modifier.verticalScroll(rememberScrollState()).padding(12.dp), fontSize = size.sp, fontFamily = FontFamily.Monospace) }
    }
}

@Composable
private fun ImageView(bmp: Bitmap) {
    var scale by remember { mutableStateOf(1f) }; var off by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize().pointerInput(Unit) { detectTransformGestures { _, pan, zoom, _ -> scale = (scale * zoom).coerceIn(1f, 6f); off += pan } }
        .graphicsLayer(scaleX = scale, scaleY = scale, translationX = off.x, translationY = off.y))
}

@Composable
private fun PdfView(file: File) {
    val pfd = remember(file) { ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY) }
    val r = remember(file) { PdfRenderer(pfd) }
    DisposableEffect(file) { onDispose { r.close(); pfd.close() } }
    val mutex = remember { Mutex() }; val list = rememberLazyListState(); val scope = rememberCoroutineScope()
    var zoom by remember { mutableStateOf(1f) }
    val w = LocalConfiguration.current.screenWidthDp.dp
    Column {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp)) {
            Text("Page ${list.firstVisibleItemIndex + 1}/${r.pageCount}", Modifier.weight(1f))
            IconButton({ scope.launch { list.animateScrollToItem((list.firstVisibleItemIndex - 1).coerceAtLeast(0)) } }) { Icon(Icons.Default.KeyboardArrowUp, "Previous page") }
            IconButton({ scope.launch { list.animateScrollToItem((list.firstVisibleItemIndex + 1).coerceAtMost(r.pageCount - 1)) } }) { Icon(Icons.Default.KeyboardArrowDown, "Next page") }
            IconButton({ zoom = (zoom - .25f).coerceAtLeast(1f) }) { Icon(Icons.Default.ZoomOut, "Zoom out") }
            IconButton({ zoom = (zoom + .25f).coerceAtMost(3f) }) { Icon(Icons.Default.ZoomIn, "Zoom in") }
        }
        LazyColumn(Modifier.weight(1f).horizontalScroll(rememberScrollState()), state = list) {
            itemsIndexed(List(r.pageCount) { it }) { _, i ->
                val bmp by produceState<Bitmap?>(null, i) {
                    value = mutex.withLock { withContext(Dispatchers.IO) {
                        r.openPage(i).use { p ->
                            val bw = 1080; val bh = (bw * p.height / p.width.toFloat()).toInt()
                            Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888).also { b -> b.eraseColor(AColor.WHITE); p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
                        }
                    } }
                }
                bmp?.let { Image(it.asImageBitmap(), "Page ${i + 1}", Modifier.width(w * zoom).padding(vertical = 4.dp)) }
                    ?: Box(Modifier.width(w).height(300.dp), Alignment.Center) { CircularProgressIndicator() }
            }
        }
    }
}

@Composable
private fun MediaView(file: File, video: Boolean) {
    val ctx = LocalContext.current
    val player = remember(file) { ExoPlayer.Builder(ctx).build().apply { setMediaItem(MediaItem.fromUri(Uri.fromFile(file))); prepare() } }
    DisposableEffect(player) { onDispose { player.release() } }
    AndroidView({ PlayerView(it).apply { this.player = player; useController = true; if (!video) controllerShowTimeoutMs = 0 } }, Modifier.fillMaxSize())
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun HtmlView(html: String) {
    AndroidView({ c ->
        WebView(c).apply {
            settings.javaScriptEnabled = false        // archive HTML can never run scripts
            settings.allowFileAccess = false; settings.allowContentAccess = false; settings.blockNetworkLoads = true
            loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
        }
    }, Modifier.fillMaxSize())
}
