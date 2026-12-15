package com.cineworm.tv

import android.content.Intent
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
        fallbackTitle = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        fallbackImage = intent.getStringExtra(EXTRA_IMAGE).orEmpty()

        progress = findViewById(R.id.progressDetails)
        errorContainer = findViewById(R.id.detailsErrorContainer)
        btnPlay = findViewById(R.id.btnDetailsPlay)

        // Show what we already know while details load.
        findViewById<TextView>(R.id.tvDetailsTitle).text = fallbackTitle
        Ui.loadImage(
            findViewById(R.id.ivBackdrop), fallbackImage,
            fitCenter = kind == ItemKind.LIVE_TV
        )
        Ui.loadImage(
            findViewById(R.id.ivPoster), fallbackImage,
            fitCenter = kind == ItemKind.LIVE_TV
        )
        btnPlay.isEnabled = false

        findViewById<View>(R.id.btnDetailsBack).setOnClickListener { finish() }
        findViewById<Button>(R.id.btnDetailsErrorBack).setOnClickListener { finish() }
        findViewById<Button>(R.id.btnDetailsRetry).setOnClickListener { loadDetails() }
        loadDetails()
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
        val title = details.title.ifBlank { fallbackTitle }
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
        setTextOrGone(R.id.tvDetailsGenres, details.genres.joinToString("  •  "))
        setTextOrGone(R.id.tvDescription, details.description)
        setTextOrGone(
            R.id.tvCast,
            if (details.cast.isEmpty()) ""
            else getString(R.string.cast, details.cast.joinToString(", "))
        )
        setTextOrGone(
            R.id.tvDirector,
            if (details.directors.isEmpty()) ""
            else getString(R.string.director, details.directors.joinToString(", "))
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
        val title = details.title.ifBlank { fallbackTitle }
        findViewById<TextView>(R.id.tvDetailsTitle).text = title
        val logo = details.logoUrl.ifBlank { fallbackImage }
        Ui.loadImage(findViewById(R.id.ivBackdrop), logo, fitCenter = true)
        Ui.loadImage(findViewById(R.id.ivPoster), logo, fitCenter = true)
        setTextOrGone(R.id.tvDetailsMeta, getString(R.string.live_badge))
        setTextOrGone(R.id.tvDetailsGenres, details.category)
        setTextOrGone(R.id.tvDescription, details.description)
        setTextOrGone(R.id.tvCast, "")
        setTextOrGone(R.id.tvDirector, "")
        bindRelated(details.related, getString(R.string.related_channels))
        btnPlay.isEnabled = true
        btnPlay.setOnClickListener {
            Playback.play(this, title, details.streams, isLive = true)
        }
        return true
    }

    private fun setTextOrGone(id: Int, text: String) {
        val view = findViewById<TextView>(id)
        view.text = text
        view.visibility = if (text.isBlank()) View.GONE else View.VISIBLE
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
