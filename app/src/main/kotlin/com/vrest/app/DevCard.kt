package com.vrest.app

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.foundation.clickable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.vrest.app.R

/** Developer card in the DAPZ.DEV layout: looping video backdrop, name bottom-left, round photo bottom-right. */
@OptIn(UnstableApi::class)
@Composable
fun DevCard(name: String = "EQSVSALL", role: String = "Developer", modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val shape = RoundedCornerShape(28.dp)
    val exo = remember {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.parse("android.resource://${ctx.packageName}/${R.raw.dev_bg}")))
            repeatMode = Player.REPEAT_MODE_ALL
            volume = 0f
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(exo) { onDispose { exo.release() } }

    Box(modifier.fillMaxWidth().aspectRatio(0.86f).clip(shape).background(Color.Black)) {
        Image(painterResource(R.drawable.dev_bg_poster), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        AndroidView(
            factory = { c ->
                PlayerView(c).apply {
                    this.player = exo
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
        // dark fade so the name stays readable on any frame
        Box(
            Modifier.fillMaxSize().background(
                Brush.linearGradient(
                    0.55f to Color.Transparent, 1f to Color(0xE6000000),
                    start = Offset(0f, 0f), end = Offset(0f, Float.POSITIVE_INFINITY),
                ),
            ),
        )
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 22.dp)) {
            val photo = 104.dp
            val gap = 14.dp
            val density = LocalDensity.current
            val measurer = rememberTextMeasurer()
            // the name must always fit on one line: shrink until it does
            val availPx = with(density) { (maxWidth - photo - gap).toPx() }
            val nameSp = remember(name, availPx) {
                var s = 40f
                while (s > 12f) {
                    val w = measurer.measure(
                        AnnotatedString(name),
                        TextStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = s.sp, letterSpacing = (-0.5).sp),
                        maxLines = 1, softWrap = false,
                    ).size.width
                    if (w <= availPx) break
                    s -= 1f
                }
                s
            }
            Row(Modifier.align(Alignment.BottomStart).fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f).padding(end = gap)) {
                    Text(
                        name, color = Color(0xFFE6EEF2), fontSize = nameSp.sp, fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp, maxLines = 1, softWrap = false,
                    )
                    Text(role, color = Color(0xFFB0B8BD), fontSize = 16.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 2.dp))
                }
                Image(
                    painterResource(R.drawable.dev_avatar), null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(photo).clip(CircleShape).border(4.dp, Color.Black, CircleShape),
                )
            }
        }
    }
}


/** Kakalika: plays automatically while the developer page is open, no controls. */
@OptIn(UnstableApi::class)
@Composable
fun DeveloperAudio() {
    val ctx = LocalContext.current
    val player = remember {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.parse("android.resource://${ctx.packageName}/${R.raw.kakalika}")))
            repeatMode = Player.REPEAT_MODE_OFF
            volume = 1f
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    // no UI on purpose: the track simply starts when the page opens and stops when it closes
    androidx.compose.foundation.layout.Spacer(Modifier.size(0.dp))
}
