package com.cineworm.tv

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageButton
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/**
 * Full-screen playback with fully custom Netflix-style controls.
 * The default PlayerView controller is disabled; this overlay provides
 * title/back hint, centre play-pause and -10/+10, a red seek bar with
 * buffered progress, current/remaining time, quality and subtitle
 * selectors, buffering spinner and an error overlay with Retry/Back.
 *
 * Remote: OK shows controls (or toggles play), Left/Right seek 10s when
 * controls are hidden or the seek bar is focused, Up/Down show controls,
 * Back hides controls first, then exits.
 */
class PlayerActivity : AppCompatActivity() {

    private var player: ExoPlayer? = null
    private lateinit var playerView: PlayerView
    private lateinit var controlsOverlay: View
    private lateinit var buffering: View
    private lateinit var errorContainer: View
    private lateinit var btnPlayPause: ImageButton
    private lateinit var seekBar: SeekBar
    private lateinit var tvCurrentTime: TextView
    private lateinit var tvRemainingTime: TextView
    private lateinit var btnQuality: Button
    private lateinit var btnSubtitles: Button

    private var title: String = ""
    private var streams: List<StreamOption> = emptyList()
    private var subtitles: List<SubtitleOption> = emptyList()
    private var isLive: Boolean = false
    // Random queue (app-open autoplay): on end, roll into another
    // random movie instead of stopping. currentMovieId avoids picking
    // the same title twice in a row.
    private var randomQueue: Boolean = false
    private var currentMovieId: String = ""
    private var advancingToNext: Boolean = false
    private var consecutiveSkips: Int = 0
    private var streamIndex: Int = 0
    private var subtitleIndex: Int = -1
    private val triedStreams = mutableSetOf<Int>()
    private var controlsVisible: Boolean = true
    private var dialogShowing: Boolean = false
    private var seekBarTracking: Boolean = false
    private var resumePlayWhenReady: Boolean = true
    private var embedWebView: WebView? = null
    private var embedOverlay: View? = null
    private var embedMode: Boolean = false
    private var embedPlaying: Boolean = true
    private var embedOverlayVisible: Boolean = true
    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    private val handler = Handler(Looper.getMainLooper())
    private val hideControlsRunnable = Runnable {
        when {
            dialogShowing || seekBarTracking -> scheduleHideControls()
            isCurrentlyPlaying() -> hideControls()
            // Paused: controls may stay. Hiding resumes when play restarts
            // (onIsPlayingChanged / EmbedBridge.onState / toggle handlers).
            else -> Unit
        }
    }

    private fun isCurrentlyPlaying(): Boolean =
        if (embedMode) embedPlaying else player?.isPlaying == true
    private val progressRunnable = object : Runnable {
        override fun run() {
            updateProgress()
            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_player)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        streams = Playback.parseStreams(intent.getStringExtra(EXTRA_STREAMS))
        subtitles = Playback.parseSubtitles(intent.getStringExtra(EXTRA_SUBTITLES))
        isLive = intent.getBooleanExtra(EXTRA_IS_LIVE, false)
        randomQueue = intent.getBooleanExtra(EXTRA_RANDOM_QUEUE, false)
        currentMovieId = intent.getStringExtra(EXTRA_MOVIE_ID).orEmpty()
        consecutiveSkips = intent.getIntExtra(EXTRA_SKIPS, 0)
        // First subtitle track on by default, like most players.
        subtitleIndex = if (subtitles.isEmpty()) -1 else 0

        bindViews()
        val first = streams.firstOrNull()?.url.orEmpty()
        embedMode = Playback.isYouTube(first) || Playback.isVimeo(first)
        if (embedMode) {
            setupEmbedPlayer(first)
        } else {
            setupControls()
            setupPlayer()
            showControls(focusPlay = true)
        }
    }

    override fun onResume() {
        super.onResume()
        enterImmersive()
        player?.playWhenReady = resumePlayWhenReady
        if (embedMode) {
            scheduleHideControls()
            embedWebView?.onResume()
            embedWebView?.evaluateJavascript("window.cwPlay && cwPlay()", null)
        }
    }

