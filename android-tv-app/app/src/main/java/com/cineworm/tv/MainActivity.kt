package com.cineworm.tv

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlin.math.max

/**
 * Netflix-style shell: left navigation rail (icons, expands with labels
 * when focus is inside it) and a content area that switches between
 * Home (hero + rows), section grids, Search and Settings.
 * Fully usable with a TV remote D-pad, and with touch on tablet/mobile.
 * No login, no subscription, no dashboard.
 */
class MainActivity : AppCompatActivity() {

    private enum class Section { HOME, MOVIES, LIVE_TV, CINEX, NEWS, SEARCH, SETTINGS }

    private class NavEntry(
        val section: Section,
        val root: View,
        val indicator: View,
        val icon: ImageView,
        val label: TextView,
        val bottom: Boolean = false
    )

    private lateinit var navRail: LinearLayout
    private lateinit var tvLogo: TextView
    private val navEntries = mutableListOf<NavEntry>()
    private var railExpanded = false
    private var railAnimator: ValueAnimator? = null

    private lateinit var homeContainer: View
    private lateinit var gridContainer: View
    private lateinit var searchContainer: View
    private lateinit var settingsContainer: View
    private lateinit var shimmerContainer: View
    private lateinit var errorContainer: View

    private lateinit var rvRows: RecyclerView
    private lateinit var rvGrid: RecyclerView
    private lateinit var tvSectionTitle: TextView
    private lateinit var tvGridEmpty: TextView
    private lateinit var heroContainer: View
    private lateinit var ivHeroBack: ImageView
    private lateinit var ivHeroFront: ImageView
    private lateinit var tvHeroTitle: TextView
    private lateinit var tvHeroMeta: TextView
    private lateinit var tvHeroDesc: TextView

    private lateinit var etSearch: EditText
    private lateinit var rvKeys: RecyclerView
    private lateinit var rvSearchResults: RecyclerView
    private lateinit var tvSearchStatus: TextView
    private lateinit var switchNews: SwitchCompat

    private var section = Section.HOME
    private var loading = false
    private var loadError = false
    private var shimmerAnimator: ObjectAnimator? = null

    private var movies: List<MediaItem> = emptyList()
    private var liveTv: List<MediaItem> = emptyList()
    private var cinex: List<MediaItem> = emptyList()
    private var news: List<MediaItem> = emptyList()

    private val handler = Handler(Looper.getMainLooper())
    private var featured: List<MediaItem> = emptyList()
    private var featuredIndex = 0
    private val heroDetailsCache = mutableMapOf<String, MovieDetails>()
    private var heroResumed = false

    private val heroRotateRunnable = object : Runnable {
        override fun run() {
            if (heroResumed && section == Section.HOME && featured.size > 1 &&
                !Ui.isDescendantOf(currentFocus, heroContainer)
            ) {
                featuredIndex = (featuredIndex + 1) % featured.size
                showHero(featured[featuredIndex], animate = true)
            }
            handler.postDelayed(this, HERO_ROTATE_MS)
        }
    }

    // App-open autoplay: launch one random movie full screen as soon as
    // the catalogue loads, once per app open. Returning from the player
    // with Back lands on this menu and must not relaunch it.
    private var autoRandomLaunched = false
    private var autoRandomLaunching = false

    private var searchToken = 0
    private val searchRunnable = Runnable { runSearch(etSearch.text.toString().trim()) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        bindViews()
        buildNavRail()
        buildBottomNav()
        applyResponsiveLayout()
        setupHome()
        setupSearch()
        setupSettings()
        findViewById<Button>(R.id.btnRetry).setOnClickListener { loadContent() }
        showSection(Section.HOME)
        loadContent()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyResponsiveLayout()
        buildHomeRows()
        if (section != Section.HOME && section != Section.SEARCH &&
            section != Section.SETTINGS
        ) bindGrid(section)
    }

