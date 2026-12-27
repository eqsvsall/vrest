package com.vrest.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.Request

object Downloader {
    private const val QUIET = "progress"
    private const val LOUD = "done_prikitiw"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO) // survives screen changes

    fun start(context: Context, pin: Pin) {
        val ctx = context.applicationContext
        val manager = ctx.getSystemService(NotificationManager::class.java)
        channels(ctx, manager)
        val id = pin.id.hashCode()
        scope.launch {
            var kind = if (pin.video.isEmpty()) "Foto" else "Video"
            manager.notify(id, base(ctx, QUIET, kind, "Mengunduh…").setProgress(0, 0, true).setOngoing(true).build())
            try {
                // grid results often lack the video, so ask for the full pin before deciding
                val full = if (pin.video.contains(".mp4")) pin else runCatching { Api.detail(pin.id) }.getOrDefault(pin)
                val isVideo = full.video.isNotEmpty()
                kind = if (isVideo) "Video" else "Foto"
                val url = if (isVideo) mp4(full.video) ?: error("Video ini hanya tersedia streaming") else full.image
                val uri = save(ctx, url, pin.id, isVideo)
                val mime = if (isVideo) "video/*" else "image/*"
                val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                val tap = PendingIntent.getActivity(ctx, id, view, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                manager.cancel(id) // a fresh post on the loud channel, so the sound plays
                manager.notify(id + 1, base(ctx, LOUD, kind, "$kind selesai diunduh. Ketuk untuk membuka.").setContentIntent(tap).setAutoCancel(true).build())
            } catch (e: Exception) {
                manager.cancel(id)
                manager.notify(id + 1, base(ctx, LOUD, kind, "Gagal: ${e.message ?: "coba lagi"}").setAutoCancel(true).build())
            }
        }
    }

    private fun base(ctx: Context, channel: String, kind: String, text: String) = Notification.Builder(ctx, channel)
        .setSmallIcon(R.drawable.ic_notif)
        .setLargeIcon(BitmapFactory.decodeResource(ctx.resources, R.drawable.logo))
        .setSubText("from Vrest")
        .setContentTitle("Vrest $kind")
        .setContentText(text)
        .setColor(0xFF4150E0.toInt())

    private fun channels(ctx: Context, manager: NotificationManager) {
        manager.createNotificationChannel(NotificationChannel(QUIET, "Proses unduhan", NotificationManager.IMPORTANCE_LOW))
        val loud = NotificationChannel(LOUD, "Unduhan selesai", NotificationManager.IMPORTANCE_HIGH)
        loud.setSound(
            Uri.parse("android.resource://${ctx.packageName}/raw/prikitiw"),
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build(),
        )
        manager.createNotificationChannel(loud)
    }

    private fun request(url: String) = Request.Builder().url(url).header("User-Agent", UA).header("Referer", "https://www.pinterest.com/")

    /** Direct mp4 for a video url. For HLS, try the mp4 files Pinterest usually keeps next to the playlist. */
    private fun mp4(url: String): String? {
        if (url.contains(".mp4")) return url
        val plain = url.replace(Regex("_\\d+w?(?=\\.m3u8)"), "").replace(".m3u8", ".mp4")
        val candidates = listOf("720p", "expMp4", "480p").map { plain.replace("/hls/", "/$it/") } +
            plain.replace("/hls/", "/expMp4/").replace(".mp4", "_720w.mp4")
        return candidates.firstOrNull { c ->
            runCatching { Api.http.newCall(request(c).head().build()).execute().use { it.isSuccessful } }.getOrDefault(false)
        }
    }

    private fun save(ctx: Context, url: String, id: String, video: Boolean): Uri {
        Api.http.newCall(request(url).build()).execute().use { res ->
            if (!res.isSuccessful) error("HTTP ${res.code}")
            val ext = if (video) "mp4" else url.substringAfterLast('.').take(4)
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "vrest_${id}_${System.currentTimeMillis()}.$ext")
                put(MediaStore.MediaColumns.MIME_TYPE, if (video) "video/mp4" else if (ext == "png") "image/png" else if (ext == "gif") "image/gif" else "image/jpeg")
                put(MediaStore.MediaColumns.RELATIVE_PATH, if (video) "Movies/Vrest" else "Pictures/Vrest")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val collection = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val uri = ctx.contentResolver.insert(collection, values) ?: error("Tidak bisa menyimpan")
            try {
                ctx.contentResolver.openOutputStream(uri)!!.use { out -> res.body!!.byteStream().copyTo(out) }
            } catch (e: Exception) {
                ctx.contentResolver.delete(uri, null, null)
                throw e
            }
            ctx.contentResolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            return uri
        }
    }
}
