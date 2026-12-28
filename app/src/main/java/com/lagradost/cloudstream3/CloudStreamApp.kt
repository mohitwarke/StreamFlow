@file:Suppress("unused")

package com.lagradost.cloudstream3

import android.content.Context
import java.lang.ref.WeakReference

/** Minimal compatibility stub for extensions that reference CloudStreamApp. */
open class CloudStreamApp {
    companion object {
        @JvmStatic
        var cfUserAgent: String = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"

        private var contextRef: WeakReference<Context>? = null

        @JvmStatic
        var context: Context?
            get() = contextRef?.get()
            set(value) {
                contextRef = if (value != null) WeakReference(value) else null
            }

        @JvmStatic
        fun removeKeys(folder: String): Int? = null

        @JvmStatic
        fun <T> setKey(path: String, value: T) {}

        @JvmStatic
        fun <T> setKey(folder: String, path: String, value: T) {}

        @JvmStatic
        fun <T> getKey(path: String, defVal: T?): T? = defVal

        @JvmStatic
        fun <T> getKey(path: String): T? = null

        @JvmStatic
        fun <T> getKey(folder: String, path: String): T? = null

        @JvmStatic
        fun <T> getKey(folder: String, path: String, defVal: T?): T? = defVal

        @JvmStatic
        fun getKeys(folder: String): List<String>? = null

        @JvmStatic
        fun removeKey(folder: String, path: String) {}

        @JvmStatic
        fun removeKey(path: String) {}

        @JvmStatic
        fun openBrowser(url: String, fallbackWebView: Boolean = false) {}
    }
}
