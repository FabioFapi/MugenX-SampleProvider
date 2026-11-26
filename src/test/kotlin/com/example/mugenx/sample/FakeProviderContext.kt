package com.example.mugenx.sample

import com.rix.mugenx.core.providerapi.KeyValueStorage
import com.rix.mugenx.core.providerapi.ProviderContext
import com.rix.mugenx.core.providerapi.ProviderLogger
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.nio.file.Files
import java.util.concurrent.ConcurrentHashMap

/**
 * What MugenX passes to attach(), for running a provider on a plain JVM: in-memory storage (where
 * the app would save the settings), a temporary cache folder and a logger that prints.
 *
 * [http] defaults to a real client; tests pass one that answers without the network.
 */
class FakeProviderContext(
    http: OkHttpClient = OkHttpClient(),
    settings: Map<String, String> = emptyMap(),
) : ProviderContext {
    val logLines = mutableListOf<String>()

    override val storage = object : KeyValueStorage {
        private val map = ConcurrentHashMap(settings)
        override fun getString(key: String): String? = map[key]
        override fun putString(key: String, value: String?) {
            if (value == null) map.remove(key) else map[key] = value
        }
        override fun keys(): Set<String> = map.keys.toSet()
    }
    override val cacheDir = Files.createTempDirectory("sample-provider").toFile()
    override val httpClient = http
    override val logger = object : ProviderLogger {
        override fun debug(message: String) {
            logLines += "D $message"
        }
        override fun warn(message: String, error: Throwable?) {
            logLines += "W $message ${error?.message.orEmpty()}"
        }
    }
    override val appVersion = "test"

    companion object {
        /** A client that answers every request with [body] (or fails with [code]), never touching the network. */
        fun offlineClient(body: String = "", code: Int = 200, requests: MutableList<String>? = null): OkHttpClient =
            OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
                requests?.add(chain.request().url.toString())
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message(if (code == 200) "OK" else "Error")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            }).build()
    }
}
