package com.vrest.app

import androidx.compose.foundation.layout.height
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

/** Developer card: looping video banner, round photo overlapping it, name below. */
@OptIn(UnstableApi::class)
@Composable
fun DevCard(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val surface = androidx.compose.material3.MaterialTheme.colorScheme.surface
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

    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(surface)) {
        Box(Modifier.fillMaxWidth().height(206.dp)) {
            Box(Modifier.fillMaxWidth().height(170.dp).background(Color.Black)) {
                Image(painterResource(R.drawable.dev_bg_poster), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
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
            }
            Image(
                painterResource(R.drawable.dev_avatar), null,
                Modifier.align(Alignment.BottomStart).padding(start = 18.dp).size(72.dp).clip(CircleShape).border(4.dp, surface, CircleShape),
                contentScale = ContentScale.Crop,
            )
        }
        Text("EQSVSALL", fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 18.dp, top = 6.dp))
        Text("Pembuat Vrest", fontSize = 14.sp, modifier = Modifier.padding(start = 18.dp, bottom = 20.dp))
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
