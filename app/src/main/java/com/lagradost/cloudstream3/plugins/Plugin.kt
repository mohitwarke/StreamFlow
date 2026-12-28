@file:Suppress("unused")

package com.lagradost.cloudstream3.plugins

import android.app.Activity
import android.content.Context
import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.utils.ExtractorApi
import com.lagradost.cloudstream3.utils.extractorApis

/**
 * Compatibility base class for legacy CloudStream extensions compiled against
 * `com.lagradost.cloudstream3.plugins.Plugin`. Modern extensions use [BasePlugin].
 */
open class Plugin {
    private val _registeredMainAPIs = mutableListOf<MainAPI>()
    private val _registeredExtractorAPIs = mutableListOf<ExtractorApi>()

    val registeredMainAPIs: List<MainAPI> get() = _registeredMainAPIs
    val registeredExtractorAPIs: List<ExtractorApi> get() = _registeredExtractorAPIs

    var openSettings: ((Context) -> Unit)? = null
    var filename: String? = null

    open fun load() {}

    @Suppress("UNUSED_PARAMETER")
    open fun load(activity: Activity?) {
        load()
    }

    open fun load(context: Context) {
        load(context as? Activity)
    }

    fun registerMainAPI(element: MainAPI) {
        _registeredMainAPIs.add(element)
        element.sourcePlugin = filename
        runCatching { APIHolder.addPluginMapping(element) }
    }

    fun registerExtractorAPI(element: ExtractorApi) {
        _registeredExtractorAPIs.add(element)
        element.sourcePlugin = filename
        runCatching { extractorApis.add(element) }
    }
}
