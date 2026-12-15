package com.cineworm.tv

import android.content.Context

object Prefs {
    private const val NAME = "cineworm_tv"
    private const val KEY_NEWS = "news_enabled"

    fun newsEnabled(context: Context): Boolean =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).getBoolean(KEY_NEWS, true)

    fun setNewsEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_NEWS, enabled).apply()
    }
}