    /**
     * Portrait phone: Netflix-mobile layout with top bar + bottom
     * navigation, full-width hero, equal-width single-line buttons, and
     * search stacked vertically with the system keyboard. Landscape,
     * tablet and TV keep the left rail.
     */
    private fun applyResponsiveLayout() {
        val portraitPhone = Ui.isPortraitPhone(this)
        navRail.visibility = if (portraitPhone) View.GONE else View.VISIBLE
        findViewById<View>(R.id.topBar).visibility =
            if (portraitPhone) View.VISIBLE else View.GONE
        findViewById<View>(R.id.bottomNav).visibility =
            if (portraitPhone) View.VISIBLE else View.GONE

        // Hero height follows screen width in portrait so it never
        // swallows the phone screen; dimens rule elsewhere.
        val heroLp = heroContainer.layoutParams
        heroLp.height = if (portraitPhone) {
            val widthDp = resources.displayMetrics.widthPixels /
                resources.displayMetrics.density
            Ui.dp(this, (widthDp * 0.92f).toInt().coerceIn(280, 380))
        } else {
            resources.getDimensionPixelSize(R.dimen.hero_height)
        }
        heroContainer.layoutParams = heroLp
        tvHeroDesc.maxLines = if (portraitPhone) 2 else 3

        // Buttons share the row equally on phones: fixed share of width,
        // one line each, never wrapping letter by letter.
        val play = findViewById<Button>(R.id.btnHeroPlay)
        val info = findViewById<Button>(R.id.btnHeroInfo)
        for (button in listOf(play, info)) {
            val lp = button.layoutParams as LinearLayout.LayoutParams
            if (portraitPhone) {
                lp.width = 0
                lp.weight = 1f
                button.minWidth = 0
            } else {
                lp.width = LinearLayout.LayoutParams.WRAP_CONTENT
                lp.weight = 0f
            }
            button.layoutParams = lp
            button.maxLines = 1
            button.isSingleLine = true
        }

        // Search: stack in portrait, hide the remote keyboard (system
        // keyboard is used on touch phones), side by side elsewhere.
        val search = searchContainer as LinearLayout
        val left = findViewById<LinearLayout>(R.id.searchLeft)
        val right = findViewById<LinearLayout>(R.id.searchRight)
        search.orientation =
            if (portraitPhone) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        rvKeys.visibility = if (portraitPhone) View.GONE else View.VISIBLE
        val leftLp = left.layoutParams as LinearLayout.LayoutParams
        val rightLp = right.layoutParams as LinearLayout.LayoutParams
        if (portraitPhone) {
            leftLp.width = LinearLayout.LayoutParams.MATCH_PARENT
            leftLp.height = LinearLayout.LayoutParams.WRAP_CONTENT
            leftLp.weight = 0f
            rightLp.width = LinearLayout.LayoutParams.MATCH_PARENT
            rightLp.height = 0
            rightLp.weight = 1f
            rightLp.marginStart = 0
            rightLp.topMargin = Ui.dp(this, 14)
        } else {
            leftLp.width = 0
            leftLp.height = LinearLayout.LayoutParams.MATCH_PARENT
            leftLp.weight = 2f
            rightLp.width = 0
            rightLp.height = LinearLayout.LayoutParams.MATCH_PARENT
            rightLp.weight = 3f
            rightLp.marginStart = Ui.dp(this, 24)
            rightLp.topMargin = 0
        }
        left.layoutParams = leftLp
        right.layoutParams = rightLp
    }

    override fun onResume() {
        super.onResume()
        heroResumed = true
        handler.removeCallbacks(heroRotateRunnable)
        handler.postDelayed(heroRotateRunnable, HERO_ROTATE_MS)
    }

    override fun onPause() {
        super.onPause()
        heroResumed = false
        handler.removeCallbacks(heroRotateRunnable)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        shimmerAnimator?.cancel()
        railAnimator?.cancel()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (section != Section.HOME) {
            showSection(Section.HOME)
            navEntries.firstOrNull { it.section == Section.HOME }?.root?.requestFocus()
        } else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }

