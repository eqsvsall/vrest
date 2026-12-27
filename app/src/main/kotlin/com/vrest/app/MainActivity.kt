package com.vrest.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.animation.core.keyframes
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.res.painterResource
import coil.imageLoader
import kotlinx.coroutines.delay
import com.vrest.app.backdrop.drawBackdrop
import com.vrest.app.backdrop.effects.blur
import com.vrest.app.backdrop.effects.lens
import com.vrest.app.backdrop.effects.vibrancy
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
import androidx.compose.runtime.saveable.rememberSaveable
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
private val Red = Color(0xFF4150E0) // aksen biru dari logo
private const val HOME_TERM = "aesthetic wallpaper"
private data class Feed(val term: String, val videos: Boolean, val pins: List<Pin>, val next: String)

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
    var autoplay by remember { mutableStateOf(prefs.getBoolean("autoplay", true)) }
    var three by remember { mutableStateOf(prefs.getBoolean("three", false)) }
    val scope = rememberCoroutineScope()

    fun readStrings(key: String) = runCatching { JSONArray(prefs.getString(key, "[]")).let { a -> List(a.length()) { a.getString(it) } } }.getOrDefault(emptyList())
    fun readPins(key: String) = runCatching { JSONArray(prefs.getString(key, "[]")).let { a -> List(a.length()) { Pin.of(a.getJSONObject(it)) } } }.getOrDefault(emptyList())

    var saved by remember { mutableStateOf(readPins("saved")) }
    var downloads by remember { mutableStateOf(readPins("downloads")) }
    var history by remember { mutableStateOf(readStrings("history")) }
    var term by remember { mutableStateOf(HOME_TERM) }
    var videos by remember { mutableStateOf(false) }
    var pins by remember { mutableStateOf(listOf<Pin>()) }
    var next by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var request by remember { mutableIntStateOf(0) }
    var open by remember { mutableStateOf<Pin?>(null) }
    val trail = remember { mutableStateListOf<Pin>() }
    var searching by remember { mutableStateOf(false) }
    var developer by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var screen by remember { mutableIntStateOf(0) } // 0 beranda, 1 disimpan, 2 unduhan, 3 setelan
    val navIndex = remember { mutableIntStateOf(0) }
    val readNav = remember { { navIndex.intValue } }

    fun toast(m: String) = Toast.makeText(ctx, m, Toast.LENGTH_SHORT).show()
    fun savePins(key: String, list: List<Pin>) = prefs.edit().putString(key, JSONArray(list.map { it.json() }).toString()).apply()
    fun flag(key: String, v: Boolean) = prefs.edit().putBoolean(key, v).apply()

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

    // earlier feeds, so the system back button walks back to Beranda instead of leaving the app
    val feeds = remember { mutableStateListOf<Feed>() }
    var splash by rememberSaveable { mutableStateOf(true) }

    fun show(newTerm: String) {
        if (newTerm == HOME_TERM) feeds.clear()
        else if (newTerm != term) feeds.add(Feed(term, videos, pins, next))
        term = newTerm
        load(false)
    }

    fun previousFeed() {
        val f = feeds.removeAt(feeds.lastIndex)
        request++ // drop any search still running
        term = f.term; videos = f.videos; pins = f.pins; next = f.next
        loading = false; error = null
        if (pins.isEmpty()) load(false)
    }

    fun removeHistory(text: String) {
        history = history - text
        prefs.edit().putString("history", JSONArray(history).toString()).apply()
    }

    fun openPin(p: Pin) {
        open?.let { trail.add(it) }
        open = p
        scope.launch { runCatching { Api.detail(p.id) }.onSuccess { if (open?.id == p.id) open = it } }
    }

    fun back() { open = if (trail.isEmpty()) null else trail.removeAt(trail.lastIndex) }

    fun submit(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        searching = false
        if (t.contains("pinterest.") || t.contains("pin.it/")) {
            scope.launch { runCatching { Api.detail(t) }.onSuccess { open = it }.onFailure { toast(it.message ?: "Gagal membuka pin") } }
            return
        }
        history = (listOf(t) + history.filter { !it.equals(t, true) }).take(10)
        prefs.edit().putString("history", JSONArray(history).toString()).apply()
        screen = 0
        navIndex.intValue = 0
        show(t)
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
            val frost = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f)
            val backdrop = rememberLayerBackdrop()
            fun Modifier.glass(radius: Int) = drawBackdrop(
                backdrop = backdrop,
                shape = { RoundedCornerShape(radius.dp) },
                effects = { vibrancy(); blur(8.dp.toPx()); lens(16.dp.toPx(), 24.dp.toPx()) },
                onDrawSurface = { drawRect(frost) },
            )
            val columns = if (three) 3 else 2

            BackHandler(searching || developer || open != null || screen != 0 || feeds.isNotEmpty()) {
                when {
                    searching -> searching = false
                    developer -> developer = false
                    open != null -> back()
                    screen != 0 -> { screen = 0; navIndex.intValue = 0 }
                    else -> previousFeed()
                }
            }
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, contentColor = ink) {
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().layerBackdrop(backdrop).background(MaterialTheme.colorScheme.background)) {
                        AnimatedContent(screen, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(90)) }, label = "screen") { page ->
                            when (page) {
                                0 -> PinGrid(pins, ::openPin, columns, loading, onEnd = { load(true) }, top = 76) {
                                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilterChip(selected = videos, onClick = { videos = !videos; load(false) }, label = { Text("Video") })
                                        listOf("Wallpaper", "Outfit", "Anime", "Dekorasi kamar", "Resep", "Tattoo", "Nail art", "Quotes").forEach { c ->
                                            SuggestionChip(onClick = { show(c) }, label = { Text(c) })
                                        }
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (feeds.isNotEmpty()) IconButton({ previousFeed() }) { Icon(Icons.Rounded.ArrowBack, "Kembali") }
                                        Text(term, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 6.dp))
                                    }
                                    error?.let { TextButton(onClick = { load(false) }) { Text("$it. Ketuk untuk coba lagi") } }
                                }
                                1 -> PinGrid(saved, ::openPin, columns, top = 76) {
                                    if (saved.isEmpty()) Text("Belum ada pin. Buka pin lalu ketuk ikon hati.")
                                }
                                2 -> PinGrid(downloads, ::openPin, columns, top = 76) {
                                    if (downloads.isEmpty()) Text("Belum ada unduhan.")
                                }
                                else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(16.dp).padding(top = 72.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Panel("Tampilan") {
                                        Toggle("Mode gelap", dark) { dark = it; flag("dark", it) }
                                        Toggle("Tiga kolom", three) { three = it; flag("three", it) }
                                        Toggle("Putar video otomatis", autoplay) { autoplay = it; flag("autoplay", it) }
                                    }
                                    Panel("Data") {
                                        Item("Buka folder unduhan") { runCatching { ctx.startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)) }.onFailure { toast("Buka lewat galeri") } }
                                        Item("Hapus riwayat pencarian") { confirm = "Hapus riwayat pencarian?" to { history = emptyList(); prefs.edit().remove("history").apply() } }
                                        Item("Hapus pin disimpan") { confirm = "Hapus semua pin disimpan?" to { saved = emptyList(); savePins("saved", saved) } }
                                        Item("Hapus daftar unduhan") { confirm = "Hapus daftar unduhan? File tetap ada." to { downloads = emptyList(); savePins("downloads", downloads) } }
                                        Item("Bersihkan cache gambar") { clearCache(ctx); toast("Cache dibersihkan") }
                                    }
                                    Row(
                                        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surface).padding(18.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        ShinyLogo(Modifier.size(70.dp))
                                        Column(Modifier.padding(start = 14.dp)) {
                                            Text("Vrest", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                                            Text("1.3.1", fontSize = 13.sp)
                                        }
                                    }
                                    Panel("Tentang") {
                                        Item("Developer") { developer = true }
                                        Text("Scraper Pinterest: Rin imup", Modifier.padding(vertical = 10.dp), fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }

                    // header, same capsule as vlowns
                    Row(
                        Modifier.statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().height(56.dp).glass(28).padding(start = 16.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ShinyLogo(Modifier.size(38.dp))
                        Text("Vrest", Modifier.padding(start = 10.dp).weight(1f), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text(listOf("", "Disimpan", "Unduhan", "Setelan")[screen], fontSize = 13.sp, color = ink.copy(alpha = 0.55f))
                        IconButton(onClick = { searching = true }) { Icon(Icons.Rounded.Search, "Cari") }
                    }

                    Row(
                        Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LiquidBottomTabs(
                            selectedTabIndex = readNav, onTabSelected = { navIndex.intValue = it; screen = it },
                            backdrop = backdrop, tabsCount = 3, modifier = Modifier.weight(1f),
                        ) {
                            listOf(Icons.Rounded.Home to "Beranda", Icons.Rounded.Favorite to "Disimpan", Icons.Rounded.Download to "Unduhan")
                                .forEachIndexed { i, (icon, label) ->
                                    LiquidBottomTab(onClick = { navIndex.intValue = i; screen = i }) { Icon(icon, label, Modifier.size(28.dp), tint = ink) }
                                }
                        }
                        Box(Modifier.padding(start = 12.dp).size(64.dp).glass(32).clip(CircleShape).clickable { screen = 3 }, contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Settings, "Setelan", Modifier.size(28.dp), tint = if (screen == 3) Red else ink)
                        }
                    }

                    AnimatedContent(
                        open, contentKey = { it?.id }, label = "detail",
                        transitionSpec = { (fadeIn(tween(220)) + scaleIn(tween(260), initialScale = 0.9f)) togetherWith fadeOut(tween(120)) },
                    ) { p ->
                        if (p != null) Detail(
                            p, term, ::openPin, columns, autoplay, saved.any { it.id == p.id }, onBack = { back() },
                            onSave = {
                                saved = if (saved.any { it.id == p.id }) saved.filterNot { it.id == p.id } else listOf(p) + saved
                                savePins("saved", saved)
                            },
                            onDownload = {
                                download(ctx, p)
                                downloads = listOf(p) + downloads.filterNot { it.id == p.id }
                                savePins("downloads", downloads)
                                toast("Mengunduh…")
                            },
                        )
                    }

                    AnimatedVisibility(
                        searching,
                        enter = fadeIn(tween(200)) + scaleIn(tween(260), initialScale = 0.85f, transformOrigin = TransformOrigin(0.9f, 0.06f)),
                        exit = fadeOut(tween(140)) + scaleOut(tween(200), targetScale = 0.9f, transformOrigin = TransformOrigin(0.9f, 0.06f)),
                    ) { SearchScreen(history, onClose = { searching = false }, onSubmit = ::submit, onDelete = ::removeHistory) }

                    if (developer) Surface(Modifier.fillMaxSize()) {
                        Column(Modifier.verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(16.dp)) {
                            FilledTonalIconButton({ developer = false }) { Icon(Icons.Rounded.ArrowBack, "Kembali") }
                            DevCard(Modifier.padding(top = 14.dp))
                            DeveloperAudio()
                        }
                    }

                    if (splash) Splash { splash = false }

                    confirm?.let { (message, action) ->
                        AlertDialog(
                            onDismissRequest = { confirm = null }, title = { Text(message) },
                            confirmButton = { TextButton({ action(); confirm = null }) { Text("Hapus") } },
                            dismissButton = { TextButton({ confirm = null }) { Text("Batal") } },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchScreen(history: List<String>, onClose: () -> Unit, onSubmit: (String) -> Unit, onDelete: (String) -> Unit) {
    BackHandler(onBack = onClose)
    var query by remember { mutableStateOf("") }
    var ideas by remember { mutableStateOf(listOf<String>()) }
    var busy by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val clipboard = LocalClipboardManager.current
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(query) {
        if (query.isBlank()) { ideas = emptyList(); busy = false; return@LaunchedEffect }
        busy = true
        delay(250)
        ideas = Api.suggest(query)
        busy = false
    }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.statusBarsPadding().imePadding().padding(12.dp)) {
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                placeholder = { Text("Cari, atau tempel link pin") }, shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit(query) }),
                leadingIcon = { IconButton(onClose) { Icon(Icons.Rounded.ArrowBack, "Kembali") } },
                trailingIcon = {
                    IconButton({ query = if (query.isEmpty()) clipboard.getText()?.text.orEmpty() else "" }) {
                        Icon(if (query.isEmpty()) Icons.Rounded.ContentPaste else Icons.Rounded.Close, "Tempel atau hapus")
                    }
                },
            )
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val list = if (query.isBlank()) history else (listOf(query.trim()) + ideas).distinct()
                list.forEach { text ->
                    Row(Modifier.fillMaxWidth().clickable { onSubmit(text) }.padding(horizontal = 12.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (query.isBlank()) Icons.Rounded.History else Icons.Rounded.Search, null, Modifier.size(20.dp))
                        Text(text, Modifier.padding(start = 14.dp).weight(1f), maxLines = 1)
                        if (query.isBlank()) Icon(
                            Icons.Rounded.Delete, "Hapus $text",
                            Modifier.size(22.dp).clickable { onDelete(text) },
                        )
                    }
                }
                if (busy) repeat(5) { Box(Modifier.padding(12.dp).fillMaxWidth(0.7f - it * 0.07f).height(18.dp).shimmer()) }
            }
        }
    }
}

