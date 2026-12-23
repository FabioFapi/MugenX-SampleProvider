package com.example.mugenx.sample

import com.rix.mugenx.core.model.SearchQuery
import com.rix.mugenx.core.providerapi.ContentProvider
import com.rix.mugenx.core.providerapi.PROVIDER_API_VERSION
import java.io.File
import java.net.URL
import java.net.URLClassLoader
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Loads build/dist/SampleProvider-jvm.jar the way MugenX desktop does (DesktopPluginLoader): a
 * URLClassLoader whose parent is the app. Here the "app" only lets through the packages MugenX
 * really supplies to plugins, so a plugin that relies on a library it does not ship fails in this
 * test with NoClassDefFoundError instead of failing on the user's device.
 *
 * (Android loads SampleProvider.jar with a DexClassLoader in the same way.)
 */
class PluginJarTest {

    /** The app as plugins see it: the provider API and the libraries listed in build.gradle.kts as compileOnly. */
    private class AppClassLoader(private val app: ClassLoader) : ClassLoader(getPlatformClassLoader()) {
        override fun loadClass(name: String, resolve: Boolean): Class<*> =
            if (APP_PACKAGES.any(name::startsWith)) app.loadClass(name) else super.loadClass(name, resolve)

        // Resources come only from the plugin jar (and the JDK), never from this test's classpath.
        override fun getResource(name: String): URL? = getPlatformClassLoader().getResource(name)

        companion object {
            val APP_PACKAGES = listOf(
                "com.rix.mugenx.core.",
                "kotlin.",
                "kotlinx.coroutines.",
                "kotlinx.serialization.",
                "okhttp3.",
                "okio.",
            )
        }
    }

    @Test
    fun `the published jar loads and works with only what the app supplies`() = runBlocking<Unit> {
        val jar = File(System.getProperty("plugin.jar"))
        assertTrue(jar.exists(), "$jar not built")
        URLClassLoader(arrayOf(jar.toURI().toURL()), AppClassLoader(PluginJarTest::class.java.classLoader)).use { plugin ->
            // Like PluginLoader: entryClass from the manifest, no-argument constructor, cast, version check, attach.
            val provider = plugin.loadClass(System.getProperty("plugin.entryClass"))
                .getDeclaredConstructor().newInstance() as ContentProvider
            assertTrue(provider.javaClass !== SampleProvider::class.java, "must come from the jar, not the test classpath")
            assertEquals(PROVIDER_API_VERSION, provider.metadata.apiVersion)

            provider.attach(FakeProviderContext(FakeProviderContext.offlineClient(code = 503)))
            // Offline, so this also reads the catalog bundled in the jar.
            assertTrue(provider.search(SearchQuery("caminandes")).items.isNotEmpty())
            assertTrue(provider.homeSections().isNotEmpty())
            assertTrue(provider.catalog()!!.nodes.isNotEmpty())
        }
    }
}