    private fun bindViews() {
        navRail = findViewById(R.id.navRail)
        tvLogo = findViewById(R.id.tvLogo)
        homeContainer = findViewById(R.id.homeContainer)
        gridContainer = findViewById(R.id.gridContainer)
        searchContainer = findViewById(R.id.searchContainer)
        settingsContainer = findViewById(R.id.settingsContainer)
        shimmerContainer = findViewById(R.id.shimmerContainer)
        errorContainer = findViewById(R.id.errorContainer)
        rvRows = findViewById(R.id.rvRows)
        rvGrid = findViewById(R.id.rvGrid)
        tvSectionTitle = findViewById(R.id.tvSectionTitle)
        tvGridEmpty = findViewById(R.id.tvGridEmpty)
        heroContainer = findViewById(R.id.heroContainer)
        ivHeroBack = findViewById(R.id.ivHeroBack)
        ivHeroFront = findViewById(R.id.ivHeroFront)
        tvHeroTitle = findViewById(R.id.tvHeroTitle)
        tvHeroMeta = findViewById(R.id.tvHeroMeta)
        tvHeroDesc = findViewById(R.id.tvHeroDesc)
        etSearch = findViewById(R.id.etSearch)
        rvKeys = findViewById(R.id.rvKeys)
        rvSearchResults = findViewById(R.id.rvSearchResults)
        tvSearchStatus = findViewById(R.id.tvSearchStatus)
        switchNews = findViewById(R.id.switchNews)
    }

    // ------------------------------------------------------------- nav rail

    private fun buildNavRail() {
        val container = findViewById<LinearLayout>(R.id.navItems)
        val items = listOf(
            Triple(Section.HOME, R.string.home, R.drawable.ic_home),
            Triple(Section.MOVIES, R.string.movies, R.drawable.ic_movie),
            Triple(Section.LIVE_TV, R.string.live_tv, R.drawable.ic_live_tv),
            Triple(Section.CINEX, R.string.cinex, R.drawable.ic_cinex),
            Triple(Section.NEWS, R.string.news, R.drawable.ic_news),
            Triple(Section.SEARCH, R.string.search, R.drawable.ic_search),
            Triple(Section.SETTINGS, R.string.settings, R.drawable.ic_settings)
        )
        val inflater = LayoutInflater.from(this)
        for ((sec, labelRes, iconRes) in items) {
            val root = inflater.inflate(R.layout.item_nav, container, false)
            val entry = NavEntry(
                section = sec,
                root = root,
                indicator = root.findViewById(R.id.navIndicator),
                icon = root.findViewById(R.id.ivNavIcon),
                label = root.findViewById(R.id.tvNavLabel)
            )
            entry.icon.setImageResource(iconRes)
            entry.label.setText(labelRes)
            root.contentDescription = getString(labelRes)
            root.setOnClickListener { showSection(sec) }
            root.setOnFocusChangeListener { _, hasFocus ->
                updateNavEntryStyle(entry, hasFocus)
            }
            container.addView(root)
            navEntries += entry
        }
        updateNewsNavVisibility()

        // Expand the rail while focus is inside it, collapse when it leaves.
        window.decorView.viewTreeObserver.addOnGlobalFocusChangeListener { _, newFocus ->
            setRailExpanded(Ui.isDescendantOf(newFocus, navRail))
        }
    }

    private fun buildBottomNav() {
        val container = findViewById<LinearLayout>(R.id.bottomNav)
        val items = listOf(
            Triple(Section.HOME, R.string.home, R.drawable.ic_home),
            Triple(Section.MOVIES, R.string.movies, R.drawable.ic_movie),
            Triple(Section.LIVE_TV, R.string.live_tv, R.drawable.ic_live_tv),
            Triple(Section.CINEX, R.string.cinex, R.drawable.ic_cinex),
            Triple(Section.NEWS, R.string.news, R.drawable.ic_news),
            Triple(Section.SEARCH, R.string.search, R.drawable.ic_search),
            Triple(Section.SETTINGS, R.string.settings, R.drawable.ic_settings)
        )
        val inflater = LayoutInflater.from(this)
        for ((sec, labelRes, iconRes) in items) {
            val root = inflater.inflate(R.layout.item_bottom_nav, container, false)
            val entry = NavEntry(
                section = sec,
                root = root,
                indicator = root.findViewById(R.id.navIndicator),
                icon = root.findViewById(R.id.ivNavIcon),
                label = root.findViewById(R.id.tvNavLabel),
                bottom = true
            )
            entry.icon.setImageResource(iconRes)
            entry.label.setText(labelRes)
            root.contentDescription = getString(labelRes)
            root.setOnClickListener { showSection(sec) }
            root.setOnFocusChangeListener { _, hasFocus ->
                updateNavEntryStyle(entry, hasFocus)
            }
            container.addView(root)
            navEntries += entry
        }
        updateNewsNavVisibility()
    }

