# Cineworm TV - Android TV App

Native Kotlin Android app for Cineworm TV. This is **not** a WebView wrapper:
it talks directly to the Cineworm API (`api/v1`) and plays streams with
media3 ExoPlayer.

Built for the client request: a downloadable TV app like Netflix, controlled
by remote, with **no login, no subscription, no dashboard**. Only:

- Live TV
- Movies
- Cinex
- News feed (can be turned off with the News ON/OFF button, choice is saved)

The game is **not** included in v1. The website game does not work on TV
with a remote, so it was left out as the client allowed. It can be added
later as a native screen if needed.

Works on Android TV (main target), tablet and mobile. Landscape, D-pad
focus with a clear white border and scale-up on the focused card, touch
also works.

## Open and build in Android Studio

1. Open Android Studio, choose **Open**, select this `android-tv-app` folder
   (inside the cineworm-org-web repo).
2. Let Gradle sync finish (it downloads dependencies).
3. Run on a TV / emulator / phone, or build the APK:
   **Build > Build App Bundle(s) / APK(s) > Build APK(s)**.
   The APK is created at `app/build/outputs/apk/debug/app-debug.apk`.
   For a release APK use **Build > Generate Signed App Bundle / APK** and
   create or select a keystore.

Requirements: Android Studio with JDK 17, Android SDK 34.
minSdk 23 (Android 6.0), targetSdk 34, package `com.cineworm.tv`.

Note: `gradle/wrapper/gradle-wrapper.jar` is a binary file. If it is missing
after cloning, Android Studio will still sync using its bundled Gradle, or
run `gradle wrapper` once. `gradle-wrapper.properties` is included.

## Configuration

One file only: `app/src/main/java/com/cineworm/tv/Config.kt`

- `BASE_URL` - the Cineworm website address, default `https://cineworm.org/`.
  Change this if the copy is hosted on another domain/subdomain.
- `API_KEY` - the sign/salt key the existing Android API already uses.
  There is no user login in this app, so no credentials are stored.

## How it connects to the website

Existing API endpoints reused as-is (no website behaviour changed):

- `POST api/v1/movies`, `POST api/v1/livetv` - lists, no user needed
- `POST api/v1/movies_details`, `POST api/v1/livetv_details` - stream URL,
  sent with empty `user_id`, so no login/subscription check blocks playback

Two new read-only endpoints were added for this app, in a separate
controller so nothing existing was touched:

- `POST api/v1/cinex` - approved Cinex films
  (`app/Http/Controllers/API/TvApiController.php`)
- `POST api/v1/news` - news items from the same RSS service the website
  home page uses

Both use the same sign/salt request format as every other app endpoint.
The two route lines are in `routes/api.php` inside the `v1` group.

**Important decision to confirm with the client:** Cinex films are
creator-sale films on the website. In this TV copy they play without a
creator purchase, because the client asked for a free copy with Cinex and
no subscription. If that is not wanted, remove the `cinex` route in
`routes/api.php` and the Cinex row in the app will stay empty.

The news on/off toggle in this app only controls the app. Turning news off
on the online website copy is a website-side change and is not done here.

## What is implemented

- Netflix-style rows: Live TV, Movies, Cinex, News
- Remote D-pad navigation with visible focus, touch support
- ExoPlayer playback (HLS `.m3u8` and MP4), quality picked from
  1080/720/480 fields when present
- YouTube links open in the browser app instead of ExoPlayer
- News toggle persisted in SharedPreferences
- Loading and error state with retry (press OK on the message)
- TV banner and launcher icon placeholders (replace with real artwork)
- `LEANBACK_LAUNCHER` so it appears on the Android TV home screen

## What remains / known limits

- Game: not included in v1 (see above)
- Search, categories, favourites: not in client scope for v1
- Lists load the first 3 pages (36 items) per row; infinite scroll can be added
- Some Live TV streams may be geo-blocked or need headers; those channels
  will show the "no playable stream" message
- Replace placeholder banner/icon before publishing
- Release signing keystore is not included; create one in Android Studio

## Verification done

Static checks only (no Android SDK in the build environment): XML files
parsed, resource references cross-checked, Kotlin files reviewed for
syntax and missing imports. First real compile is in Android Studio.
