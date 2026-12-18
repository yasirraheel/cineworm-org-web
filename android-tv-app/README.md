# Cineworm TV - Android TV App (v6.1)

## What's new in v6.1

- **News opens inside the app**: tapping a news item opens the article
  in an in-app WebView reader with a Close button, instead of
  redirecting to the website/browser. Links inside the article also
  stay inside the app; non-web schemes are blocked. Back goes back a
  page, or closes the reader when there is no history.
  Version 6.1 (versionCode 7).

## What's new in v6

- **Random movie autoplay**: the app opens straight into a random movie
  playing full screen, like switching a TV on. When a movie ends, the
  next random movie starts automatically and keeps rolling. Works for
  direct streams (ExoPlayer) and YouTube/Vimeo embeds. A broken or
  blocked title is skipped to the next random movie (up to 5 skips in a
  row, then the normal error screen). The same title never plays twice
  in a row. Pressing Back from the player returns to the menu as before
  and does not relaunch autoplay; reopening the app starts it again.
  Version 6.0 (versionCode 6).

Native Kotlin Android app for Cineworm TV. This is **not** a WebView wrapper:
it talks directly to the Cineworm API (`api/v1`) and plays streams with
media3 ExoPlayer.

Built for the client request: a downloadable TV app like Netflix, controlled
by remote, with **no login, no subscription, no dashboard**. Only:

- Live TV
- Movies
- Cinex
- News feed (can be turned off in Settings, choice is saved)
- Search (movies + live TV)

The game is **not** included. The website game does not work on TV
with a remote, so it was left out as the client allowed. It can be added
later as a native screen if needed.

Works on Android TV (main target), tablet and mobile. D-pad focus with a
clear white border and scale-up on the focused card, touch also works.
Version 2.0 (versionCode 2), package `com.cineworm.tv`.

## What's new in v2

- **Left navigation rail**: Home, Movies, Live TV, Cinex, News (hidden when
  news is off), Search, Settings. Icons only; it expands with labels while
  focus is inside it, with a red selected indicator. Netflix palette
  (near-black `#141414`, accent `#E50914`).
- **Hero banner** on Home: featured movies rotate every 8 seconds with a
  crossfade, backdrop image with gradient, big title, rating/year/duration/
  genre meta fetched lazily from details, Play and More Info buttons.
  Rotation pauses while a hero button is focused.
- **Rows and grids**: portrait poster cards (2:3) for Movies/Cinex,
  landscape cards (16:9) for Live TV/News, focus scale 1.1 with white
  border and shadow, meta reveal on focus, per-row focus memory (moving
  up/down returns to the card you last focused in that row).
- **Details screen**: backdrop + gradient, poster, title, meta, genres,
  description, cast/director when available, Play button, related row.
  Live TV gets a simpler channel page (logo, category, description,
  related channels).
- **Search**: remote-friendly on-screen keyboard (A-Z, 0-9, space,
  backspace, clear) plus a text field for touch/hardware keyboards,
  debounced API search, results grid, empty state.
- **Settings**: News ON/OFF switch (persisted), About/version, server URL.
- **Custom Netflix-style player controls** (the default PlayerView
  controller is not used): top title + back hint, centre play/pause and
  -10/+10 buttons, red seek bar with buffered progress, current/remaining
  time, quality selector when multiple quality URLs exist (1080/720/480),
  subtitle selector when subtitle tracks exist (SRT/VTT/ASS/TTML),
  auto-hide after 4 seconds, buffering spinner, error overlay with
  Retry/Back, automatic fall-through to the next quality/server on error,
  resume position kept when switching quality or subtitles, tuned
  buffering (15s min / 50s max), immersive fullscreen, screen kept on.
  Remote: OK shows controls or toggles play, Left/Right seek 10s when
  controls are hidden or the seek bar is focused, Up/Down show controls,
  Back hides controls first, then exits.
- **States**: animated shimmer skeleton rows while loading, error state
  with Retry, empty states for sections and search.
- **Responsive**: dp-based layouts with larger sizes on sw600dp+ screens
  (tablet/TV), grid column count computed from screen width, portrait
  mobile stays usable with the narrow rail.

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
- `POST api/v1/movies_details`, `POST api/v1/livetv_details` - details and
  stream URLs, sent with empty `user_id`, so no login/subscription check
  blocks playback. Movie details also provide quality URLs
  (`video_url_1080/720/480`), subtitle tracks (`subtitle_url1..3`),
  rating, genres, cast and related movies. Live details provide
  `tv_url/tv_url2/tv_url3`, description, category and related channels.
