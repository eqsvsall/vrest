package com.vrest.app

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.vrest.app.backdrop.backdrops.layerBackdrop
import com.vrest.app.backdrop.backdrops.rememberLayerBackdrop
import com.vrest.app.liquid.LiquidBottomTab
import com.vrest.app.liquid.LiquidBottomTabs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONArray

val LocalDark = staticCompositionLocalOf { false }
private val Red = Color(0xFFE60033)

class MainActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge()
        val shared = if (intent?.action == Intent.ACTION_SEND) intent.getStringExtra(Intent.EXTRA_TEXT) else null
        setContent { App(shared) }
    }
}

@Composable
private fun App(shared: String?) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("vrest", Context.MODE_PRIVATE) }
    var dark by remember { mutableStateOf(prefs.getBoolean("dark", false)) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val clipboard = LocalClipboardManager.current

    var query by remember { mutableStateOf("") }
    var term by remember { mutableStateOf("aesthetic wallpaper") }
    var videos by remember { mutableStateOf(false) }
    var pins by remember { mutableStateOf(listOf<Pin>()) }
    var next by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf<Pin?>(null) }
    var request by remember { mutableIntStateOf(0) }
    var saved by remember {
        mutableStateOf(runCatching {
            val a = JSONArray(prefs.getString("saved", "[]"))
            List(a.length()) { Pin.of(a.getJSONObject(it)) }
        }.getOrDefault(emptyList()))
    }
    val tab = remember { mutableIntStateOf(0) }
    val readTab = remember { { tab.intValue } }

    fun toast(m: String) = Toast.makeText(ctx, m, Toast.LENGTH_SHORT).show()

    fun load(more: Boolean) {
        if (more && (loading || next.isEmpty())) return
        val id = if (more) request else ++request
        loading = true
        error = null
        if (!more) { pins = emptyList(); next = "" }
        scope.launch {
            try {
                val page = Api.search(term, videos, if (more) next else "")
                if (id != request) return@launch
                pins = (pins + page.pins).distinctBy { it.id }
                next = page.next
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (id != request) return@launch
                error = e.message ?: "Gagal memuat"
                next = ""
            }
            loading = false
        }
    }

    val trail = remember { mutableStateListOf<Pin>() }
    fun back() { open = if (trail.isEmpty()) null else trail.removeAt(trail.lastIndex) }

    fun openPin(p: Pin) {
        open?.let { trail.add(it) }
        open = p
        // search results rarely carry the video file, so fetch the detail
        scope.launch {
            runCatching { Api.detail(p.id) }.onSuccess { if (open?.id == p.id) open = it }
        }
    }

    fun submit(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        focus.clearFocus()
        if (t.contains("pinterest.") || t.contains("pin.it/")) {
            scope.launch {
                runCatching { Api.detail(t) }.onSuccess { open = it }.onFailure { toast(it.message ?: "Gagal membuka pin") }
            }
        } else {
            term = t
            tab.intValue = 0
            load(false)
        }
    }

    fun toggleSave(p: Pin) {
        saved = if (saved.any { it.id == p.id }) saved.filterNot { it.id == p.id } else listOf(p) + saved
        prefs.edit().putString("saved", JSONArray(saved.map { it.json() }).toString()).apply()
    }

    LaunchedEffect(Unit) {
        load(false)
        if (shared != null) submit(shared)
    }

    CompositionLocalProvider(LocalDark provides dark) {
        MaterialTheme(
            colorScheme = if (dark) darkColorScheme(primary = Red, background = Color(0xFF0E0E10), surface = Color(0xFF1B1B1F))
            else lightColorScheme(primary = Red, background = Color(0xFFF4F4F6), surface = Color.White),
        ) {
            val ink = if (dark) Color(0xFFF4F4F2) else Color(0xFF111114)
            val backdrop = rememberLayerBackdrop()
            BackHandler(open != null || tab.intValue != 0) { if (open != null) back() else tab.intValue = 0 }
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().layerBackdrop(backdrop).background(MaterialTheme.colorScheme.background)) {
                    Surface(Modifier.fillMaxSize(), color = Color.Transparent, contentColor = ink) {
                        AnimatedContent(
                            targetState = tab.intValue,
                            transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(90)) },
                            label = "tab",
                        ) { page ->
                            when (page) {
                                0 -> PinGrid(pins, ::openPin, onEnd = { load(true) }) {
                                    Text("Vrest", fontSize = 34.sp, fontWeight = FontWeight.Bold)
                                    OutlinedTextField(
                                        value = query, onValueChange = { query = it }, singleLine = true,
                                        placeholder = { Text("Cari, atau tempel link pin") },
                                        shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                        keyboardActions = KeyboardActions(onSearch = { submit(query) }),
                                        trailingIcon = {
                                            IconButton(onClick = {
                                                if (query.isEmpty()) query = clipboard.getText()?.text.orEmpty()
                                                submit(query)
                                            }) { Icon(if (query.isEmpty()) Icons.Rounded.ContentPaste else Icons.Rounded.Search, "Cari") }
                                        },
                                    )
                                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        listOf("Wallpaper", "Outfit", "Anime", "Dekorasi kamar", "Resep", "Tattoo", "Nail art", "Quotes", "Foto aesthetic").forEach { c ->
                                            SuggestionChip(onClick = { query = ""; term = c; focus.clearFocus(); load(false) }, label = { Text(c) })
                                        }
                                    }
                                    Text(term, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        listOf("Semua" to false, "Video" to true).forEach { (label, v) ->
                                            FilterChip(selected = videos == v, onClick = { videos = v; load(false) }, label = { Text(label) })
                                        }
                                    }
                                    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                                    error?.let { TextButton(onClick = { load(false) }) { Text("$it. Ketuk untuk coba lagi") } }
                                }
                                1 -> PinGrid(saved, ::openPin) {
                                    Text("Disimpan", fontSize = 30.sp, fontWeight = FontWeight.Bold)
                                    if (saved.isEmpty()) Text("Belum ada pin. Buka pin lalu ketuk ikon hati.")
                                }
                                else -> Column(Modifier.statusBarsPadding().padding(20.dp)) {
                                    Text("Setelan", fontSize = 30.sp, fontWeight = FontWeight.Bold)
                                    Row(Modifier.padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text("Mode gelap", Modifier.weight(1f))
                                        Switch(dark, { dark = it; prefs.edit().putBoolean("dark", it).apply() })
                                    }
                                    Text("Unduhan tersimpan di folder Pictures/Vrest dan Movies/Vrest.", Modifier.padding(top = 16.dp))
                                    Text("Scraper Pinterest: Rin imup", Modifier.padding(top = 8.dp), fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
                LiquidBottomTabs(
                    selectedTabIndex = readTab, onTabSelected = { tab.intValue = it }, backdrop = backdrop, tabsCount = 3,
                    modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 48.dp, vertical = 12.dp),
                ) {
                    listOf(Icons.Rounded.Home to "Beranda", Icons.Rounded.Favorite to "Disimpan", Icons.Rounded.Settings to "Setelan")
                        .forEachIndexed { i, (icon, label) ->
                            LiquidBottomTab(onClick = { tab.intValue = i }) { Icon(icon, label, Modifier.size(28.dp), tint = ink) }
                        }
                }
                AnimatedContent(
                    targetState = open,
                    contentKey = { it?.id },
                    transitionSpec = { (fadeIn(tween(220)) + scaleIn(tween(260), initialScale = 0.9f)) togetherWith fadeOut(tween(120)) },
                    label = "detail",
                ) { p ->
                    if (p != null) Detail(p, term, ::openPin, saved.any { it.id == p.id }, onBack = { back() }, onSave = { toggleSave(p) }, onDownload = { download(ctx, p); toast("Mengunduh…") })
                }
            }
        }
    }
}

