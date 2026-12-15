package com.cineworm.tv

import android.content.Context
import android.os.Build
import android.text.Html
import android.view.View
import android.widget.ImageView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions

/** Small shared UI helpers so activities/adapters stay consistent. */
object Ui {

    /**
     * Sanitise any API text before display. The backend returns JSON null
     * for missing fields, which JSONObject.optString turns into the literal
     * string "null", and descriptions arrive with HTML markup (<p> etc.).
     * Both must never reach the screen.
     */
    fun clean(raw: String?): String {
        var s = raw?.trim().orEmpty()
        if (s.isEmpty() || s.equals("null", true) || s.equals("undefined", true) ||
            s.equals("n/a", true)
        ) return ""
        // Decode tags and entities (&rsquo; etc.). Two passes catch
        // double-encoded text like &amp;rsquo; from the backend.
        repeat(2) {
            if (s.contains('<') || s.contains('&')) {
                @Suppress("DEPRECATION")
                s = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    Html.fromHtml(s, Html.FROM_HTML_MODE_LEGACY).toString()
                } else {
                    Html.fromHtml(s).toString()
                }
            }
        }
        s = s.replace(Regex("\\s+"), " ").trim()
        return if (s.equals("null", true)) "" else s
    }

    /** Like [clean] but keeps paragraph breaks for long descriptions. */
    fun cleanParagraphs(raw: String?): String {
        var s = raw?.trim().orEmpty()
        if (s.isEmpty() || s.equals("null", true)) return ""
        s = s.replace(Regex("(?i)</p>\\s*<p[^>]*>"), "\n\n")
            .replace(Regex("(?i)<br[^>]*>"), "\n")
            .replace(Regex("(?i)</p>"), "\n\n")
        repeat(2) {
            if (s.contains('<') || s.contains('&')) {
                @Suppress("DEPRECATION")
                s = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    Html.fromHtml(s, Html.FROM_HTML_MODE_LEGACY).toString()
                } else Html.fromHtml(s).toString()
            }
        }
        return s.lines().joinToString("\n") { it.replace(Regex("[ \\t]+"), " ").trim() }
            .replace(Regex("\n{3,}"), "\n\n").trim()
    }

    /** True for portrait phones (bottom nav), false for TV/tablet/landscape. */
    fun isPortraitPhone(context: Context): Boolean {
        val config = context.resources.configuration
        return config.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT &&
            config.smallestScreenWidthDp < 600
    }

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun loadImage(imageView: ImageView, url: String, fitCenter: Boolean = false) {
        val request = Glide.with(imageView.context)
            .load(url.ifBlank { null })
            .placeholder(R.drawable.placeholder_poster)
            .error(R.drawable.placeholder_poster)
            .transition(DrawableTransitionOptions.withCrossFade(200))
        if (fitCenter) request.fitCenter() else request.centerCrop()
        request.into(imageView)
    }

    /**
     * TV focus treatment: scale up, lift with shadow, come to front.
     * Returns the previous listener slot to the caller by simply setting it;
     * [extra] runs after the visual change for focus-memory bookkeeping.
     */
    fun focusScale(view: View, scale: Float = 1.1f, extra: ((Boolean) -> Unit)? = null) {
        view.setOnFocusChangeListener { v, hasFocus ->
            val target = if (hasFocus) scale else 1.0f
            v.animate().scaleX(target).scaleY(target).setDuration(140).start()
            v.elevation = if (hasFocus) dp(v.context, 10).toFloat() else 0f
            if (hasFocus) v.bringToFront()
            extra?.invoke(hasFocus)
        }
    }

    fun isDescendantOf(view: View?, ancestor: View): Boolean {
        var current: View? = view
        while (current != null) {
            if (current === ancestor) return true
            current = current.parent as? View
        }
        return false
    }
}