- `POST api/v1/search` - `search_text` param; the app uses the `movies[]`
  and `live_tv[]` results (shows/sports are not played by this app).

Two read-only endpoints were added for this app earlier, in a separate
controller so nothing existing was touched:

- `POST api/v1/cinex` - approved Cinex films
  (`app/Http/Controllers/API/TvApiController.php`)
- `POST api/v1/news` - news items from the same RSS service the website
  home page uses

Both use the same sign/salt request format as every other app endpoint.
The two route lines are in `routes/api.php` inside the `v1` group.

Known API gaps handled in the app: there is no separate backdrop field, so
the hero/details backdrop uses `movie_image` (poster as fallback) with a
gradient scrim; any missing meta field (rating, year, genres, cast) is
simply hidden instead of showing blanks.

**Important decision to confirm with the client:** Cinex films are
creator-sale films on the website. In this TV copy they play without a
creator purchase, because the client asked for a free copy with Cinex and
no subscription. If that is not wanted, remove the `cinex` route in
`routes/api.php` and the Cinex row in the app will stay empty.

The news on/off toggle in this app only controls the app. Turning news off
on the online website copy is a website-side change and is not done here.

## What remains / known limits

- Game: not included (see above)
- Lists load the first 3 pages (36 items) per row; infinite scroll can be added
- Some Live TV streams may be geo-blocked or need headers; the player tries
  the next server, then shows the error overlay with Retry
- YouTube links open in the browser app instead of ExoPlayer
- Replace placeholder banner/icon before publishing
- Release signing keystore is not included; create one in Android Studio

## Verification done

Static checks only (no Android SDK in the build environment): XML files
parsed, resource references (`R.id`, `R.layout`, `R.drawable`, `R.string`,
`R.color`, `R.dimen`, `R.style`) cross-checked against definitions, Kotlin
brace balance checked. First real compile is in Android Studio.


## v3 (15 Dec 2026)

- Portrait phone layout: bottom navigation + top bar (Netflix mobile
  style), full-width hero, equal single-line Play / More Info buttons,
  search stacked with system keyboard. Landscape, tablet and TV keep
  the left rail.
- API text is sanitised everywhere: JSON null never shows as "null",
  HTML tags and entities (&rsquo; etc.) in descriptions are decoded.
- Details screen: smaller wrapping title, centerCrop images with no
  black bars, single meta line for live channels.
- YouTube links always open in the YouTube app/browser, never in the
  in-app player. YouTube entries are removed from quality choices.

## v4 fixes (15 Dec 2026)

- Movies grid: card height now computed deterministically from column
  width (true 2:3 poster). The old post-layout measurement could read
  the full RecyclerView width and produce tall thin strips.
- News: live API returned `image: ""` for all 30 items (RSS service
  only read `<enclosure>`). TvApiController now extracts the article
  image from the full-content HTML. App shows a compact text card
  (feed, date, headline, excerpt) with no empty image area when an
  item truly has no image.
- Details: description collapsed to 6 lines with Read more, paragraph
  breaks kept, trailing credits trimmed, back button over a scrim.
- Player root cause: catalogue streams are page links, not media
  files. Survey of first 60 movies: 58 YouTube, 2 Vimeo, 0 direct
  HLS/MP4. Both Live TV channels are YouTube (one as a full iframe
  snippet, now parsed). ExoPlayer cannot play a YouTube/Vimeo page,
  hence "This stream could not be played."
- YouTube and Vimeo now play EMBEDDED inside the app player screen
  via the official iframe APIs in a WebView, with back/title/
  play-pause overlay, fullscreen handling and lifecycle pause.
  If an owner blocks embedding, a clear message shows with an
  Open in YouTube fallback button for that video only.
- Direct streams (HLS/DASH/MP4/WebM/MKV) stay in ExoPlayer with
  browser user-agent, Referer/Origin headers, cross-protocol
  redirects and explicit mime types. Playback errors now show the
  ExoPlayer error code name and are logged (CinewormPlayer tag).
