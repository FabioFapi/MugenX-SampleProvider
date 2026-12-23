# MugenX Sample Provider

A complete, working content provider for [MugenX](https://github.com/FabioFapi/MugenX), meant to be **read, run and copied**.

- **For users:** a free provider with legal content. It lists Blender Foundation open movies (Creative Commons), with HD sources, adaptive HLS streams and subtitles.
- **For developers:** a template to build your own provider. It uses every part of the provider API and ships with tests and a publishing pipeline.

| Uses | Where |
|---|---|
| Search with filters and paging | `search`, `searchFilters` |
| Catalog: categories to browse without typing | `catalog` |
| Home rows | `homeSections`, `loadHomeSection` |
| Details: synopsis, genres, seasons and episodes, recommendations, next-episode countdown | `loadDetails` |
| Several sources with quality, HLS and MP4, subtitles, "unplayable" fallback | `loadLinks` |
| User settings shown inside MugenX | `settings`, `onSettingsChanged` |
| Release calendar | `releaseCalendar` |
| The app's HTTP client, cache folder, storage and logger | `attach(ProviderContext)` |

> 📖 **Want to build your own provider?** Follow the step-by-step guide: **[docs/CREATE_A_PROVIDER.md](docs/CREATE_A_PROVIDER.md)**. It starts from a 40-line provider and covers HTTP and HTML parsing, episodes, playback sources, settings, testing, publishing and troubleshooting.

---

## Try it in MugenX

Settings → Extensions → Add repository:

```
https://raw.githubusercontent.com/FabioFapi/MugenX-SampleProvider/builds/repo.json
```

Install **Open Movies (Sample)**. It works on Android and on desktop.

---

## How a MugenX provider works

```
 repo.json ──► MugenX downloads the jar for its platform
                 Android: SampleProvider.jar      (classes.dex, DexClassLoader)
                 Desktop: SampleProvider-jvm.jar  (.class files, URLClassLoader)
           ──► new SampleProvider()               (entryClass, no-argument constructor)
           ──► metadata.apiVersion supported by the app ?  otherwise refused
           ──► attach(ProviderContext)            (httpClient, storage, cacheDir, logger)
           ──► search / homeSections / loadDetails / loadLinks / …  (suspend, any thread)
```

A provider is a plain Kotlin/JVM library. It is compiled **against** the MugenX API but **does not contain it**: at runtime the app supplies these libraries, so they are `compileOnly` and never bundled:

| Supplied by the app | Package |
|---|---|
| Provider API and models | `com.rix.mugenx.core.providerapi`, `com.rix.mugenx.core.model` |
| Kotlin standard library | `kotlin.*` |
| Coroutines | `kotlinx.coroutines.*` |
| kotlinx.serialization (core and JSON) | `kotlinx.serialization.*` |
| OkHttp / Okio | `okhttp3.*`, `okio.*` |

You must ship anything else yourself: declare it as `bundled(...)` in `build.gradle.kts`.

---

## Project layout

| Path | What it is |
|---|---|
| `src/main/kotlin/.../SampleProvider.kt` | **Start here.** The `ContentProvider`, i.e. the `entryClass` of the manifest |
| `src/main/kotlin/.../Catalog.kt` | Format of `catalog.json`: the "website" of this sample |
| `src/main/kotlin/.../CatalogRepository.kt` | Download with the app's OkHttp, with a cache and an offline fallback |
| `src/main/kotlin/.../Mapping.kt` | Catalog → `MediaItem`, `Season`/`Episode`, `PlaybackSource` |
| `src/main/kotlin/.../SampleSettings.kt` | Settings shown in the app and how to read them |
| `src/main/kotlin/.../ReleaseSchedule.kt` | Weekly schedule → release calendar |
| `src/test/kotlin/.../FakeProviderContext.kt` | Runs a provider on a plain JVM, no app needed |
| `src/test/kotlin/.../SampleProviderTest.kt` | Every API method, offline |
| `src/test/kotlin/.../PluginJarTest.kt` | Loads the built jar like MugenX does: catches missing libraries |
| `src/test/kotlin/.../LiveCatalogTest.kt` | With the network: every video URL still answers |
| `catalog.json` | The titles. Also bundled in the jar as an offline copy |
| `libs/` | Snapshot of the MugenX API jars (see "When MugenX changes its API") |
| `build.gradle.kts` | The values to change for your provider are at the top |
| `.github/workflows/build.yml` | Test, build and publish to the `builds` branch |

---

## Build and test locally

You need:
- **JDK 17+**;
- the **Android SDK** with at least one platform installed. Only `android.jar` is used; `d8` comes from Google Maven.

The SDK is found through `ANDROID_HOME`, `sdk.dir` in `local.properties`, or the default Android Studio location.

```bash
./gradlew test                                      # all tests, offline (~30 s the first time)
LIVE_CHECK=1 ./gradlew test --tests '*LiveCatalogTest*'   # also hits the real URLs
./gradlew dist                                      # build/dist/: both jars, repo.json, catalog.json
```

### Try your build in MugenX desktop before publishing

```bash
./gradlew dist -PrepoBaseUrl=http://localhost:8000
python3 -m http.server 8000 -d build/dist
```

Then add `http://localhost:8000/repo.json` in MugenX desktop.

On Android, MugenX only accepts `https` repositories (cleartext HTTP is blocked), so test there through the published `builds` branch.

---

## Make your own provider

The short version is below. For the full walkthrough, see **[docs/CREATE_A_PROVIDER.md](docs/CREATE_A_PROVIDER.md)**.

1. **Fork** this repository (or use it as a template), and clone it.
2. **Rename** the package `com.example.mugenx.sample` to your own, such as `io.github.you.mugenx.mysite`.
3. **Edit the top of `build.gradle.kts`:**
   - `id`: unique and permanent. MugenX stores it with history and favourites, so never change it after release.
   - `displayName`, `description`, `author`, `language`.
   - `entryClass`: the full name of your `ContentProvider` class.
   - `pluginFileName`.
4. **Replace the "website":**
   - Swap `Catalog.kt` and `CatalogRepository.kt` for code that reads your source. Use `context.httpClient`, and `bundled("org.jsoup:jsoup:…")` if you parse HTML.
   - Keep the mapping to MugenX models in one place, like `Mapping.kt`.
5. **Keep the tests green:**
   - update `SampleProviderTest` with your expectations;
   - keep `PluginJarTest` as it is, because it checks the jar really loads.
6. **Push to `main`.** GitHub Actions builds and publishes to the `builds` branch. Your repository URL is then:
   ```
   https://raw.githubusercontent.com/<you>/<repo>/builds/repo.json
   ```
   (In Settings → Actions → General, the workflow needs "Read and write permissions".)
7. **Release updates:** raise `version` in `build.gradle.kts`. MugenX only offers an update when the version goes up.

---

## Rules that are easy to get wrong

| Rule | Why |
|---|---|
| `apiVersion = PROVIDER_API_VERSION` (the constant, not a number) | It records the API your jar was compiled against. MugenX refuses plugins built for a version it does not support |
| Keep a public no-argument constructor on the entry class | MugenX creates it by reflection |
| `metadata` must not depend on `attach` | The app reads it before calling `attach` |
| Every `MediaItem` has `sourceProviderId = metadata.id` | Otherwise the app asks another provider for its details and links |
| `MediaItem.id` must find the title again, even after a restart | It is saved in history, favourites and Continue watching. Use a stable key or URL, never a list index |
| Do blocking I/O inside `withContext(Dispatchers.IO)` | OkHttp `execute()` blocks, and methods are called from the app's coroutines |
| Keep shared state thread safe | Several calls can run at the same time (here: a `Mutex` around the catalog) |
| Throw with a readable message, or return `PlaybackSource.Unplayable(reason)` | The app shows that message to the user |
| Setting values may be missing | The app saves a value only after the user changes it, so always fall back to the default |
| `search` must accept an empty text | Browsing a catalog category is a search with only filters |
| `searchFilters()` and `settings()` are not `suspend` | Build them from data you already have (here: the cached catalog) |
| Never bundle Kotlin, coroutines, OkHttp, serialization or the API | Two copies of the same classes → `ClassCastException` / `LinkageError` |
| Use the same Kotlin version as MugenX, or an older one | The app supplies the Kotlin standard library |
| Declare `RELEASE_CALENDAR` only if you implement `releaseCalendar` | The calendar asks only providers that declare it |

---

## When MugenX changes its provider API

```bash
bash tools/update-mugenx-api.sh /path/to/MugenX   # rebuilds libs/*.jar, prints PROVIDER_API_VERSION
```

1. Set `providerApiVersion` in `build.gradle.kts` to the printed number.
2. Fix any compile errors.
3. Raise `version` and push.

Users then reinstall or update the provider from Settings → Extensions.

MugenX also accepts plugins built for the previous API versions it still supports (now 5 and 6), so an update is not always urgent: a plugin built for 5 works, it only cannot declare its own `catalog`. The history of the versions is at the top of [`ContentProvider.kt`](https://github.com/FabioFapi/MugenX/blob/main/core/provider-api/src/commonMain/kotlin/com/rix/mugenx/core/providerapi/ContentProvider.kt).

---

## Content and credits

The films are by the **Blender Foundation** and released under Creative Commons Attribution (CC BY 3.0 / 4.0). The provider shows the license under each synopsis. The files are hosted by the [Internet Archive](https://archive.org), and the Sintel subtitles by [durian.blender.org](https://durian.blender.org).

The adaptive streams are the public test streams of [Mux](https://test-streams.mux.dev) (Big Buck Bunny) and [Unified Streaming](https://demo.unified-streaming.com) (Tears of Steel).

You can change the content without recompiling:
- edit `catalog.json` and push;
- or, as a user, point the **Catalog URL** setting to your own file in the same format.