@Composable
private fun PinGrid(pins: List<Pin>, onOpen: (Pin) -> Unit, onEnd: () -> Unit = {}, header: @Composable ColumnScope.() -> Unit) {
    val state = rememberLazyStaggeredGridState()
    val nearEnd by remember(pins.size) {
        derivedStateOf { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= pins.size - 4 }
    }
    LaunchedEffect(nearEnd) { if (nearEnd && pins.isNotEmpty()) onEnd() }
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Fixed(2), state = state, modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 130.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalItemSpacing = 10.dp,
    ) {
        item(span = StaggeredGridItemSpan.FullLine) { Column { header() } }
        items(pins, key = { it.id }) { p ->
            val source = remember { MutableInteractionSource() }
            val pressed by source.collectIsPressedAsState()
            val scale by animateFloatAsState(if (pressed) 0.95f else 1f, tween(200), label = "press")
            Box(
                Modifier.fillMaxWidth().aspectRatio(p.ratio).graphicsLayer { scaleX = scale; scaleY = scale }
                    .clip(RoundedCornerShape(18.dp)).background(Color.Gray.copy(alpha = 0.18f))
                    .clickable(source, null) { onOpen(p) },
            ) {
                AsyncImage(p.image, p.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                if (p.video.isNotEmpty()) Icon(Icons.Rounded.PlayCircle, null, Modifier.padding(8.dp).size(28.dp), tint = Color.White)
            }
        }
    }
}

