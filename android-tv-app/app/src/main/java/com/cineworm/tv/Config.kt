package com.cineworm.tv

/**
 * Single place to configure the app.
 *
 * BASE_URL must point at the Cineworm website that serves the API
 * (routes/api.php, prefix api/v1). Change it here only.
 *
 * API_KEY is the sign/salt key the existing Android API already uses
 * (checkSignSalt in app/Http/helpers.php). It is not a user credential;
 * there is no login in this app.
 */
object Config {
    const val BASE_URL = "https://cineworm.org/"
    const val API_KEY = "viaviweb"

    /** Pages of 12 items fetched per row on first load. */
    const val PAGES_PER_ROW = 3
}