@Composable
private fun Panel(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surface).padding(18.dp)) {
        Text(title, fontSize = 13.sp, color = Red, fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
private fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(value, onChange)
    }
}

@Composable
private fun Item(label: String, onClick: () -> Unit) {
    Text(label, Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 13.dp))
}

@Composable
private fun Modifier.shimmer(): Modifier {
    val x by rememberInfiniteTransition(label = "s").animateFloat(-1f, 2f, infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "x")
    return clip(RoundedCornerShape(18.dp)).drawBehind {
        val start = size.width * x
        val base = Color.Gray.copy(alpha = 0.16f)
        drawRect(Brush.linearGradient(listOf(base, Color.Gray.copy(alpha = 0.32f), base), Offset(start - size.width, 0f), Offset(start, size.height)))
    }
}

@OptIn(coil.annotation.ExperimentalCoilApi::class)
private fun clearCache(ctx: Context) {
    ctx.imageLoader.memoryCache?.clear()
    ctx.imageLoader.diskCache?.clear()
}

@Composable
private fun PinGrid(
    pins: List<Pin>, onOpen: (Pin) -> Unit, columns: Int = 2, loading: Boolean = false, onEnd: () -> Unit = {}, top: Int = 0, header: @Composable ColumnScope.() -> Unit) {
    val state = rememberLazyStaggeredGridState()
    val nearEnd by remember(pins.size) {
        derivedStateOf { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= pins.size - 4 }
    }
    LaunchedEffect(nearEnd) { if (nearEnd && pins.isNotEmpty()) onEnd() }
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Fixed(columns), state = state, modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = (top + 12).dp, bottom = 130.dp),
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
        if (loading) items(if (pins.isEmpty()) columns * 4 else columns) { i ->
            Box(Modifier.fillMaxWidth().aspectRatio(listOf(0.7f, 1f, 0.6f, 0.8f)[i % 4]).shimmer())
        }
    }
}