@Composable
private fun Detail(p: Pin, term: String, onOpen: (Pin) -> Unit, isSaved: Boolean, onBack: () -> Unit, onSave: () -> Unit, onDownload: () -> Unit) {
    // no related-pins endpoint in pin.js, so search by this pin's title
    var related by remember(p.id) { mutableStateOf(listOf<Pin>()) }
    val words = p.title.split(" ").take(6).joinToString(" ").ifBlank { term }
    LaunchedEffect(p.id, words) {
        runCatching { Api.search(words, false, "") }.onSuccess { page -> related = page.pins.filter { it.id != p.id } }
    }
    Surface(Modifier.fillMaxSize()) {
        PinGrid(related, onOpen) {
            Row {
                FilledTonalIconButton(onBack) { Icon(Icons.Rounded.ArrowBack, "Kembali") }
                Spacer(Modifier.weight(1f))
                FilledTonalIconButton(onSave) { Icon(if (isSaved) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Simpan") }
            }
            val box = Modifier.padding(top = 12.dp).fillMaxWidth().aspectRatio(p.ratio).clip(RoundedCornerShape(22.dp))
            if (p.video.isNotEmpty()) Video(p.video, box) else AsyncImage(p.image, p.title, box, contentScale = ContentScale.Fit)
            if (p.title.isNotEmpty()) Text(p.title, Modifier.padding(top = 12.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            if (p.by.isNotEmpty()) Text("@${p.by}", fontSize = 13.sp)
            val hls = p.video.contains(".m3u8")
            Button(onDownload, Modifier.padding(top = 14.dp).fillMaxWidth().height(52.dp)) {
                Text(if (hls) "Unduh gambar (video ini hanya streaming)" else if (p.video.isNotEmpty()) "Unduh video" else "Unduh gambar")
            }
            if (related.isNotEmpty()) Text("Pin serupa", Modifier.padding(top = 20.dp), fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun Video(url: String, modifier: Modifier) {
    val ctx = LocalContext.current
    val player = remember(url) {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(MediaItem.fromUri(url))
            repeatMode = Player.REPEAT_MODE_ONE
            playWhenReady = true
            prepare()
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    AndroidView({ PlayerView(it) }, modifier, update = { it.player = player })
}

private fun download(ctx: Context, p: Pin) {
    val isVideo = p.video.contains(".mp4")
    val url = if (isVideo) p.video else p.image
    val ext = if (isVideo) "mp4" else url.substringAfterLast('.').take(4)
    val request = DownloadManager.Request(Uri.parse(url))
        .addRequestHeader("User-Agent", UA)
        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        .setDestinationInExternalPublicDir(
            if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES, "Vrest/vrest_${p.id}.$ext",
        )
    ctx.getSystemService(DownloadManager::class.java).enqueue(request)
}
