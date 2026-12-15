package com.cineworm.tv

import android.content.Context
import android.view.View
import android.widget.ImageView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions

/** Small shared UI helpers so activities/adapters stay consistent. */
object Ui {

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
