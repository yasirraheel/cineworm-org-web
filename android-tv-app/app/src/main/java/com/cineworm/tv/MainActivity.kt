package com.cineworm.tv

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

/**
 * Netflix-style home: horizontal rows (Live TV, Movies, Cinex, News).
 * Fully usable with a TV remote D-pad, and with touch on tablet/mobile.
 * No login, no subscription, no dashboard.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var rvRows: RecyclerView
    private lateinit var tvStatus: TextView
    private lateinit var btnNews: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        rvRows = findViewById(R.id.rvRows)
        tvStatus = findViewById(R.id.tvStatus)
        btnNews = findViewById(R.id.btnNewsToggle)

        rvRows.layoutManager = LinearLayoutManager(this)
        rvRows.isFocusable = false
        rvRows.descendantFocusability = android.view.ViewGroup.FOCUS_AFTER_DESCENDANTS

        updateNewsButton()
        btnNews.setOnClickListener {
            Prefs.setNewsEnabled(this, !Prefs.newsEnabled(this))
            updateNewsButton()
            loadContent()
        }
        tvStatus.setOnClickListener { loadContent() }

        loadContent()
    }

    private fun updateNewsButton() {
        btnNews.setText(if (Prefs.newsEnabled(this)) R.string.news_on else R.string.news_off)
    }

    private fun loadContent() {
        tvStatus.visibility = View.VISIBLE
        tvStatus.setText(R.string.loading)
        lifecycleScope.launch {
            try {
                val liveDeferred = async { runCatching { ApiClient.liveTv() }.getOrDefault(emptyList()) }
                val moviesDeferred = async { runCatching { ApiClient.movies() }.getOrDefault(emptyList()) }
                val cinexDeferred = async { runCatching { ApiClient.cinex() }.getOrDefault(emptyList()) }
                val newsDeferred = async {
                    if (Prefs.newsEnabled(this@MainActivity))
                        runCatching { ApiClient.news() }.getOrDefault(emptyList())
                    else emptyList()
                }

                val rows = mutableListOf<RowData>()
                val live = liveDeferred.await()
                val movies = moviesDeferred.await()
                val cinex = cinexDeferred.await()
                val news = newsDeferred.await()

                if (live.isNotEmpty()) rows += RowData(getString(R.string.live_tv), ItemKind.LIVE_TV, live)
                if (movies.isNotEmpty()) rows += RowData(getString(R.string.movies), ItemKind.MOVIE, movies)
                if (cinex.isNotEmpty()) rows += RowData(getString(R.string.cinex), ItemKind.CINEX, cinex)
                if (news.isNotEmpty()) rows += RowData(getString(R.string.news), ItemKind.NEWS, news)

                if (rows.isEmpty()) {
                    tvStatus.setText(R.string.load_failed)
                    tvStatus.requestFocus()
                } else {
                    tvStatus.visibility = View.GONE
                    rvRows.adapter = RowAdapter(rows) { item -> onItemClicked(item) }
                    rvRows.post { rvRows.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus() }
                }
            } catch (e: Exception) {
                tvStatus.setText(R.string.load_failed)
                tvStatus.requestFocus()
            }
        }
    }

    private fun onItemClicked(item: MediaItem) {
        when (item.kind) {
            ItemKind.NEWS -> {
                if (item.link.isNotBlank()) {
                    runCatching {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.link)))
                    }
                }
            }
            ItemKind.LIVE_TV -> play(item) { ApiClient.liveTvStreamUrl(item.id) }
            ItemKind.MOVIE, ItemKind.CINEX -> play(item) { ApiClient.movieStreamUrl(item.id) }
        }
    }

    private fun play(item: MediaItem, streamUrl: suspend () -> String) {
        Toast.makeText(this, R.string.loading, Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            val url = runCatching { streamUrl() }.getOrDefault("")
            when {
                url.isBlank() ->
                    Toast.makeText(this@MainActivity, R.string.no_stream, Toast.LENGTH_LONG).show()
                url.contains("youtube.com") || url.contains("youtu.be") -> {
                    Toast.makeText(this@MainActivity, R.string.external_player, Toast.LENGTH_SHORT).show()
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                }
                else -> {
                    val intent = Intent(this@MainActivity, PlayerActivity::class.java)
                    intent.putExtra(PlayerActivity.EXTRA_URL, url)
                    intent.putExtra(PlayerActivity.EXTRA_TITLE, item.title)
                    startActivity(intent)
                }
            }
        }
    }
}
