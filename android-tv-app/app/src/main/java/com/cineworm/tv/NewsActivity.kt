package com.cineworm.tv

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/**
 * News article reader: the article opens inside the app in a WebView,
 * never in an external browser or the website. Every link tapped
 * inside the article also stays in this WebView. The Close button
 * (and Back when there is no page history) returns to the list.
 */
class NewsActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var progress: ProgressBar

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_news)

        val title = Ui.clean(intent.getStringExtra(EXTRA_TITLE))
        val url = intent.getStringExtra(EXTRA_URL).orEmpty()

        findViewById<TextView>(R.id.tvNewsTitle).text = title
        findViewById<Button>(R.id.btnNewsClose).setOnClickListener { finish() }

        progress = findViewById(R.id.progressNews)
        webView = findViewById(R.id.newsWebView)
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            mediaPlaybackRequiresUserGesture = false
        }
        webView.isFocusable = true
        webView.isFocusableInTouchMode = true
        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                progress.progress = newProgress
                progress.visibility = if (newProgress >= 100) View.GONE else View.VISIBLE
            }
        }
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                // Keep every http(s) page inside the app. Any other
                // scheme (intent:, market:, tel:, ...) is blocked so
                // nothing redirects out to a browser or another app.
                val scheme = request?.url?.scheme?.lowercase()
                return scheme != "http" && scheme != "https"
            }

            override fun onPageStarted(view: WebView?, pageUrl: String?, favicon: Bitmap?) {
                progress.visibility = View.VISIBLE
            }

            override fun onPageFinished(view: WebView?, pageUrl: String?) {
                progress.visibility = View.GONE
            }
        }

        if (url.isNotBlank()) {
            webView.loadUrl(url)
        } else {
            progress.visibility = View.GONE
        }
        webView.requestFocus()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (webView.canGoBack()) {
            webView.goBack()
        } else {
            finish()
        }
    }

    override fun onPause() {
        webView.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        webView.onResume()
    }

    override fun onDestroy() {
        webView.stopLoading()
        webView.webChromeClient = null
        webView.destroy()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_TITLE = "extra_news_title"
        const val EXTRA_URL = "extra_news_url"

        /** Open a news item inside the app; never an external browser. */
        fun open(context: Context, item: MediaItem) {
            if (item.link.isBlank()) return
            val intent = Intent(context, NewsActivity::class.java)
            intent.putExtra(EXTRA_TITLE, item.title)
            intent.putExtra(EXTRA_URL, item.link)
            context.startActivity(intent)
        }
    }
}