    override fun onPause() {
        super.onPause()
        player?.let {
            resumePlayWhenReady = it.playWhenReady
            it.pause()
        }
        if (embedMode) {
            embedWebView?.evaluateJavascript("window.cwPause && cwPause()", null)
            embedWebView?.onPause()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        embedWebView?.apply {
            stopLoading()
            loadUrl("about:blank")
            destroy()
        }
        embedWebView = null
        playerView.player = null
        player?.release()
        player = null
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enterImmersive()
    }

    private fun enterImmersive() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    private fun bindViews() {
        playerView = findViewById(R.id.playerView)
        controlsOverlay = findViewById(R.id.controlsOverlay)
        buffering = findViewById(R.id.progressBuffering)
        errorContainer = findViewById(R.id.playerErrorContainer)
        btnPlayPause = findViewById(R.id.btnPlayPause)
        seekBar = findViewById(R.id.seekBar)
        tvCurrentTime = findViewById(R.id.tvCurrentTime)
        tvRemainingTime = findViewById(R.id.tvRemainingTime)
        btnQuality = findViewById(R.id.btnQuality)
        btnSubtitles = findViewById(R.id.btnSubtitles)
        findViewById<TextView>(R.id.tvPlayerTitle).text = Ui.clean(title)
    }

    private fun setupControls() {
        playerView.useController = false
        playerView.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
        playerView.isFocusable = true
        playerView.setOnClickListener {
            // Tap shows controls and restarts auto-hide (dispatchTouchEvent
            // does the same for touches over child views / the embed).
            showControls(focusPlay = false)
        }

        findViewById<View>(R.id.btnPlayerBack).setOnClickListener { finish() }
        btnPlayPause.setOnClickListener { togglePlayPause() }
        findViewById<View>(R.id.btnRewind).setOnClickListener { seekBy(-SEEK_STEP_MS) }
        findViewById<View>(R.id.btnForward).setOnClickListener { seekBy(SEEK_STEP_MS) }
        findViewById<Button>(R.id.btnPlayerRetry).setOnClickListener { retry() }
        findViewById<Button>(R.id.btnPlayerExit).setOnClickListener { finish() }

        if (isLive) {
            findViewById<View>(R.id.btnRewind).visibility = View.GONE
            findViewById<View>(R.id.btnForward).visibility = View.GONE
            findViewById<View>(R.id.tvLiveBadge).visibility = View.VISIBLE
            seekBar.isEnabled = false
            seekBar.isFocusable = false
            tvRemainingTime.visibility = View.GONE
        }

        btnQuality.visibility = if (streams.size > 1) View.VISIBLE else View.GONE
        btnQuality.setOnClickListener { showQualityDialog() }
        btnSubtitles.visibility = if (subtitles.isNotEmpty()) View.VISIBLE else View.GONE
        btnSubtitles.setOnClickListener { showSubtitleDialog() }
        updateSelectorLabels()

        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    val duration = player?.duration ?: 0
                    if (duration > 0) {
                        tvCurrentTime.text = formatTime(duration * progress / SEEK_MAX)
                    }
                    scheduleHideControls()
                }
            }

            override fun onStartTrackingTouch(bar: SeekBar) {
                seekBarTracking = true
                handler.removeCallbacks(hideControlsRunnable)
            }