@Composable
private fun Detail(p: Pin, term: String, onOpen: (Pin) -> Unit, columns: Int, autoplay: Boolean, isSaved: Boolean, onBack: () -> Unit, onSave: () -> Unit, onDownload: () -> Unit) {
    // no related-pins endpoint in pin.js, so search by this pin's title
    var related by remember(p.id) { mutableStateOf(listOf<Pin>()) }
    val words = p.title.split(" ").take(6).joinToString(" ").ifBlank { term }
    var fetching by remember(p.id) { mutableStateOf(true) }
    LaunchedEffect(p.id, words) {
        fetching = true
        runCatching { Api.search(words, false, "") }.onSuccess { page -> related = page.pins.filter { it.id != p.id } }
        fetching = false
    }
    Surface(Modifier.fillMaxSize()) {
        PinGrid(related, onOpen, columns, fetching) {
            Row {
                FilledTonalIconButton(onBack) { Icon(Icons.Rounded.ArrowBack, "Kembali") }
                Spacer(Modifier.weight(1f))
                FilledTonalIconButton(onSave) { Icon(if (isSaved) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Simpan") }
            }
            val box = Modifier.padding(top = 12.dp).fillMaxWidth().aspectRatio(p.ratio).clip(RoundedCornerShape(22.dp))
            if (p.video.isNotEmpty()) Video(p.video, autoplay, box) else AsyncImage(p.image, p.title, box, contentScale = ContentScale.Fit)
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
private fun Video(url: String, autoplay: Boolean, modifier: Modifier) {
    val ctx = LocalContext.current
    val player = remember(url) {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(MediaItem.fromUri(url))
            repeatMode = Player.REPEAT_MODE_ONE
            playWhenReady = autoplay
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

/** Opening: logo pops in, then "Vrest" rises letter by letter. */
@Composable
private fun Splash(onDone: () -> Unit) {
    val time = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        time.animateTo(1600f, tween(1600, easing = LinearEasing))
        onDone()
    }
    val ease = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
    fun at(start: Int) = ease.transform(((time.value - start) / 320f).coerceIn(0f, 1f))
    Box(Modifier.fillMaxSize().background(Color.White).clickable { onDone() }, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            ShinyLogo(Modifier.size(184.dp).graphicsLayer {
                val v = at(0); alpha = v; scaleX = 0.7f + 0.3f * v; scaleY = scaleX
            }, period = 1100, delay = 300)
            Row(horizontalArrangement = Arrangement.spacedBy((-1).dp)) {
                "Vrest".forEachIndexed { i, ch ->
                    Text(ch.toString(), color = Color(0xFF111114), fontSize = 40.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.graphicsLayer {
                            val v = at(220 + i * 50); alpha = v; translationY = (1f - v) * 28.dp.toPx()
                        })
                }
            }
        }
    }
}

/** Logo with a light streak passing over it, clipped to the logo's own shape. */
@Composable
private fun ShinyLogo(modifier: Modifier, period: Int = 2800, delay: Int = 0) {
    val x by rememberInfiniteTransition(label = "shine").animateFloat(
        -0.6f, 1.6f,
        infiniteRepeatable(keyframes {
            durationMillis = period
            -0.6f at delay
            1.6f at delay + 800
        }),
        label = "x",
    )
    Image(
        painterResource(R.drawable.logo), "Vrest",
        modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val center = size.width * x
                val half = size.width * 0.28f
                drawRect(
                    Brush.linearGradient(
                        listOf(Color.Transparent, Color.White.copy(alpha = 0.85f), Color.Transparent),
                        Offset(center - half, 0f), Offset(center + half, size.height * 0.35f),
                    ),
                    blendMode = BlendMode.SrcAtop,
                )
            },
    )
}
