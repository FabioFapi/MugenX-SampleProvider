# Create your own MugenX provider

A step-by-step guide. It starts from a provider that plays one video and adds one feature at a time until you have a complete provider published for every MugenX user.

You need to know some Kotlin. Android experience is not needed: a provider is plain Kotlin/JVM code.

**Contents**

1. [What a provider is](#1-what-a-provider-is)
2. [Set up the project](#2-set-up-the-project)
3. [Your first provider in 40 lines](#3-your-first-provider-in-40-lines)
4. [Read a real source: HTTP, JSON, HTML](#4-read-a-real-source-http-json-html)
5. [Design your ids](#5-design-your-ids)
6. [Details, seasons and episodes](#6-details-seasons-and-episodes)
7. [Playback sources](#7-playback-sources)
8. [Optional features](#8-optional-features)
9. [Test without the app](#9-test-without-the-app)
10. [Publish and update](#10-publish-and-update)
11. [API reference](#11-api-reference)
12. [Troubleshooting](#12-troubleshooting)
13. [Checklist before publishing](#13-checklist-before-publishing)

---

## 1. What a provider is

A provider is where MugenX gets titles and videos from. The app has a few built in. Anyone can publish more as **plugins**, and users install them from Settings → Extensions.

A plugin is made of three published files:

| File | For | Contains |
|---|---|---|
| `repo.json` | everyone | The manifest: name, version, where to download, which class to load |
| `YourProvider.jar` | Android | Your classes converted to `classes.dex` |
| `YourProvider-jvm.jar` | Desktop (Windows, macOS, Linux) | The same classes as normal `.class` files |

When a user installs your provider, MugenX:

1. downloads the jar for its platform;
2. creates your class (the `entryClass` in the manifest) with its **no-argument constructor**;
3. checks that it supports `metadata.apiVersion` (now 5 and 6), and refuses the plugin otherwise;
4. calls `attach(context)` once, passing its HTTP client, a private storage, a cache folder and a logger;
5. from then on calls your methods (`search`, `loadDetails`, `loadLinks`…) whenever the user browses.

Your jar contains **only your code** (plus any extra library you need). The MugenX API, Kotlin, coroutines, OkHttp and kotlinx.serialization are supplied by the app at runtime.

> **Content.** MugenX plays whatever your provider links to, and you are responsible for it. Publish providers for content you are allowed to share.

---

## 2. Set up the project

1. **Get the template.** On GitHub, open [MugenX-SampleProvider](https://github.com/FabioFapi/MugenX-SampleProvider), then **Use this template** (or **Fork**), and clone your copy.
2. **Install the tools:**
   - JDK 17 or newer;
   - the Android SDK with one platform. Android Studio installs it, or use the command-line tools: `sdkmanager "platforms;android-36"`.
3. **Check that everything works:**
   ```bash
   ./gradlew test dist
   ```
   `build/dist/` now contains the two jars, `repo.json` and `catalog.json`.
4. **Give it your identity.** At the top of `build.gradle.kts`:
   ```kotlin
   version = "1"                       // raise it on every release
   val pluginFileName = "MySite"       // MySite.jar, MySite-jvm.jar

   val manifest = mapOf(
       "repositoryName" to "My providers",
       "id" to "yourname.mysite",      // unique and PERMANENT: see below
       "displayName" to "My Site",
       "description" to "Films and series from mysite",
       "entryClass" to "io.github.yourname.mysite.MySiteProvider",
       "author" to "yourname",
       "language" to "en",             // shown as a filter in Settings → Extensions
   )
   ```
   - `id` identifies your provider forever. MugenX saves it with every title in history, favourites and Continue watching, so if you change it after release those entries stop working. Prefix it with your name to avoid clashes, e.g. `yourname.mysite`.
   - Also rename the package `com.example.mugenx.sample` to your own, e.g. `io.github.yourname.mysite`. Then `entryClass` is that package plus the class name.

> You can delete the sample files (`Catalog.kt`, `CatalogRepository.kt`, `Mapping.kt`, `ReleaseSchedule.kt`, `SampleSettings.kt`, `catalog.json` and their tests) once you no longer need them as a reference. Keep `FakeProviderContext.kt` and `PluginJarTest.kt`.

---

## 3. Your first provider in 40 lines

A provider must implement three methods: `search`, `loadDetails` and `loadLinks`. Everything else is optional.

```kotlin
package io.github.yourname.mysite

import com.rix.mugenx.core.model.MediaDetails
import com.rix.mugenx.core.model.MediaItem
import com.rix.mugenx.core.model.MediaType
import com.rix.mugenx.core.model.PagedResult
import com.rix.mugenx.core.model.SearchQuery
import com.rix.mugenx.core.providerapi.ContentProvider
import com.rix.mugenx.core.providerapi.PROVIDER_API_VERSION
import com.rix.mugenx.core.providerapi.PlaybackSource
import com.rix.mugenx.core.providerapi.ProviderCapability
import com.rix.mugenx.core.providerapi.ProviderMetadata

class MySiteProvider : ContentProvider {

    override val metadata = ProviderMetadata(
        id = "yourname.mysite",
        displayName = "My Site",
        capabilities = setOf(ProviderCapability.METADATA_SEARCH, ProviderCapability.DETAILS, ProviderCapability.STREAMING_LINKS),
        apiVersion = PROVIDER_API_VERSION,
    )

    private val bunny = MediaItem(
        id = "big-buck-bunny",
        sourceProviderId = metadata.id,
        type = MediaType.MOVIE,
        title = "Big Buck Bunny",
        posterUrl = "https://archive.org/services/img/BigBuckBunny_124",
        backdropUrl = null,
        year = 2008,
    )

    override suspend fun search(query: SearchQuery): PagedResult<MediaItem> {
        val found = listOf(bunny).filter { it.title.contains(query.text, ignoreCase = true) }
        return PagedResult(items = found, page = query.page, hasMore = false)
    }

    override suspend fun loadDetails(item: MediaItem): MediaDetails =
        MediaDetails(item = bunny, synopsis = "A giant rabbit takes revenge.", genres = listOf("Animation"), cast = emptyList())

    override suspend fun loadLinks(item: MediaItem): List<PlaybackSource> = listOf(
        PlaybackSource.Media3Playable(
            uri = "https://archive.org/download/BigBuckBunny_124/Content/big_buck_bunny_720p_surround.mp4",
            mimeType = "video/mp4",
        ),
    )
}
```

Set `entryClass` to this class and run `./gradlew test dist`. This is already a valid provider: search "bunny" in MugenX and press Play.

Three details here are mandatory:
- `apiVersion = PROVIDER_API_VERSION`: always the constant, never a typed number. The compiler copies in the version of the API jars in `libs/`, which is exactly what the app checks.
- `sourceProviderId = metadata.id` on **every** `MediaItem` you create. MugenX uses it to know which provider to ask for details and links.
- A no-argument constructor: MugenX creates the class by reflection.

---

## 4. Read a real source: HTTP, JSON, HTML

### The HTTP client

Use the app's OkHttp client, which you receive in `attach`. It shares the app's connection pool and settings, and works the same on Android and desktop.

```kotlin
private lateinit var http: OkHttpClient
private lateinit var logger: ProviderLogger

override fun attach(context: ProviderContext) {
    http = context.httpClient
    logger = context.logger
}

/** OkHttp blocks: always move it off the caller's thread. */
private suspend fun get(url: String, referer: String? = null): String = withContext(Dispatchers.IO) {
    val request = Request.Builder().url(url)
        .header("User-Agent", "Mozilla/5.0")
        .apply { if (referer != null) header("Referer", referer) }
        .build()
    http.newCall(request).execute().use { response ->
        if (!response.isSuccessful) throw IOException("mysite answered ${response.code}")
        response.body.string()
    }
}
```

MugenX calls your methods from its own coroutines, often on the **main thread**, and does not switch threads for you. A blocking call outside `Dispatchers.IO` freezes the app, and on Android it fails with `NetworkOnMainThreadException`.

`metadata` is read **before** `attach`, so it must not use anything you set up there.

### JSON

`kotlinx.serialization` is supplied by the app. The `plugin.serialization` Gradle plugin is already set up, so just annotate your classes:

```kotlin
@Serializable
data class ApiShow(val id: Int, val name: String, val image: String? = null, val year: Int? = null)

private val json = Json { ignoreUnknownKeys = true } // tolerate new fields from the site

suspend fun searchApi(text: String): List<ApiShow> =
    json.decodeFromString(ListSerializer(ApiShow.serializer()), get("https://api.mysite.example/search?q=" + URLEncoder.encode(text, "UTF-8")))
```

### HTML

An HTML parser is not among the libraries the app supplies to plugins, so you ship one with yours. In `build.gradle.kts`:

```kotlin
bundled("org.jsoup:jsoup:1.22.2")
```

`bundled` libraries are compiled in and packed into both jars.

```kotlin
suspend fun searchHtml(text: String): List<MediaItem> {
    val base = "https://mysite.example"
    val page = Jsoup.parse(get("$base/search?q=" + URLEncoder.encode(text, "UTF-8")), base)
    return page.select("div.card").map { card ->
        MediaItem(
            id = card.selectFirst("a")!!.absUrl("href"),   // the page URL makes a stable id
            sourceProviderId = metadata.id,
            type = if (card.hasClass("series")) MediaType.TV_SHOW else MediaType.MOVIE,
            title = card.selectFirst(".title")!!.text(),
            posterUrl = card.selectFirst("img")?.absUrl("src"),
            backdropUrl = null,
            year = card.selectFirst(".year")?.text()?.toIntOrNull(),
        )
    }
}
```

**Never bundle** Kotlin, coroutines, OkHttp, Okio, kotlinx.serialization or the MugenX API. The app already has them, and a second copy causes `ClassCastException` or `LinkageError`. The template marks them `compileOnly`; keep them that way.

---

## 5. Design your ids

`MediaItem.id` is the only thing MugenX gives back to you when it calls `loadDetails(item)` or `loadLinks(item)`. That may happen days later, after a restart, from history or favourites. So the id must be enough to find the title again on its own:

| Good id | Bad id |
|---|---|
| The site's page URL: `https://mysite.example/film/123-sintel` | A position in a list: `3` |
| The site's own key: `tt1727587`, `123` | Something that expires: a session token, a signed video URL |

For episodes, encode everything you need to find the video in the episode's own `MediaItem.id`. Two common choices:
- the episode page URL;
- a composite id like `"123/s1e4"`. The sample uses `"caminandes/2"` and the `ItemIds` helper in `Mapping.kt`.

The rest of the `MediaItem` (`title`, `posterUrl`, `year`, `badges`, `score`) is what the app shows on the card.

---

## 6. Details, seasons and episodes

`loadDetails` fills the details screen:

```kotlin
override suspend fun loadDetails(item: MediaItem): MediaDetails {
    val show = fetchShow(item.id)                       // your code
    return MediaDetails(
        item = item.copy(title = show.title, posterUrl = show.poster ?: item.posterUrl),
        synopsis = show.plot,
        genres = show.genres,
        cast = show.actors,
        seasons = show.seasons.map { season ->
            Season(
                number = season.number,
                episodes = season.episodes.map { ep ->
                    Episode(
                        item = MediaItem(
                            id = ep.pageUrl,            // what loadLinks will receive
                            sourceProviderId = metadata.id,
                            type = MediaType.EPISODE,
                            title = "${show.title} · ${ep.title}",
                            posterUrl = ep.thumbnail ?: show.poster,
                            backdropUrl = null,
                            year = show.year,
                        ),
                        seasonNumber = season.number,
                        episodeNumber = ep.number,
                        title = ep.title,
                        thumbnailUrl = ep.thumbnail,
                        synopsis = ep.plot,
                        runtimeMinutes = ep.minutes,
                    )
                },
            )
        },
        status = show.status,                            // free text: "Ongoing", "Completed"…
        recommendations = show.related.map { it.toMediaItem() },
    )
}
```

A few details:
- Movies have no seasons: leave `seasons` empty.
- `Season.label` replaces the "Season N" title. Use it, for example, for the "SUB" and "DUB" versions of the same series.
- `nextEpisodeAtEpochMillis` shows a countdown to the next episode.
- `Episode.airDateEpochMillis` is when an episode airs: when your provider has no `releaseCalendar` (or it is empty for the week), the app builds the calendar from these dates.
- `externalIds` (TMDB, IMDb, AniList, MyAnimeList) lets the app add extra information, such as reviews. Set it only when you are sure of the ids.
- An exception thrown here is shown to the user, so give it a readable message.

---

## 7. Playback sources

`loadLinks(item)` receives a movie or an episode item, built by you as above. It returns one or more sources; the user can switch between them in the player.

```kotlin
override suspend fun loadLinks(item: MediaItem): List<PlaybackSource> {
    val videos = fetchVideos(item.id)                    // your code
    if (videos.isEmpty()) return listOf(PlaybackSource.Unplayable("No video for this title yet"))
    return videos.map { v ->
        PlaybackSource.Media3Playable(
            uri = v.url,
            mimeType = if (v.url.contains(".m3u8")) "application/x-mpegURL" else "video/mp4",
            headers = mapOf("Referer" to "https://mysite.example/"),   // sent with every video request
            subtitles = v.subs.map { SubtitleTrack(uri = it.url, mimeType = "text/vtt", language = it.lang, label = it.name) },
            label = v.server,                            // "Server 1"
            quality = v.height,                          // 1080 → "Server 1 · 1080p"
        )
    }
}
```

| Source | When |
|---|---|
| `Media3Playable` | MugenX plays it itself: MP4, WebM, HLS (`application/x-mpegURL`), DASH (`application/dash+xml`). Pass `mimeType = null` to let the player detect the format |
| `ExternalApp(intentUri, label)` | Hand the video to another app |
| `Unplayable(reason)` | Nothing to play: the reason is shown to the user instead of an error |

Tips:
- **Video links often expire.** Resolve them here, every time, not in `loadDetails`. Never put them in `MediaItem.id`.
- If the site checks `Referer`, `Origin` or `User-Agent`, put them in `headers`.
- Subtitles: use `text/vtt` for WebVTT and `application/x-subrip` for SRT.
- Order matters: the first source is the one played by default.

---

## 8. Optional features

Each feature has a working example in `SampleProvider.kt`.

### Home rows

Declare `ProviderCapability.HOME_SECTIONS`.

```kotlin
override suspend fun homeSections() = listOf(
    HomeSectionDef(id = "latest", title = "Latest on My Site"),
    HomeSectionDef(id = "popular", title = "Popular"),
)

override suspend fun loadHomeSection(sectionId: String, page: Int): PagedResult<MediaItem> = when (sectionId) {
    "latest" -> fetchLatest(page)
    "popular" -> fetchPopular(page)
    else -> PagedResult(emptyList(), page, hasMore = false)
}
```

Pages start at 1. Return `hasMore = true` and MugenX asks for the next page when the user scrolls.

### Search filters

```kotlin
override fun searchFilters() = listOf(
    SearchFilter(id = "genre", label = "Genre", options = listOf(FilterOption("action", "Action"), FilterOption("drama", "Drama"))),
    SearchFilter(id = "year", label = "Year", options = (2026 downTo 1990).map { FilterOption("$it", "$it") }, multiSelect = false),
)
```

The user's choices arrive in `search(query)` as `query.filters`, a map from filter id to the chosen option ids, e.g. `{"genre": {"action"}}`. A missing filter means "any". `searchFilters()` is **not** `suspend`: build it from fixed values or from data you already have.

### Catalog

The app has a page to browse each source by category, without typing. You describe the categories as a tree:

```kotlin
override suspend fun catalog() = ProviderCatalog(
    nodes = listOf(
        CatalogNode(
            id = "movies", label = "Movies", filters = mapOf("type" to setOf("movie")),
            children = listOf(
                CatalogNode(id = "action", label = "Action", filters = mapOf("genre" to setOf("action"))),
                CatalogNode(id = "drama", label = "Drama", filters = mapOf("genre" to setOf("drama"))),
            ),
        ),
        CatalogNode(id = "series", label = "Series", filters = mapOf("type" to setOf("series"))),
    ),
    browseAll = true,   // adds "All titles": a search with no text and no filters
)
```

- Opening a category calls `search` with an **empty text** and the filters of the category plus those of its parents: "Movies › Action" arrives as `{"type": {"movie"}, "genre": {"action"}}`. If both set the same filter, the child wins. So `search` must work without text.
- The filter ids are yours: use those of `searchFilters()`, or others that only `search` knows.
- A node without `filters` only groups its children. Ids must be unique among siblings.
- Set `browseAll = true` only if your source can list everything.

Without `catalog()`, MugenX builds the categories from `searchFilters()`: one group per filter, one category per option. It needs no declared capability, and API version 6.

### Settings

They appear in Settings → Extensions, behind the options button (⚙) of your installed provider.

```kotlin
override fun settings() = listOf(
    ProviderSetting.Choice("lang", "Language", listOf(FilterOption("en", "English"), FilterOption("it", "Italiano")), default = "en"),
    ProviderSetting.Toggle("dub", "Show dubbed versions", default = true),
    ProviderSetting.Text("domain", "Site address", summary = "Change it if the site moves"),
    ProviderSetting.Text("token", "API key", secret = true),
)

override fun onSettingsChanged() { /* drop caches, sessions… */ }
```

The app saves each value in `context.storage` under its key: toggles as `"true"`/`"false"`, choices as the option id, text as typed. A key exists only after the user changes it, so **always fall back to your default**:

```kotlin
val lang = storage.getString("lang") ?: "en"
```

You can also use `context.storage` for your own data, such as a working domain or a login cookie.

### Release calendar

Declare `ProviderCapability.RELEASE_CALENDAR` and implement:

```kotlin
override suspend fun releaseCalendar(fromEpochMillis: Long, toEpochMillis: Long): List<ScheduledRelease> =
    fetchSchedule()
        .filter { it.airsAt in fromEpochMillis until toEpochMillis }   // start included, end excluded
        .map { ScheduledRelease(item = it.show.toMediaItem(), airingAtEpochMillis = it.airsAt, episodeNumber = it.episode) }
```

The app asks for one week at a time and waits up to 30 seconds per provider.

If the site only gives a weekday, two things change:
- map it onto the dates of the window, as `ReleaseSchedule.kt` does;
- set `hasTime = false` and use local noon of that day.

---

## 9. Test without the app

You do not need MugenX to develop. `FakeProviderContext` gives your provider everything `attach` would.

```kotlin
class MySiteProviderTest {
    @Test
    fun `search finds a known title`() = runBlocking {
        val provider = MySiteProvider().apply { attach(FakeProviderContext()) }   // real network
        val results = provider.search(SearchQuery("sintel"))
        assertTrue(results.items.isNotEmpty())
        val links = provider.loadLinks(results.items.first())
        println(links)
    }
}
```

Run it with:

```bash
./gradlew test --tests '*MySiteProviderTest*'
```

Output from `println` is shown in the console.

Keep these tests from the template:

| Test | Catches |
|---|---|
| `PluginJarTest` | Loads the **built jar** like the app does, with only the libraries the app supplies. A forgotten `bundled(...)` fails here with `NoClassDefFoundError` instead of on the user's phone |
| `metadata is built for the API version in libs` | A hard-coded `apiVersion` |

Tests that use the network can fail when the site is down. The sample runs its network checks only when `LIVE_CHECK=1` is set; you can do the same.

### Try it in the real app

- **Desktop**, before publishing:
  ```bash
  ./gradlew dist -PrepoBaseUrl=http://localhost:8000
  python3 -m http.server 8000 -d build/dist
  ```
  Then add `http://localhost:8000/repo.json` in Settings → Extensions.
- **Android** accepts only `https` repositories. Push and use the published URL (next section).
- **Logs:** `context.logger` messages appear with the tag `Plugin:<your id>`. On Android, read them with `adb logcat -s Plugin:yourname.mysite`.

---

## 10. Publish and update

### First release

1. In your GitHub repository, open Settings → Actions → General → Workflow permissions and choose **Read and write**.
2. Push to `main`. The workflow runs the tests, builds and publishes `build/dist/` to the `builds` branch.
3. Share this URL. Users add it in Settings → Extensions → Add repository.
   ```
   https://raw.githubusercontent.com/<you>/<repo>/builds/repo.json
   ```

### Updates

Raise `version` in `build.gradle.kts` and push. MugenX compares versions part by part (`1.10` is newer than `1.9`) and offers the update only when the number goes up.

To change only the content of a JSON-driven provider like the sample, editing the JSON is enough, without a new version.

### repo.json fields

The build writes `repo.json` for you. This is what each field means:

| Field | Required | Meaning |
|---|---|---|
| `name` | yes | Repository name shown in the app |
| `providers[].id` | yes | Same as `metadata.id` |
| `providers[].displayName` | yes | Name in the Extensions list |
| `providers[].downloadUrl` | for Android | The dex jar |
| `providers[].desktopDownloadUrl` | for desktop | The JVM jar. Without it, the plugin shows as unavailable on PC |
| `providers[].entryClass` | yes | Full class name of your `ContentProvider` |
| `providers[].apiVersion` | yes | Must be a version the app supports, or the app shows the plugin as not installable |
| `providers[].version` | recommended | Needed for updates |
| `description`, `author`, `language`, `contentTypes`, `sizeBytes` | no | Shown in the list and used by its filters |

One repository can list several providers: add more entries to `providers`. They can live in the same jar, as long as each one has its own `entryClass`.

### When MugenX changes its API

When a new MugenX version raises `PROVIDER_API_VERSION`, your provider keeps working as long as the app still supports the version it was built for. After that, users see it as not installable until you update it. The other way round, a plugin built for a newer API than the user's app asks them to update the app.

1. Refresh the API copy in `libs/`:
   ```bash
   bash tools/update-mugenx-api.sh /path/to/MugenX
   ```
   It prints the new version.
2. Set `providerApiVersion` in `build.gradle.kts` to that number.
3. Fix the compile errors.
4. Raise `version` and push.

---

## 11. API reference

### `ContentProvider`

| Member | Required | Notes |
|---|---|---|
| `val metadata: ProviderMetadata` | yes | `id`, `displayName`, `capabilities`, `apiVersion = PROVIDER_API_VERSION`. Read before `attach` |
| `fun attach(context: ProviderContext)` | no | Called once, before any other call |
| `suspend fun search(query: SearchQuery): PagedResult<MediaItem>` | yes | `query.text`, `query.page` (from 1), `query.filters` |
| `suspend fun loadDetails(item: MediaItem): MediaDetails` | yes | |
| `suspend fun loadLinks(item: MediaItem): List<PlaybackSource>` | yes | Movie or episode item |
| `fun searchFilters(): List<SearchFilter>` | no | Not suspending |
| `fun settings(): List<ProviderSetting>` | no | Not suspending |
| `fun onSettingsChanged()` | no | |
| `suspend fun catalog(): ProviderCatalog?` | no | API 6. Without it, the categories come from `searchFilters()` |
| `suspend fun homeSections(): List<HomeSectionDef>` | no | Declare `HOME_SECTIONS` |
| `suspend fun loadHomeSection(sectionId: String, page: Int): PagedResult<MediaItem>` | no | |
| `suspend fun releaseCalendar(fromEpochMillis: Long, toEpochMillis: Long): List<ScheduledRelease>` | no | Declare `RELEASE_CALENDAR` |

**Capabilities:** `METADATA_SEARCH`, `DETAILS`, `STREAMING_LINKS`, `HOME_SECTIONS`, `RELEASE_CALENDAR`.

### `ProviderContext`

| Member | Type | Use |
|---|---|---|
| `httpClient` | `okhttp3.OkHttpClient` | All network requests |
| `storage` | `KeyValueStorage` (`getString`, `putString`, `keys`) | Settings values and your own small data. Private to your provider, kept across restarts |
| `cacheDir` | `java.io.File` | Your private cache folder. The system may clear it |
| `logger` | `ProviderLogger` (`debug`, `warn`) | App log, tag `Plugin:<id>` |
| `appVersion` | `String` | MugenX version |

### Models (`com.rix.mugenx.core.model`)

| Class | Fields |
|---|---|
| `MediaItem` | `id`, `sourceProviderId`, `type` (`MOVIE`, `TV_SHOW`, `EPISODE`, `ANIME`), `title`, `posterUrl`, `backdropUrl`, `year`, `badges` (labels on the poster), `score` |
| `MediaDetails` | `item`, `synopsis`, `genres`, `cast`, `seasons`, `status`, `score`, `recommendations`, `nextEpisodeAtEpochMillis`, `externalIds` |
| `Season` | `number`, `episodes`, `label` |
| `Episode` | `item`, `seasonNumber`, `episodeNumber`, `title`, `thumbnailUrl`, `synopsis`, `airDateEpochMillis`, `runtimeMinutes`, `isFiller` |
| `ExternalIds` | `aniList`, `myAnimeList`, `tmdb`, `imdb` |
| `PagedResult<T>` | `items`, `page`, `hasMore` |
| `SearchQuery` | `text`, `page`, `filters` |
| `ProviderCatalog` | `nodes`, `browseAll` |
| `CatalogNode` | `id`, `label`, `filters`, `children` |
| `HomeSectionDef` | `id`, `title` |
| `ScheduledRelease` | `item`, `airingAtEpochMillis`, `hasTime`, `episodeNumber`, `totalEpisodes`, `note` |

### Playback (`com.rix.mugenx.core.providerapi`)

| Class | Fields |
|---|---|
| `PlaybackSource.Media3Playable` | `uri`, `mimeType`, `headers`, `subtitles`, `label`, `quality` |
| `PlaybackSource.ExternalApp` | `intentUri`, `label` |
| `PlaybackSource.Unplayable` | `reason` |
| `SubtitleTrack` | `uri`, `mimeType`, `language`, `label` |

`Media3Playable.isDub` is ignored by the app and kept only for compatibility with older plugins. Use named arguments and leave it out.

---

## 12. Troubleshooting

| What you see | Cause | Fix |
|---|---|---|
| "Unable to read the repository" / "Invalid manifest format" | The URL is not a `repo.json`, or the JSON is broken | Open the URL in a browser. Before the first build there is no `builds` branch yet |
| "The repository answered with code 404" | Wrong URL, or the workflow has not published yet | Check the Actions tab of your repository |
| "Plugin for provider version X, the app uses Y" | The app does not support the API version of the plugin | Section 10, "When MugenX changes its API" (or update the app) |
| "This repository publishes no desktop build of this plugin" | `desktopDownloadUrl` missing | Publish the `-jvm.jar` (the template does it) |
| "Unable to load the provider: io.github.you.MySiteProvider" (just your class name) | `entryClass` is wrong: the class is not in the jar | Full name, package included |
| "Unable to load the provider: org/jsoup/Jsoup" (a path with slashes) | A library your code uses is neither supplied by the app nor bundled | Add it with `bundled(...)`. `PluginJarTest` finds this before you publish |
| "Unable to load the provider: io.github.you.MySiteProvider.&lt;init&gt;()" | The class has no no-argument constructor | Remove the constructor parameters and take what you need in `attach` |
| "X does not implement ContentProvider" | The `entryClass` is not your provider class | Point it at the class that implements `ContentProvider` |
| `ClassCastException` / `LinkageError` mentioning kotlin, okhttp… | You bundled a library the app already has | Make it `compileOnly` again |
| `UninitializedPropertyAccessException` (`lateinit`) | A method used something set up in `attach`, or `metadata` did | Never use `attach` state in `metadata`, in property initialisers or in the constructor |
| The app freezes, or the error says `NetworkOnMainThreadException` | Blocking call outside `Dispatchers.IO`: MugenX may call you on the main thread | Wrap OkHttp calls in `withContext(Dispatchers.IO)` |
| A catalog category is empty | `search` returns nothing for an empty text, or ignores the filter ids of the category | Handle `query.text == ""` and the filters you put in `catalog()` |
| Details or Play open another provider's content | `sourceProviderId` not set to your `metadata.id` | Set it on every `MediaItem`, episodes included |
| Favourites or history entries stop working | `id` changed, or `MediaItem.id` was not stable | Keep ids stable (section 5) |
| The update is not offered | `version` was not raised | Raise it and push |
| Video does not start (403, black screen) | Expired link or missing headers | Resolve links in `loadLinks` and add `Referer`/`User-Agent` to `headers` |

---

## 13. Checklist before publishing

- [ ] `id` is unique (prefixed with your name) and you will never change it.
- [ ] `apiVersion = PROVIDER_API_VERSION` and `providerApiVersion` matches the jars in `libs/`.
- [ ] The entry class has a no-argument constructor and `metadata` does not use `attach` state.
- [ ] Every `MediaItem` has `sourceProviderId = metadata.id` and a stable `id`.
- [ ] Network calls use `context.httpClient` inside `withContext(Dispatchers.IO)`.
- [ ] Errors have readable messages; "no video" returns `Unplayable`.
- [ ] Settings fall back to their defaults when the key is missing.
- [ ] Only extra libraries are `bundled`; app libraries stay `compileOnly`.
- [ ] `./gradlew test dist` passes, `PluginJarTest` included.
- [ ] Tried in MugenX desktop with a local server, or on Android from the published URL.
- [ ] `version` raised for every release.
