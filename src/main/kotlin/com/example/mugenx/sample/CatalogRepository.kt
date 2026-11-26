package com.example.mugenx.sample

import com.rix.mugenx.core.providerapi.ProviderLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

/**
 * Loads catalog.json, showing the services MugenX hands a provider in attach():
 * - [http] is ProviderContext.httpClient, the app's OkHttpClient (shared connection pool, the
 *   user's DNS settings…). Use it instead of creating your own client.
 * - [cacheDir] is a folder under ProviderContext.cacheDir, private to this provider.
 * - [logger] writes to the app log (logcat on Android) under "Plugin:<provider id>".
 *
 * Order: memory (for [ttlMillis]) → network → last copy saved in [cacheDir] → copy bundled in the
 * jar. So the provider still works offline or when the online catalog is broken.
 */
internal class CatalogRepository(
    private val http: OkHttpClient,
    private val cacheDir: File,
    private val logger: ProviderLogger,
    private val catalogUrl: () -> String,
    private val ttlMillis: Long = 15 * 60 * 1000L,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()

    @Volatile
    private var cached: Catalog? = null
    private var loadedAt = 0L

    /** The catalog, downloaded at most once every [ttlMillis]. Never throws: falls back to older copies. */
    suspend fun get(): Catalog = mutex.withLock {
        cached?.takeIf { clock() - loadedAt < ttlMillis }?.let { return it }
        val fresh = load()
        cached = fresh
        loadedAt = clock()
        fresh
    }

    /**
     * Whatever is available right now without I/O on the network: for the non-suspending API calls
     * (searchFilters) that cannot wait for a download.
     */
    fun peek(): Catalog = cached ?: readDisk() ?: bundled

    /** Forget the copy in memory, e.g. after the catalog URL setting changed. */
    fun invalidate() {
        cached = null
    }

    // OkHttp is blocking: always call it on Dispatchers.IO, never on the caller's thread.
    private suspend fun load(): Catalog = withContext(Dispatchers.IO) {
        val url = catalogUrl()
        runCatching { download(url) }
            .onSuccess { text ->
                val catalog = runCatching { json.decodeFromString(Catalog.serializer(), text) }
                    .onFailure { logger.warn("Invalid catalog at $url", it) }
                    .getOrNull()
                if (catalog != null) {
                    runCatching { diskFile.apply { parentFile?.mkdirs() }.writeText(text) }
                    return@withContext catalog
                }
            }
            .onFailure { logger.warn("Catalog download failed ($url), using an offline copy", it) }
        readDisk() ?: bundled
    }

    private fun download(url: String): String {
        val request = Request.Builder().url(url).build()
        return http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            response.body.string()
        }
    }

    private val diskFile get() = File(cacheDir, "catalog.json")

    private fun readDisk(): Catalog? = runCatching {
        diskFile.takeIf { it.exists() }?.readText()?.let { json.decodeFromString(Catalog.serializer(), it) }
    }.getOrNull()

    /** catalog.json packed in the jar (build.gradle.kts, processResources). */
    private val bundled: Catalog by lazy {
        val text = CatalogRepository::class.java.getResourceAsStream(BUNDLED_PATH)?.bufferedReader()?.use { it.readText() }
        if (text == null) {
            logger.warn("Bundled catalog missing")
            Catalog()
        } else {
            json.decodeFromString(Catalog.serializer(), text)
        }
    }

    companion object {
        const val BUNDLED_PATH = "/sample/catalog.json"

        /** Unknown fields are ignored, so a newer catalog does not break older plugin versions. */
        val json = Json { ignoreUnknownKeys = true }
    }
}
