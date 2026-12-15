package com.cineworm.tv

import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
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
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView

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
    private var streamIndex: Int = 0
    private var subtitleIndex: Int = -1
    private val triedStreams = mutableSetOf<Int>()
    private var controlsVisible: Boolean = true
    private var dialogShowing: Boolean = false
    private var seekBarTracking: Boolean = false
    private var resumePlayWhenReady: Boolean = true

    private val handler = Handler(Looper.getMainLooper())
    private val hideControlsRunnable = Runnable {
        val p = player
        if (p != null && p.isPlaying && !dialogShowing) {
            hideControls()
        } else {
            scheduleHideControls()
        }
    }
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
        // First subtitle track on by default, like most players.
        subtitleIndex = if (subtitles.isEmpty()) -1 else 0

        bindViews()
        setupControls()
        setupPlayer()
        showControls(focusPlay = true)
    }

    override fun onResume() {
        super.onResume()
        enterImmersive()
        player?.playWhenReady = resumePlayWhenReady
    }

    override fun onPause() {
        super.onPause()
        player?.let {
            resumePlayWhenReady = it.playWhenReady
            it.pause()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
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
            if (controlsVisible) hideControls() else showControls(focusPlay = false)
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
        val exoPlayer = ExoPlayer.Builder(this)
            .setLoadControl(loadControl)
            .build()
        player = exoPlayer
        playerView.player = exoPlayer

        exoPlayer.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                buffering.visibility =
                    if (playbackState == Player.STATE_BUFFERING) View.VISIBLE else View.GONE
                if (playbackState == Player.STATE_ENDED) showControls(focusPlay = true)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updatePlayPauseIcon()
                if (isPlaying) scheduleHideControls()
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
                    showError()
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
        val builder = MediaItem.Builder().setUri(streams[streamIndex].url)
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

    private fun retry() {
        errorContainer.visibility = View.GONE
        triedStreams.clear()
        streamIndex = 0
        updateSelectorLabels()
        startStream(resumePositionMs = 0)
        showControls(focusPlay = true)
    }

    private fun showError() {
        errorContainer.visibility = View.VISIBLE
        controlsOverlay.visibility = View.GONE
        controlsVisible = false
        findViewById<Button>(R.id.btnPlayerRetry).requestFocus()
    }

    // ------------------------------------------------------------- controls

    private fun showControls(focusPlay: Boolean) {
        if (errorContainer.visibility == View.VISIBLE) return
        controlsVisible = true
        controlsOverlay.visibility = View.VISIBLE
        controlsOverlay.animate().alpha(1f).setDuration(200).start()
        if (focusPlay) btnPlayPause.requestFocus()
        scheduleHideControls()
    }

    private fun hideControls() {
        controlsVisible = false
        handler.removeCallbacks(hideControlsRunnable)
        controlsOverlay.animate().alpha(0f).setDuration(200).withEndAction {
            if (!controlsVisible) controlsOverlay.visibility = View.GONE
        }.start()
        playerView.requestFocus()
    }

    private fun scheduleHideControls() {
        handler.removeCallbacks(hideControlsRunnable)
        if (controlsVisible) handler.postDelayed(hideControlsRunnable, AUTO_HIDE_MS)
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
        scheduleHideControls()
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

    companion object {
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_STREAMS = "extra_streams"
        const val EXTRA_SUBTITLES = "extra_subtitles"
        const val EXTRA_IS_LIVE = "extra_is_live"
        private const val SEEK_STEP_MS = 10_000L
        private const val SEEK_MAX = 1000
        private const val AUTO_HIDE_MS = 4000L
    }
}
