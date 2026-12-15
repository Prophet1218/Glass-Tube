package com.example.glasstube

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Binder
import android.os.IBinder
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import org.schabi.newpipe.extractor.stream.StreamInfo

/**
 * Owns the player, so playback keeps going (with a media notification) when the app is in the
 * background or the screen is off. The player screen binds to it locally and drives the player
 * directly.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    inner class LocalBinder : Binder() {
        val service: PlaybackService get() = this@PlaybackService
    }

    private val binder = LocalBinder()
    lateinit var player: ExoPlayer
        private set
    private var session: MediaSession? = null

    /** The video currently loaded (its YouTube URL), if any. */
    var currentUrl: String? = null
        private set
    var currentInfo: StreamInfo? = null
        private set

    override fun onCreate() {
        super.onCreate()
        // subtitles come as plain WebVTT files: let the text renderer decode them itself
        val renderers = object : androidx.media3.exoplayer.DefaultRenderersFactory(this) {
            override fun buildTextRenderers(
                context: android.content.Context,
                output: androidx.media3.exoplayer.text.TextOutput,
                outputLooper: android.os.Looper,
                extensionRendererMode: Int,
                out: java.util.ArrayList<androidx.media3.exoplayer.Renderer>
            ) {
                out.add(androidx.media3.exoplayer.text.TextRenderer(output, outputLooper).apply {
                    experimentalSetLegacyDecodingEnabled(true)
                })
            }
        }
        player = ExoPlayer.Builder(this, renderers)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
        applyQualityLimit()
        // the SponsorBlock check runs only while a video with segments is playing
        player.addListener(object : androidx.media3.common.Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) = kickSkipLoop()
        })
        val s = MediaSession.Builder(this, player).build()
        session = s
        addSession(s)
    }

    override fun onBind(intent: Intent?): IBinder? {
        if (intent?.action == ACTION_LOCAL) return binder
        return super.onBind(intent)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    /**
     * Automatic quality: up to the resolution chosen in the settings (the short side, so vertical
     * videos get the same quality), regardless of the screen size. Clears a manual choice.
     */
    fun applyQualityLimit() {
        val q = Settings(this).effectiveMaxQuality()
        val long = q * 16 / 9
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearViewportSizeConstraints()
            .setMaxVideoSize(long, long)
            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
            .build()
    }

    private fun metadataOf(info: StreamInfo): MediaMetadata = MediaMetadata.Builder()
        .setTitle(info.name)
        .setArtist(info.uploaderName)
        .setDisplayTitle(info.name)
        .apply {
            Format.pick(info.thumbnails, 720)?.let { setArtworkUri(Uri.parse(it)) }
        }
        .build()

    /** Loads and starts [info]. */
    fun play(info: StreamInfo, startMs: Long = 0L) {
        val source = StreamResolver.build(info, metadataOf(info))
        segments = emptyList()
        skipped.clear()
        currentDownload = null
        applyQualityLimit()
        player.playbackParameters = androidx.media3.common.PlaybackParameters(Settings(this).speedPercent / 100f)
        currentUrl = info.url
        currentInfo = info
        session?.setSessionActivity(openPlayerIntent(info.url))
        if (startMs > 0) player.setMediaSource(source, startMs) else player.setMediaSource(source)
        player.prepare()
        player.playWhenReady = true
    }

    /** Plays a downloaded video. */
    fun playLocal(d: Download, startMs: Long = 0L) {
        applyQualityLimit()
        player.playbackParameters = androidx.media3.common.PlaybackParameters(Settings(this).speedPercent / 100f)
        currentUrl = "local:" + d.id
        currentInfo = null
        currentDownload = d
        session?.setSessionActivity(openPlayerIntent(currentUrl!!))
        player.setMediaSource(StreamResolver.local(this, d), startMs)
        player.prepare()
        player.playWhenReady = true
    }

    var currentDownload: Download? = null
        private set

    // ---- SponsorBlock: segments of the current video, skipped while playing (also in the background)
    var segments: List<Segment> = emptyList()
    var onSkipped: ((Segment) -> Unit)? = null
    private val skipped = HashSet<Segment>()
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val skipLoop = object : Runnable {
        override fun run() {
            // nothing to skip, or paused: stop until playback or the segments change
            if (!player.isPlaying || segments.isEmpty()) return
            val pos = player.currentPosition
            for (s in segments) {
                if (pos >= s.startMs && pos < s.endMs - 500 && s !in skipped) {
                    skipped.add(s)
                    player.seekTo(s.endMs)
                    onSkipped?.invoke(s)
                    break
                }
            }
            handler.postDelayed(this, 400)
        }
    }

    fun updateSegments(list: List<Segment>) {
        segments = list
        skipped.clear()
        kickSkipLoop()
    }

    /** (Re)starts the SponsorBlock check if there is something to skip and the video plays. */
    private fun kickSkipLoop() {
        handler.removeCallbacks(skipLoop)
        if (player.isPlaying && segments.isNotEmpty()) handler.post(skipLoop)
    }

    /** Stops playback and removes the notification. */
    fun stopPlayback() {
        player.stop()
        player.clearMediaItems()
        currentUrl = null
        currentInfo = null
        currentDownload = null
        segments = emptyList()
        stopSelf()
    }

    private fun openPlayerIntent(url: String): PendingIntent {
        val intent = Intent(this, MainActivity::class.java)
            .putExtra(PlayerActivity.EXTRA_URL, url)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // app swiped away from recents: stop instead of playing on invisibly
        stopPlayback()
    }

    override fun onDestroy() {
        handler.removeCallbacks(skipLoop)
        session?.release()
        session = null
        player.release()
        super.onDestroy()
    }

    companion object {
        const val ACTION_LOCAL = "com.example.glasstube.LOCAL_BIND"
    }
}
