package com.cineworm.tv

import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.launch

/**
 * Title page: backdrop with gradient scrim, poster, meta, description,
 * Play, and a related row. Live TV uses the simpler channel variant
 * (logo, category, description, related channels).
 * Back returns to the previous screen with its focus intact.
 */
class DetailsActivity : AppCompatActivity() {

    private lateinit var progress: View
    private lateinit var errorContainer: View
    private lateinit var btnPlay: Button

    private var itemId: String = ""
    private var kind: ItemKind = ItemKind.MOVIE
    private var fallbackTitle: String = ""
    private var fallbackImage: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_details)

        itemId = intent.getStringExtra(EXTRA_ID).orEmpty()
        kind = runCatching {
            ItemKind.valueOf(intent.getStringExtra(EXTRA_KIND).orEmpty())
        }.getOrDefault(ItemKind.MOVIE)
        fallbackTitle = Ui.clean(intent.getStringExtra(EXTRA_TITLE))
        fallbackImage = intent.getStringExtra(EXTRA_IMAGE).orEmpty()

        progress = findViewById(R.id.progressDetails)
        errorContainer = findViewById(R.id.detailsErrorContainer)
        btnPlay = findViewById(R.id.btnDetailsPlay)

        // Show what we already know while details load. Images always
        // centerCrop so there are no black bars, even for channel logos.
        findViewById<TextView>(R.id.tvDetailsTitle).text = fallbackTitle
        Ui.loadImage(findViewById(R.id.ivBackdrop), fallbackImage)
        Ui.loadImage(findViewById(R.id.ivPoster), fallbackImage)
        applyResponsiveLayout()
        btnPlay.isEnabled = false

        findViewById<View>(R.id.btnDetailsBack).setOnClickListener { finish() }
        findViewById<Button>(R.id.btnDetailsErrorBack).setOnClickListener { finish() }
        findViewById<Button>(R.id.btnDetailsRetry).setOnClickListener { loadDetails() }
        loadDetails()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyResponsiveLayout()
    }

    /**
     * Portrait phone: backdrop about 62% of screen width tall, no small
     * poster beside the title (it cramped and cropped badly), title
     * wraps up to 3 lines at phone size, Play stretches full width.
     * Landscape/tablet/TV keep the poster-plus-title header.
     */
    private fun applyResponsiveLayout() {
        val portraitPhone = Ui.isPortraitPhone(this)
        val header = findViewById<View>(R.id.detailsHeader)
        val lp = header.layoutParams
        lp.height = if (portraitPhone) {
            val widthDp = resources.displayMetrics.widthPixels /
                resources.displayMetrics.density
            Ui.dp(this, (widthDp * 0.78f).toInt().coerceIn(240, 340))
        } else {
            resources.getDimensionPixelSize(R.dimen.hero_height)
        }
        header.layoutParams = lp
        findViewById<View>(R.id.ivPoster).visibility =
            if (portraitPhone) View.GONE else View.VISIBLE
        val playLp = btnPlay.layoutParams
        playLp.width = if (portraitPhone) {
            android.view.ViewGroup.LayoutParams.MATCH_PARENT
        } else {
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        }
        btnPlay.layoutParams = playLp
    }

    private fun loadDetails() {
        progress.visibility = View.VISIBLE
        errorContainer.visibility = View.GONE
        lifecycleScope.launch {
            val ok = if (kind == ItemKind.LIVE_TV) loadLive() else loadMovie()
            progress.visibility = View.GONE
            if (!ok) {
                errorContainer.visibility = View.VISIBLE
                findViewById<Button>(R.id.btnDetailsRetry).requestFocus()
            } else {
                btnPlay.requestFocus()
            }
        }
    }

    private suspend fun loadMovie(): Boolean {
        val details = runCatching { ApiClient.movieDetails(itemId) }.getOrNull()
            ?: return false
        val title = Ui.clean(details.title).ifBlank { fallbackTitle }
        findViewById<TextView>(R.id.tvDetailsTitle).text = title
        Ui.loadImage(
            findViewById(R.id.ivBackdrop),
            details.backdropUrl.ifBlank { fallbackImage }
        )
        Ui.loadImage(
            findViewById(R.id.ivPoster),
            details.posterUrl.ifBlank { fallbackImage }
        )
        setTextOrGone(R.id.tvDetailsMeta, details.metaLine())
        setTextOrGone(R.id.tvDetailsGenres, details.genres.map { Ui.clean(it) }.filter { it.isNotBlank() }.distinct().joinToString("  •  "))
        setDescription(details.description)
        setTextOrGone(
            R.id.tvCast,
            if (details.cast.isEmpty()) ""
            else getString(R.string.cast, details.cast.map { Ui.clean(it) }.filter { it.isNotBlank() }.distinct().joinToString(", "))
        )
        setTextOrGone(
            R.id.tvDirector,
            if (details.directors.isEmpty()) ""
            else getString(R.string.director, details.directors.map { Ui.clean(it) }.filter { it.isNotBlank() }.distinct().joinToString(", "))
        )
        bindRelated(details.related, getString(R.string.related))
        btnPlay.isEnabled = true
        btnPlay.setOnClickListener {
            Playback.play(this, title, details.streams, details.subtitles)
        }
        return true
    }

    private suspend fun loadLive(): Boolean {
        val details = runCatching { ApiClient.liveDetails(itemId) }.getOrNull()
            ?: return false
        val title = Ui.clean(details.title).ifBlank { fallbackTitle }
        findViewById<TextView>(R.id.tvDetailsTitle).text = title
        val logo = details.logoUrl.ifBlank { fallbackImage }
        Ui.loadImage(findViewById(R.id.ivBackdrop), logo)
        Ui.loadImage(findViewById(R.id.ivPoster), logo)
        // One meta line only: category if present, else LIVE. Never both
        // "LIVE" and "LIVE TV" stacked as duplicates.
        val category = Ui.clean(details.category)
        setTextOrGone(
            R.id.tvDetailsMeta,
            if (category.isBlank() || category.equals("live", true)) {
                getString(R.string.live_badge)
            } else category
        )
        setTextOrGone(R.id.tvDetailsGenres, "")
        setDescription(details.description)
        setTextOrGone(R.id.tvCast, "")
        setTextOrGone(R.id.tvDirector, "")
        bindRelated(details.related, getString(R.string.related_channels))
        btnPlay.isEnabled = true
        btnPlay.setOnClickListener {
            Playback.play(this, title, details.streams, isLive = true)
        }
        return true
    }

    private var descriptionExpanded = false

    /** Collapsed to 6 lines with Read more, never a wall of text. */
    private fun setDescription(raw: String) {
        val view = findViewById<TextView>(R.id.tvDescription)
        val readMore = findViewById<TextView>(R.id.tvReadMore)
        // Trim trailing credits/URL blocks from the collapsed view source.
        var text = Ui.cleanParagraphs(raw)
        val creditMarkers = listOf("\nCredits", " Credits \u00a9", "\nFull credits")
        for (marker in creditMarkers) {
            val idx = text.indexOf(marker)
            if (idx > 200) text = text.substring(0, idx).trim()
        }
        view.text = text
        view.visibility = if (text.isBlank()) View.GONE else View.VISIBLE
        descriptionExpanded = false
        view.maxLines = 6
        view.ellipsize = android.text.TextUtils.TruncateAt.END
        val long = text.length > 320 || text.count { it == '\n' } > 5
        readMore.visibility = if (long && text.isNotBlank()) View.VISIBLE else View.GONE
        readMore.text = getString(R.string.read_more)
        readMore.setOnClickListener {
            descriptionExpanded = !descriptionExpanded
            view.maxLines = if (descriptionExpanded) Int.MAX_VALUE else 6
            readMore.text = getString(
                if (descriptionExpanded) R.string.read_less else R.string.read_more
            )
        }
    }

    private fun setTextOrGone(id: Int, text: String) {
        val view = findViewById<TextView>(id)
        val cleaned = Ui.clean(text)
        view.text = cleaned
        view.visibility = if (cleaned.isBlank()) View.GONE else View.VISIBLE
    }

    private fun bindRelated(items: List<MediaItem>, title: String) {
        val titleView = findViewById<TextView>(R.id.tvRelatedTitle)
        val recycler = findViewById<RecyclerView>(R.id.rvRelated)
        if (items.isEmpty()) {
            titleView.visibility = View.GONE
            recycler.visibility = View.GONE
            return
        }
        titleView.visibility = View.VISIBLE
        titleView.text = title
        recycler.visibility = View.VISIBLE
        recycler.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        recycler.itemAnimator = null
        recycler.isFocusable = false
        recycler.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        recycler.adapter = CardAdapter(items) { item -> onRelatedClicked(item) }
    }

    private fun onRelatedClicked(item: MediaItem) {
        if (item.kind == ItemKind.NEWS) {
            if (item.link.isNotBlank()) {
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.link))) }
            }
            return
        }
        val intent = Intent(this, DetailsActivity::class.java)
        intent.putExtra(EXTRA_ID, item.id)
        intent.putExtra(EXTRA_KIND, item.kind.name)
        intent.putExtra(EXTRA_TITLE, item.title)
        intent.putExtra(EXTRA_IMAGE, item.imageUrl)
        startActivity(intent)
    }

    companion object {
        const val EXTRA_ID = "extra_id"
        const val EXTRA_KIND = "extra_kind"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_IMAGE = "extra_image"
    }
}
