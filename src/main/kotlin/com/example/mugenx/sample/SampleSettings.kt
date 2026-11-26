package com.example.mugenx.sample

import com.rix.mugenx.core.providerapi.FilterOption
import com.rix.mugenx.core.providerapi.KeyValueStorage
import com.rix.mugenx.core.providerapi.ProviderSetting

/**
 * The provider's settings, shown by MugenX under Settings → Providers → (settings icon).
 *
 * The app saves each value in ProviderContext.storage under the setting's key: toggles as
 * "true"/"false", choices as the option id, text as typed. Until the user changes a setting the
 * key is absent, so every read here falls back to the setting's default.
 */
internal class SampleSettings(private val storage: KeyValueStorage) {

    /** The catalog to load: the user's own URL, or the one published with this plugin. */
    val catalogUrl: String
        get() = storage.getString(KEY_CATALOG_URL)?.trim()?.takeIf { it.startsWith("http") } ?: BuildInfo.CATALOG_URL

    val preferDataSaver: Boolean
        get() = (storage.getString(KEY_QUALITY) ?: QUALITY_BEST) == QUALITY_SAVER

    val offerHls: Boolean
        get() = storage.getString(KEY_HLS)?.toBooleanStrictOrNull() ?: true

    val licenseBadge: Boolean
        get() = storage.getString(KEY_LICENSE_BADGE)?.toBooleanStrictOrNull() ?: false

    companion object {
        const val KEY_CATALOG_URL = "catalog_url"
        const val KEY_QUALITY = "quality"
        const val KEY_HLS = "hls"
        const val KEY_LICENSE_BADGE = "license_badge"

        const val QUALITY_BEST = "best"
        const val QUALITY_SAVER = "saver"

        /** What ContentProvider.settings() returns. Keep the defaults in line with the getters above. */
        val definitions: List<ProviderSetting> = listOf(
            ProviderSetting.Choice(
                key = KEY_QUALITY,
                title = "Preferred quality",
                options = listOf(
                    FilterOption(QUALITY_BEST, "Highest first"),
                    FilterOption(QUALITY_SAVER, "Data saver first"),
                ),
                default = QUALITY_BEST,
                summary = "Order of the sources in the player",
            ),
            ProviderSetting.Toggle(
                key = KEY_HLS,
                title = "Adaptive streams (HLS)",
                summary = "Also offer the HLS test streams",
                default = true,
            ),
            ProviderSetting.Toggle(
                key = KEY_LICENSE_BADGE,
                title = "License badge on posters",
                default = false,
            ),
            ProviderSetting.Text(
                key = KEY_CATALOG_URL,
                title = "Catalog URL",
                summary = "Your own catalog.json (same format). Empty: the default catalog",
            ),
        )
    }
}
