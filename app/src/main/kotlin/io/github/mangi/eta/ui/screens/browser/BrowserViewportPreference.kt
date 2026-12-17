package io.github.mangi.eta.ui.screens.browser

import android.content.Context
import io.github.mangi.eta.agent.browser.BrowserViewportMode

/** 记住用户上次选择的手机版/电脑版，退出重进或新建标签沿用。 */
internal object BrowserViewportPreference {
    private const val FILE = "eta_browser_prefs"
    private const val KEY = "viewport_mode"

    fun load(context: Context): BrowserViewportMode? {
        val raw = context.applicationContext
            .getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getString(KEY, null)
        return BrowserViewportMode.fromWire(raw)
    }

    fun save(context: Context, mode: BrowserViewportMode) {
        context.applicationContext
            .getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, mode.wireName)
            .apply()
    }
}
