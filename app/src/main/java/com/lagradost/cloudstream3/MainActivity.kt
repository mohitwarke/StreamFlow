@file:Suppress("unused")

package com.lagradost.cloudstream3

import android.annotation.SuppressLint
import android.app.Activity

/** Stub so legacy extensions can resolve MainActivity references. */
open class MainActivity : Activity()

/** Stub for CommonActivity references in legacy extensions. */
@SuppressLint("StaticFieldLeak")
object CommonActivity {
    @JvmField
    var activity: Activity? = null

    @JvmStatic
    fun getActivity(): Activity? = activity

    @JvmStatic
    fun showToast(message: String, duration: Int? = null) {}

    @JvmStatic
    fun showToast(activity: Activity?, message: String, duration: Int? = null) {}
}