            override fun onStopTrackingTouch(bar: SeekBar) {
                seekBarTracking = false
                val duration = player?.duration ?: 0
                if (duration > 0) {
                    player?.seekTo(duration * bar.progress / SEEK_MAX)
                }
                scheduleHideControls()
            }
        })
    }

    private fun setupPlayer() {
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                15_000,  // min buffer
                50_000,  // max buffer
                2_500,   // buffer before first play
                5_000    // buffer before re-play after a stall
            )
            .build()
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(
                "Mozilla/5.0 (Linux; Android 13; Android TV) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/120.0 Safari/537.36 CinewormTV/4.0"
            )
            .setDefaultRequestProperties(
                mapOf("Referer" to Config.BASE_URL, "Origin" to Config.BASE_URL.trimEnd('/'))
            )
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(20_000)
            .setReadTimeoutMs(30_000)
        val exoPlayer = ExoPlayer.Builder(this)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpFactory))
            .build()
        player = exoPlayer
        playerView.player = exoPlayer

        exoPlayer.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                buffering.visibility =
                    if (playbackState == Player.STATE_BUFFERING) View.VISIBLE else View.GONE
                if (playbackState == Player.STATE_ENDED) {
                    if (randomQueue) playNextRandomMovie()
                    else showControls(focusPlay = true)
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updatePlayPauseIcon()
                if (isPlaying) {
                    consecutiveSkips = 0
                    scheduleHideControls()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                buffering.visibility = View.GONE
                // Fall through to the next quality/server before giving up.
                triedStreams += streamIndex
                val next = streams.indices.firstOrNull { it !in triedStreams }
                if (next != null) {
                    streamIndex = next
                    updateSelectorLabels()
                    startStream(resumePositionMs = 0)
                } else {
                    Log.e("CinewormPlayer", "Playback failed: " + error.errorCodeName, error)
                    // Random queue: a broken title must not stop the TV.
                    // Skip to another random movie, but only a few times
                    // in a row so a dead network cannot loop forever.
                    if (randomQueue && consecutiveSkips < MAX_RANDOM_SKIPS) {
                        playNextRandomMovie(skip = true)
                    } else {
                        showError(error.errorCodeName)
                    }
                }
            }
        })

        if (streams.isEmpty()) {
            showError()
            return
        }
        startStream(resumePositionMs = 0)
        handler.post(progressRunnable)
    }

    private fun buildMediaItem(): MediaItem {
        val url = streams[streamIndex].url
        val builder = MediaItem.Builder().setUri(url)
        streamMimeType(url)?.let { builder.setMimeType(it) }
        val subtitle = subtitles.getOrNull(subtitleIndex)
        if (subtitle != null) {
            val config = MediaItem.SubtitleConfiguration.Builder(Uri.parse(subtitle.url))
                .setMimeType(subtitleMimeType(subtitle.url))
                .setLanguage(subtitle.label)
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
            builder.setSubtitleConfigurations(listOf(config))
        }
        return builder.build()
    }

    /** Explicit mime so extension-less HLS/DASH endpoints still parse. */
    private fun streamMimeType(url: String): String? {
        val u = url.lowercase()
        return when {
            ".m3u8" in u -> MimeTypes.APPLICATION_M3U8
            ".mpd" in u -> MimeTypes.APPLICATION_MPD
            ".mp4" in u || ".m4v" in u -> MimeTypes.VIDEO_MP4
            ".webm" in u -> MimeTypes.VIDEO_WEBM
            ".mkv" in u -> MimeTypes.VIDEO_MATROSKA
            else -> null
        }
    }

    private fun subtitleMimeType(url: String): String {
        val path = url.substringBefore('?').lowercase()
        return when {
            path.endsWith(".vtt") -> MimeTypes.TEXT_VTT
            path.endsWith(".srt") -> MimeTypes.APPLICATION_SUBRIP
            path.endsWith(".ass") || path.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            path.endsWith(".ttml") || path.endsWith(".dfxp") -> MimeTypes.APPLICATION_TTML
            else -> MimeTypes.APPLICATION_SUBRIP
        }
    }

    /** (Re)starts the current stream, keeping position on quality/subtitle switch. */
    private fun startStream(resumePositionMs: Long) {
        val p = player ?: return
        val wasPlaying = p.playWhenReady
        p.setMediaItem(buildMediaItem(), resumePositionMs)
        p.prepare()
        p.playWhenReady = wasPlaying || resumePositionMs == 0L
        updatePlayPauseIcon()
    }

    /**
     * Random queue: fetch the movie list fresh, pick a random title
     * (never the one that just played) and open it in a new player,
     * finishing this one so Back still returns to the menu. Works for
     * both ExoPlayer streams and YouTube/Vimeo embeds, since the new
     * player re-decides the mode from the new stream. Candidates with
     * no playable stream are skipped; if nothing can be loaded the
     * normal error overlay is shown instead of looping.
     */
    private fun playNextRandomMovie(skip: Boolean = false) {
        if (advancingToNext) return
        advancingToNext = true
        buffering.visibility = View.VISIBLE
        errorContainer.visibility = View.GONE
        val skips = if (skip) consecutiveSkips + 1 else 0
        lifecycleScope.launch {
            val catalogue = runCatching { ApiClient.movies() }.getOrDefault(emptyList())
            val candidates = catalogue
                .filter { it.id != currentMovieId }
                .shuffled()
                .take(MAX_RANDOM_ATTEMPTS)
            for (item in candidates) {
                val details = runCatching { ApiClient.movieDetails(item.id) }.getOrNull()
                if (details != null && details.streams.isNotEmpty()) {
                    val next = Intent(this@PlayerActivity, PlayerActivity::class.java)
                    next.putExtra(EXTRA_TITLE, Ui.clean(details.title.ifBlank { item.title }))
                    next.putExtra(EXTRA_STREAMS, Playback.streamsToJson(details.streams))
                    next.putExtra(EXTRA_SUBTITLES, Playback.subtitlesToJson(details.subtitles))
                    next.putExtra(EXTRA_IS_LIVE, false)
                    next.putExtra(EXTRA_RANDOM_QUEUE, true)
                    next.putExtra(EXTRA_MOVIE_ID, item.id)
                    next.putExtra(EXTRA_SKIPS, skips)
                    startActivity(next)
                    finish()
                    return@launch
                }
            }
            advancingToNext = false
            buffering.visibility = View.GONE
            showError()
        }
    }

    private fun retry() {
        if (randomQueue) {
            // Queue could not load a next movie: try the queue again.
            consecutiveSkips = 0
            playNextRandomMovie()
            return
        }
        errorContainer.visibility = View.GONE
        triedStreams.clear()
        streamIndex = 0
        updateSelectorLabels()
        startStream(resumePositionMs = 0)
        showControls(focusPlay = true)
    }

    private fun showError(reason: String = "") {
        findViewById<TextView>(R.id.tvPlayerError).text =
            if (reason.isBlank()) getString(R.string.player_error)
            else getString(R.string.player_error) + "\n(" + reason + ")"
        findViewById<Button>(R.id.btnPlayerOpenExternal).visibility = View.GONE
        errorContainer.visibility = View.VISIBLE
        controlsOverlay.visibility = View.GONE
        if (embedMode) {
            embedOverlay?.visibility = View.GONE
            embedOverlayVisible = false
            embedWebView?.visibility = View.GONE
        }
        controlsVisible = false
        findViewById<Button>(R.id.btnPlayerRetry).requestFocus()
    }

    // ------------------------------------------------------------- controls

    private fun showControls(focusPlay: Boolean) {
        if (errorContainer.visibility == View.VISIBLE) return
        if (embedMode) {
            showEmbedOverlay(focusPlay)
            return
        }
        controlsVisible = true
        controlsOverlay.animate().cancel()
        controlsOverlay.visibility = View.VISIBLE
        controlsOverlay.animate().alpha(1f).setDuration(200).start()
        if (focusPlay) btnPlayPause.requestFocus()
        scheduleHideControls()
    }

    private fun hideControls() {
        handler.removeCallbacks(hideControlsRunnable)
        if (embedMode) {
            hideEmbedOverlay()
            return
        }
        controlsVisible = false
        controlsOverlay.animate().cancel()
        controlsOverlay.animate().alpha(0f).setDuration(250).withEndAction {
            if (!controlsVisible) controlsOverlay.visibility = View.GONE
        }.start()
        // Move focus to the player surface so D-pad keys keep arriving
        // and are never trapped inside a hidden overlay.
        playerView.requestFocus()
    }

    private fun showEmbedOverlay(focusPlay: Boolean) {
        val overlay = embedOverlay ?: return
        embedOverlayVisible = true
        overlay.animate().cancel()
        overlay.visibility = View.VISIBLE
        overlay.animate().alpha(1f).setDuration(200).start()
        if (focusPlay) {
            findViewById<View>(R.id.btnEmbedPlayPause).requestFocus()
        }
        scheduleHideControls()
    }

    private fun hideEmbedOverlay() {
        val overlay = embedOverlay ?: return
        embedOverlayVisible = false
        overlay.animate().cancel()
        overlay.animate().alpha(0f).setDuration(250).withEndAction {
            if (!embedOverlayVisible) overlay.visibility = View.GONE
        }.start()
        embedWebView?.requestFocus()
    }

    private fun scheduleHideControls() {
        handler.removeCallbacks(hideControlsRunnable)
        val visible = if (embedMode) embedOverlayVisible else controlsVisible
        if (visible) handler.postDelayed(hideControlsRunnable, AUTO_HIDE_MS)
    }

    /**
     * Any tap on the player surface brings the overlay back (or keeps it
     * up) and restarts the auto-hide timer. Runs before children consume
     * the touch, so it works over the WebView embed too.
     */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN &&
            errorContainer.visibility != View.VISIBLE
        ) {
            val visible = if (embedMode) embedOverlayVisible else controlsVisible
            if (!visible) showControls(focusPlay = false)
            else scheduleHideControls()
        }
        return super.dispatchTouchEvent(event)
    }

    private fun togglePlayPause() {
        val p = player ?: return
        if (p.playbackState == Player.STATE_ENDED) {
            p.seekTo(0)
            p.playWhenReady = true
        } else {
            p.playWhenReady = !p.playWhenReady
        }
        updatePlayPauseIcon()
        if (p.playWhenReady) scheduleHideControls()
        else {
            handler.removeCallbacks(hideControlsRunnable)
            showControls(focusPlay = false)
            handler.removeCallbacks(hideControlsRunnable)
        }
    }

    private fun updatePlayPauseIcon() {
        val playing = player?.playWhenReady == true &&
            player?.playbackState != Player.STATE_ENDED
        btnPlayPause.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
        btnPlayPause.contentDescription =
            getString(if (playing) R.string.pause else R.string.play)
    }

    private fun seekBy(deltaMs: Long) {
        val p = player ?: return
        if (isLive) return
        val duration = p.duration
        var target = p.currentPosition + deltaMs
        if (target < 0) target = 0
        if (duration > 0 && target > duration) target = duration
        p.seekTo(target)
        updateProgress()
        scheduleHideControls()
    }

    private fun updateProgress() {
        val p = player ?: return
        if (isLive || p.duration <= 0) {
            tvCurrentTime.text = formatTime(p.currentPosition.coerceAtLeast(0))
            if (isLive) seekBar.progress = SEEK_MAX
            return
        }
        val duration = p.duration
        val position = p.currentPosition.coerceIn(0, duration)
        if (!seekBarTracking) {
            seekBar.progress = (position * SEEK_MAX / duration).toInt()
        }
        seekBar.secondaryProgress =
            (p.bufferedPosition.coerceIn(0, duration) * SEEK_MAX / duration).toInt()
        tvCurrentTime.text = formatTime(position)
        tvRemainingTime.text = "-" + formatTime(duration - position)
    }

    private fun formatTime(ms: Long): String {
        val totalSeconds = (ms / 1000).coerceAtLeast(0)
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds)
        else "%d:%02d".format(minutes, seconds)
    }

    private fun updateSelectorLabels() {
        streams.getOrNull(streamIndex)?.let {
            btnQuality.text = getString(R.string.quality) + ": " + it.label
        }
        val subLabel = subtitles.getOrNull(subtitleIndex)?.label
            ?: getString(R.string.subtitles_off)
        btnSubtitles.text = getString(R.string.subtitles) + ": " + subLabel
    }

    private fun showQualityDialog() {
        val labels = streams.mapIndexed { index, option ->
            (if (index == streamIndex) "✓ " else "") + option.label
        }.toTypedArray()
        dialogShowing = true
        AlertDialog.Builder(this, R.style.Theme_CinewormTV_Dialog)
            .setTitle(R.string.quality)
            .setItems(labels) { _, which ->
                if (which != streamIndex) {
                    streamIndex = which
                    triedStreams.clear()
                    updateSelectorLabels()
                    startStream(resumePositionMs = player?.currentPosition ?: 0)
                }
            }
            .setOnDismissListener {
                dialogShowing = false
                scheduleHideControls()
            }
            .show()
    }

    private fun showSubtitleDialog() {
        val options = listOf(getString(R.string.subtitles_off)) + subtitles.map { it.label }
        val labels = options.mapIndexed { index, label ->
            (if (index - 1 == subtitleIndex) "✓ " else "") + label
        }.toTypedArray()
        dialogShowing = true
        AlertDialog.Builder(this, R.style.Theme_CinewormTV_Dialog)
            .setTitle(R.string.subtitles)
            .setItems(labels) { _, which ->
                val chosen = which - 1
                if (chosen != subtitleIndex) {
                    subtitleIndex = chosen
                    updateSelectorLabels()
                    startStream(resumePositionMs = player?.currentPosition ?: 0)
                }
            }
            .setOnDismissListener {
                dialogShowing = false
                scheduleHideControls()
            }
            .show()
    }

    // ------------------------------------------------------------- remote

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(event)
        if (dialogShowing) return super.dispatchKeyEvent(event)

        if (embedMode) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_BACK -> {
                    when {
                        customView != null -> exitEmbedFullscreen()
                        embedOverlayVisible && embedPlaying -> hideControls()
                        else -> finish()
                    }
                    return true
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    if (!embedOverlayVisible) {
                        showControls(focusPlay = true)
                        return true
                    }
                    if (currentFocus == null || currentFocus == embedWebView) {
                        toggleEmbedPlayPause()
                        return true
                    }
                    scheduleHideControls()
                }
                else -> {
                    // Any D-pad / remote key brings the top bar back.
                    if (!embedOverlayVisible) showControls(focusPlay = true)
                    else scheduleHideControls()
                }
            }
            return super.dispatchKeyEvent(event)
        }
        when (event.keyCode) {
            KeyEvent.KEYCODE_BACK -> {
                if (errorContainer.visibility == View.VISIBLE) {
                    finish()
                } else if (controlsVisible) {
                    hideControls()
                } else {
                    finish()
                }
                return true
            }
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY,
            KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                togglePlayPause()
                showControls(focusPlay = false)
                return true
            }
            KeyEvent.KEYCODE_MEDIA_REWIND -> {
                seekBy(-SEEK_STEP_MS)
                showControls(focusPlay = false)
                return true
            }
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                seekBy(SEEK_STEP_MS)
                showControls(focusPlay = false)
                return true
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_SPACE -> {
                if (!controlsVisible) {
                    showControls(focusPlay = true)
                    return true
                }
                if (currentFocus == null || currentFocus == playerView) {
                    togglePlayPause()
                    return true
                }
                scheduleHideControls()
                return super.dispatchKeyEvent(event)
            }
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                val delta = if (event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                    -SEEK_STEP_MS
                } else {
                    SEEK_STEP_MS
                }
                if (!controlsVisible) {
                    seekBy(delta)
                    showControls(focusPlay = false)
                    return true
                }
                if (currentFocus == seekBar) {
                    seekBy(delta)
                    return true
                }
                scheduleHideControls()
                return super.dispatchKeyEvent(event)
            }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (!controlsVisible) {
                    showControls(focusPlay = true)
                    return true
                }
                scheduleHideControls()
                return super.dispatchKeyEvent(event)
            }
        }
        if (controlsVisible) scheduleHideControls()
        return super.dispatchKeyEvent(event)
    }


    // ------------------------------------------------- embedded YT/Vimeo

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupEmbedPlayer(url: String) {
        playerView.visibility = View.GONE
        controlsOverlay.visibility = View.GONE
        val web = findViewById<WebView>(R.id.embedWebView)
        val overlay = findViewById<View>(R.id.embedOverlay)
        embedWebView = web
        embedOverlay = overlay
        web.visibility = View.VISIBLE
        overlay.visibility = View.VISIBLE
        findViewById<TextView>(R.id.tvEmbedTitle).text = Ui.clean(title)
        findViewById<View>(R.id.btnEmbedBack).setOnClickListener { finish() }
        findViewById<View>(R.id.btnEmbedPlayPause).setOnClickListener {
            toggleEmbedPlayPause()
        }
        embedOverlayVisible = true
        overlay.alpha = 1f
        scheduleHideControls()
        buffering.visibility = View.VISIBLE
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            userAgentString = "Mozilla/5.0 (Linux; Android 13; Android TV) " +
                "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36"
        }
        web.addJavascriptInterface(EmbedBridge(), "CinewormBridge")
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, pageUrl: String?) {
                buffering.visibility = View.GONE
                scheduleHideControls()
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                customView = view
                customViewCallback = callback
                (window.decorView as FrameLayout).addView(
                    view,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                )
                enterImmersive()
            }

            override fun onHideCustomView() = exitEmbedFullscreen()
        }
        val html = if (Playback.isYouTube(url)) {
            youTubeEmbedHtml(Playback.youTubeId(url).orEmpty())
        } else {
            vimeoEmbedHtml(Playback.vimeoId(url).orEmpty())
        }
        web.loadDataWithBaseURL(
            Config.BASE_URL, html, "text/html", "UTF-8", null
        )
        findViewById<View>(R.id.btnEmbedPlayPause).requestFocus()
    }

    private fun exitEmbedFullscreen() {
        val view = customView ?: return
        (window.decorView as FrameLayout).removeView(view)
        customView = null
        customViewCallback?.onCustomViewHidden()
        customViewCallback = null
    }

    private fun toggleEmbedPlayPause() {
        embedPlaying = !embedPlaying
        embedWebView?.evaluateJavascript(
            if (embedPlaying) "window.cwPlay && cwPlay()" else "window.cwPause && cwPause()",
            null
        )
        updateEmbedIcon()
        if (embedPlaying) {
            showControls(focusPlay = false)
        } else {
            // Paused: keep the top bar up until play resumes.
            showControls(focusPlay = false)
            handler.removeCallbacks(hideControlsRunnable)
        }
    }

    private fun updateEmbedIcon() {
        val btn = findViewById<android.widget.ImageButton>(R.id.btnEmbedPlayPause)
        btn.setImageResource(if (embedPlaying) R.drawable.ic_pause else R.drawable.ic_play)
        btn.contentDescription =
            getString(if (embedPlaying) R.string.pause else R.string.play)
    }

    inner class EmbedBridge {
        @JavascriptInterface
        fun onState(playing: Boolean) {
            runOnUiThread {
                embedPlaying = playing
                updateEmbedIcon()
                buffering.visibility = View.GONE
                if (playing) {
                    consecutiveSkips = 0
                    scheduleHideControls()
                } else handler.removeCallbacks(hideControlsRunnable)
            }
        }

        /** YouTube state 0 / Vimeo 'ended': roll into the next random movie. */
        @JavascriptInterface
        fun onEnded() {
            runOnUiThread {
                embedPlaying = false
                if (randomQueue) playNextRandomMovie()
                else showControls(focusPlay = true)
            }
        }

        @JavascriptInterface
        fun onEmbedError(code: String) {
            runOnUiThread {
                Log.e("CinewormPlayer", "Embed error: $code")
                buffering.visibility = View.GONE
                // Random queue: skip a blocked/broken embed instead of
                // stopping, with the same few-in-a-row limit.
                if (randomQueue && consecutiveSkips < MAX_RANDOM_SKIPS) {
                    playNextRandomMovie(skip = true)
                } else {
                    showEmbedBlocked()
                }
            }
        }
    }

    /** Owner blocked embedding: clear message + external fallback only. */
    private fun showEmbedBlocked() {
        findViewById<TextView>(R.id.tvPlayerError).text =
            getString(R.string.embed_blocked)
        val openBtn = findViewById<Button>(R.id.btnPlayerOpenExternal)
        val first = streams.firstOrNull()?.url.orEmpty()
        openBtn.text = getString(
            if (Playback.isYouTube(first)) R.string.open_in_youtube
            else R.string.open_external
        )
        openBtn.visibility = View.VISIBLE
        openBtn.setOnClickListener {
            val target = if (Playback.isYouTube(first)) {
                Playback.youTubeWatchUrl(first)
            } else first
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)))
            }
        }
        findViewById<Button>(R.id.btnPlayerRetry).visibility = View.GONE
        handler.removeCallbacks(hideControlsRunnable)
        embedOverlay?.visibility = View.GONE
        embedOverlayVisible = false
        errorContainer.visibility = View.VISIBLE
        openBtn.requestFocus()
    }

    private fun youTubeEmbedHtml(videoId: String): String = """
        <!DOCTYPE html><html><head><meta name="viewport"
        content="width=device-width,initial-scale=1">
        <style>html,body{margin:0;padding:0;background:#000;height:100%}
        #player{width:100%;height:100%}</style></head><body>
        <div id="player"></div>
        <script src="https://www.youtube.com/iframe_api"></script>
        <script>
        var player;
        function onYouTubeIframeAPIReady(){
          player=new YT.Player('player',{videoId:'$videoId',
            playerVars:{autoplay:1,playsinline:1,modestbranding:1,rel:0,controls:1},
            events:{onReady:function(e){e.target.playVideo();},
              onStateChange:function(e){
                if(window.CinewormBridge){
                  CinewormBridge.onState(e.data===1);
                  if(e.data===0) CinewormBridge.onEnded();
                }},
              onError:function(e){
                if(window.CinewormBridge) CinewormBridge.onEmbedError('YT_'+e.data);}}});
        }
        function cwPlay(){if(player&&player.playVideo)player.playVideo();}
        function cwPause(){if(player&&player.pauseVideo)player.pauseVideo();}
        </script></body></html>
    """.trimIndent()

    private fun vimeoEmbedHtml(videoId: String): String = """
        <!DOCTYPE html><html><head><meta name="viewport"
        content="width=device-width,initial-scale=1">
        <style>html,body{margin:0;padding:0;background:#000;height:100%}
        iframe{width:100%;height:100%;border:0}</style></head><body>
        <iframe id="player" allow="autoplay; fullscreen; picture-in-picture"
        allowfullscreen
        src="https://player.vimeo.com/video/$videoId?autoplay=1&playsinline=1"></iframe>
        <script src="https://player.vimeo.com/api/player.js"></script>
        <script>
        var player=new Vimeo.Player(document.getElementById('player'));
        player.on('play',function(){
          if(window.CinewormBridge)CinewormBridge.onState(true);});
        player.on('pause',function(){
          if(window.CinewormBridge)CinewormBridge.onState(false);});
        player.on('ended',function(){
          if(window.CinewormBridge)CinewormBridge.onEnded();});
        player.on('error',function(e){
          if(window.CinewormBridge)CinewormBridge.onEmbedError('VIMEO_'+e.name);});
        function cwPlay(){player.play();}
        function cwPause(){player.pause();}
        </script></body></html>
    """.trimIndent()

    companion object {
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_STREAMS = "extra_streams"
        const val EXTRA_SUBTITLES = "extra_subtitles"
        const val EXTRA_IS_LIVE = "extra_is_live"
        const val EXTRA_RANDOM_QUEUE = "extra_random_queue"
        const val EXTRA_MOVIE_ID = "extra_movie_id"
        const val EXTRA_SKIPS = "extra_skips"
        private const val MAX_RANDOM_ATTEMPTS = 8
        private const val MAX_RANDOM_SKIPS = 5
        private const val SEEK_STEP_MS = 10_000L
        private const val SEEK_MAX = 1000
        private const val AUTO_HIDE_MS = 3000L
    }
}