    private fun updateNewsNavVisibility() {
        val visible = Prefs.newsEnabled(this)
        for (entry in navEntries) {
            if (entry.section == Section.NEWS) {
                entry.root.visibility = if (visible) View.VISIBLE else View.GONE
            }
        }
    }

    private fun updateNavStyles() {
        for (entry in navEntries) {
            updateNavEntryStyle(entry, entry.root.hasFocus())
        }
    }

    private fun updateNavEntryStyle(entry: NavEntry, focused: Boolean) {
        val selected = entry.section == section
        entry.root.isSelected = selected
        entry.indicator.visibility = if (selected) View.VISIBLE else View.INVISIBLE
        val colorRes = when {
            focused || selected -> R.color.text_primary
            else -> R.color.text_dim
        }
        entry.icon.setColorFilter(ContextCompat.getColor(this, colorRes))
        entry.label.setTextColor(ContextCompat.getColor(this, colorRes))
        if (!entry.bottom) entry.label.textSize = if (selected) 18f else 17f
    }

    private fun setRailExpanded(expanded: Boolean) {
        if (expanded == railExpanded) return
        railExpanded = expanded
        val collapsedPx = resources.getDimensionPixelSize(R.dimen.rail_width_collapsed)
        val expandedPx = resources.getDimensionPixelSize(R.dimen.rail_width_expanded)
        val from = navRail.width.takeIf { it > 0 } ?: collapsedPx
        val to = if (expanded) expandedPx else collapsedPx
        if (expanded) {
            for (entry in navEntries) if (!entry.bottom) entry.label.visibility = View.VISIBLE
            tvLogo.text = getString(R.string.app_name).uppercase()
            tvLogo.textSize = 20f
            tvLogo.gravity = android.view.Gravity.CENTER
        }
        railAnimator?.cancel()
        railAnimator = ValueAnimator.ofInt(from, to).apply {
            duration = 220
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                val params = navRail.layoutParams
                params.width = anim.animatedValue as Int
                navRail.layoutParams = params
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (!railExpanded) {
                        for (entry in navEntries) if (!entry.bottom) entry.label.visibility = View.GONE
                        tvLogo.text = "C"
                        tvLogo.textSize = 34f
                    }
                }
            })
            start()
        }
    }

    // ------------------------------------------------------------- sections

    private fun showSection(target: Section) {
        section = target
        updateNavStyles()
        val containers = listOf(
            homeContainer, gridContainer, searchContainer,
            settingsContainer, shimmerContainer, errorContainer
        )
        for (c in containers) c.visibility = View.GONE
        stopShimmer()

        val needsData = target == Section.HOME || target == Section.MOVIES ||
            target == Section.LIVE_TV || target == Section.CINEX || target == Section.NEWS
        when {
            needsData && loading -> {
                shimmerContainer.visibility = View.VISIBLE
                startShimmer()
            }
            needsData && loadError -> errorContainer.visibility = View.VISIBLE
            target == Section.HOME -> homeContainer.visibility = View.VISIBLE
            target == Section.SEARCH -> searchContainer.visibility = View.VISIBLE
            target == Section.SETTINGS -> settingsContainer.visibility = View.VISIBLE
            else -> {
                gridContainer.visibility = View.VISIBLE
                bindGrid(target)
            }
        }
    }

    private fun bindGrid(target: Section) {
        val (titleRes, items, wide) = when (target) {
            Section.MOVIES -> Triple(R.string.movies, movies, false)
            Section.LIVE_TV -> Triple(R.string.live_tv, liveTv, true)
            Section.CINEX -> Triple(R.string.cinex, cinex, false)
            Section.NEWS -> Triple(R.string.news, news, true)
            else -> Triple(R.string.home, emptyList(), false)
        }
        tvSectionTitle.setText(titleRes)
        tvGridEmpty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        rvGrid.itemAnimator = null
        rvGrid.isFocusable = false
        rvGrid.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        rvGrid.post {
            val span = spanFor(rvGrid, wide)
            rvGrid.layoutManager = GridLayoutManager(this, span)
            rvGrid.adapter =
                CardAdapter(items, grid = true, spanCount = span) { item -> onItemClicked(item) }
        }
    }

    private fun spanFor(recycler: RecyclerView, wide: Boolean): Int {
        if (Ui.isPortraitPhone(this)) return if (wide) 1 else 3
        val cardPx = resources.getDimensionPixelSize(
            if (wide) R.dimen.wide_card_width else R.dimen.card_width
        ) + Ui.dp(this, 14)
        val width = recycler.width.takeIf { it > 0 }
            ?: (resources.displayMetrics.widthPixels -
                resources.getDimensionPixelSize(R.dimen.rail_width_collapsed))
        val minSpan = if (wide) 1 else 2
        return max(minSpan, width / cardPx)
    }

    // ------------------------------------------------------------- loading

    private fun startShimmer() {
        if (shimmerAnimator?.isRunning == true) return
        shimmerAnimator = ObjectAnimator.ofFloat(shimmerContainer, View.ALPHA, 0.45f, 1f).apply {
            duration = 700
            repeatCount = ObjectAnimator.INFINITE
            repeatMode = ObjectAnimator.REVERSE
            start()
        }
    }

    private fun stopShimmer() {
        shimmerAnimator?.cancel()
        shimmerAnimator = null
        shimmerContainer.alpha = 1f
    }

    private fun loadContent() {
        if (loading) return
        loading = true
        loadError = false
        showSection(section)
        lifecycleScope.launch {
            val liveDeferred = async { runCatching { ApiClient.liveTv() }.getOrDefault(emptyList()) }
            val moviesDeferred = async { runCatching { ApiClient.movies() }.getOrDefault(emptyList()) }
            val cinexDeferred = async { runCatching { ApiClient.cinex() }.getOrDefault(emptyList()) }
            val newsDeferred = async {
                if (Prefs.newsEnabled(this@MainActivity))
                    runCatching { ApiClient.news() }.getOrDefault(emptyList())
                else emptyList()
            }
            liveTv = liveDeferred.await()
            movies = moviesDeferred.await()
            cinex = cinexDeferred.await()
            news = newsDeferred.await()
            loading = false

            if (movies.isEmpty() && liveTv.isEmpty() && cinex.isEmpty() && news.isEmpty()) {
                loadError = true
                showSection(section)
                findViewById<Button>(R.id.btnRetry).requestFocus()
                return@launch
            }
            buildHomeRows()
            setupHero()
            showSection(section)
            if (!autoRandomLaunched && !autoRandomLaunching &&
                section == Section.HOME && movies.isNotEmpty()
            ) {
                // TV behaviour: app opens straight into a random movie.
                launchRandomMovie()
            } else if (section == Section.HOME) {
                findViewById<Button>(R.id.btnHeroPlay).requestFocus()
            }
        }
    }

    /**
     * Picks a random movie and plays it full screen with the random
     * queue on, so the player keeps rolling into another random movie
     * each time one ends. Tries a few candidates in case a title has
     * no playable stream; if none work, the menu stays usable.
     */
    private fun launchRandomMovie() {
        if (autoRandomLaunching || movies.isEmpty()) return
        autoRandomLaunching = true
        val candidates = movies.shuffled().take(AUTO_RANDOM_ATTEMPTS)
        lifecycleScope.launch {
            for (item in candidates) {
                val details = runCatching { ApiClient.movieDetails(item.id) }.getOrNull()
                if (details != null && details.streams.isNotEmpty()) {
                    autoRandomLaunched = true
                    autoRandomLaunching = false
                    Playback.play(
                        this@MainActivity,
                        details.title.ifBlank { item.title },
                        details.streams,
                        details.subtitles,
                        randomQueue = true,
                        movieId = item.id
                    )
                    return@launch
                }
            }
            // Nothing playable right now: stay on the menu instead of
            // trapping the user, and let a later reload try again.
            autoRandomLaunching = false
            if (section == Section.HOME) {
                findViewById<Button>(R.id.btnHeroPlay).requestFocus()
            }
        }
    }

    private fun buildHomeRows() {
        val rows = mutableListOf<RowData>()
        if (liveTv.isNotEmpty()) rows += RowData(getString(R.string.live_tv), ItemKind.LIVE_TV, liveTv)
        if (movies.isNotEmpty()) rows += RowData(getString(R.string.movies), ItemKind.MOVIE, movies)
        if (cinex.isNotEmpty()) rows += RowData(getString(R.string.cinex), ItemKind.CINEX, cinex)
        if (Prefs.newsEnabled(this) && news.isNotEmpty()) {
            rows += RowData(getString(R.string.news), ItemKind.NEWS, news)
        }
        rvRows.adapter = RowAdapter(rows) { item -> onItemClicked(item) }
    }

    // ------------------------------------------------------------- home/hero

    private fun setupHome() {
        rvRows.layoutManager = LinearLayoutManager(this)
        rvRows.itemAnimator = null
        rvRows.isFocusable = false
        rvRows.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS

        findViewById<Button>(R.id.btnHeroPlay).setOnClickListener {
            val item = featured.getOrNull(featuredIndex) ?: return@setOnClickListener
            val cached = heroDetailsCache[item.id]
            if (cached != null) {
                Playback.play(this, cached.title.ifBlank { item.title }, cached.streams, cached.subtitles)
            } else {
                Toast.makeText(this, R.string.loading, Toast.LENGTH_SHORT).show()
                lifecycleScope.launch {
                    val details = runCatching { ApiClient.movieDetails(item.id) }.getOrNull()
                    if (details == null) {
                        Toast.makeText(this@MainActivity, R.string.no_stream, Toast.LENGTH_LONG).show()
                    } else {
                        heroDetailsCache[item.id] = details
                        Playback.play(
                            this@MainActivity,
                            details.title.ifBlank { item.title },
                            details.streams,
                            details.subtitles
                        )
                    }
                }
            }
        }
        findViewById<Button>(R.id.btnHeroInfo).setOnClickListener {
            featured.getOrNull(featuredIndex)?.let { openDetails(it) }
        }
    }

    private fun setupHero() {
        featured = movies.take(5)
        featuredIndex = 0
        heroContainer.visibility = if (featured.isEmpty()) View.GONE else View.VISIBLE
        featured.firstOrNull()?.let { showHero(it, animate = false) }
    }

    private fun showHero(item: MediaItem, animate: Boolean) {
        tvHeroTitle.text = Ui.clean(item.title)
        val cached = heroDetailsCache[item.id]
        setHeroMeta(cached?.metaLine()?.ifBlank { item.subtitle } ?: item.subtitle)
        tvHeroDesc.text = Ui.clean(cached?.description)
        tvHeroDesc.visibility = if (tvHeroDesc.text.isNullOrBlank()) View.GONE else View.VISIBLE
        crossfadeHero(cached?.backdropUrl?.ifBlank { item.imageUrl } ?: item.imageUrl, animate)

        if (cached == null) {
            lifecycleScope.launch {
                val details = runCatching { ApiClient.movieDetails(item.id) }.getOrNull()
                    ?: return@launch
                heroDetailsCache[item.id] = details
                // Only update the banner if this title is still featured.
                if (featured.getOrNull(featuredIndex)?.id == item.id) {
                    setHeroMeta(details.metaLine().ifBlank { item.subtitle })
                    tvHeroDesc.text = Ui.clean(details.description)
                    tvHeroDesc.visibility =
                        if (tvHeroDesc.text.isNullOrBlank()) View.GONE else View.VISIBLE
                    if (details.backdropUrl.isNotBlank() &&
                        details.backdropUrl != item.imageUrl
                    ) {
                        crossfadeHero(details.backdropUrl, animate = true)
                    }
                }
            }
        }
    }

    private fun setHeroMeta(raw: String?) {
        val meta = Ui.clean(raw)
        tvHeroMeta.text = meta
        tvHeroMeta.visibility = if (meta.isBlank()) View.GONE else View.VISIBLE
    }

    private fun crossfadeHero(url: String, animate: Boolean) {
        if (!animate) {
            ivHeroFront.alpha = 1f
            Ui.loadImage(ivHeroFront, url)
            return
        }
        Ui.loadImage(ivHeroBack, url)
        ivHeroBack.alpha = 1f
        ivHeroFront.animate().alpha(0f).setDuration(600).withEndAction {
            Ui.loadImage(ivHeroFront, url)
            ivHeroFront.alpha = 1f
        }.start()
    }

    // ------------------------------------------------------------- search

    private fun setupSearch() {
        rvKeys.layoutManager = GridLayoutManager(this, 6)
        rvKeys.itemAnimator = null
        rvKeys.isFocusable = false
        rvKeys.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        rvKeys.adapter = KeyAdapter(KeyAdapter.defaultKeys()) { key -> onSearchKey(key) }

        rvSearchResults.itemAnimator = null
        rvSearchResults.isFocusable = false
        rvSearchResults.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                handler.removeCallbacks(searchRunnable)
                handler.postDelayed(searchRunnable, SEARCH_DEBOUNCE_MS)
            }
        })
        etSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                handler.removeCallbacks(searchRunnable)
                runSearch(etSearch.text.toString().trim())
                true
            } else false
        }
    }

    private fun onSearchKey(key: String) {
        val current = etSearch.text.toString()
        val next = when (key) {
            KeyAdapter.KEY_SPACE -> if (current.isEmpty() || current.endsWith(" ")) current else "$current "
            KeyAdapter.KEY_BACKSPACE -> current.dropLast(1)
            KeyAdapter.KEY_CLEAR -> ""
            else -> current + key
        }
        etSearch.setText(next)
        etSearch.setSelection(next.length)
    }

    private fun runSearch(query: String) {
        val token = ++searchToken
        if (query.length < 2) {
            tvSearchStatus.visibility = View.VISIBLE
            tvSearchStatus.setText(R.string.search_empty)
            rvSearchResults.adapter = null
            return
        }
        tvSearchStatus.visibility = View.VISIBLE
        tvSearchStatus.setText(R.string.loading)
        lifecycleScope.launch {
            val results = runCatching { ApiClient.search(query) }.getOrDefault(emptyList())
            if (token != searchToken) return@launch
            if (results.isEmpty()) {
                tvSearchStatus.visibility = View.VISIBLE
                tvSearchStatus.text = getString(R.string.search_no_results, query)
                rvSearchResults.adapter = null
            } else {
                tvSearchStatus.visibility = View.GONE
                rvSearchResults.post {
                    val span = spanFor(rvSearchResults, wide = false)
                    rvSearchResults.layoutManager = GridLayoutManager(this@MainActivity, span)
                    rvSearchResults.adapter = CardAdapter(results, grid = true, spanCount = span) {
                        item -> onItemClicked(item)
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------- settings

    private fun setupSettings() {
        switchNews.isChecked = Prefs.newsEnabled(this)
        switchNews.isClickable = false
        switchNews.isFocusable = false
        findViewById<View>(R.id.settingsNewsRow).setOnClickListener {
            val enabled = !Prefs.newsEnabled(this)
            Prefs.setNewsEnabled(this, enabled)
            switchNews.isChecked = enabled
            updateNewsNavVisibility()
            if (!enabled && section == Section.NEWS) showSection(Section.HOME)
            if (enabled && news.isEmpty()) {
                lifecycleScope.launch {
                    news = runCatching { ApiClient.news() }.getOrDefault(emptyList())
                    buildHomeRows()
                }
            } else {
                buildHomeRows()
            }
        }
        val version = runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull() ?: "3.0"
        findViewById<TextView>(R.id.tvAbout).text = getString(R.string.about_text, version)
        findViewById<TextView>(R.id.tvServer).text = Config.BASE_URL
    }

    // ------------------------------------------------------------- clicks

    private fun onItemClicked(item: MediaItem) {
        when (item.kind) {
            ItemKind.NEWS -> {
                if (item.link.isNotBlank()) {
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.link))) }
                }
            }
            ItemKind.MOVIE, ItemKind.CINEX, ItemKind.LIVE_TV -> openDetails(item)
        }
    }

    private fun openDetails(item: MediaItem) {
        val intent = Intent(this, DetailsActivity::class.java)
        intent.putExtra(DetailsActivity.EXTRA_ID, item.id)
        intent.putExtra(DetailsActivity.EXTRA_KIND, item.kind.name)
        intent.putExtra(DetailsActivity.EXTRA_TITLE, item.title)
        intent.putExtra(DetailsActivity.EXTRA_IMAGE, item.imageUrl)
        startActivity(intent)
    }

    companion object {
        private const val AUTO_RANDOM_ATTEMPTS = 6
        private const val HERO_ROTATE_MS = 8000L
        private const val SEARCH_DEBOUNCE_MS = 600L
    }
}
