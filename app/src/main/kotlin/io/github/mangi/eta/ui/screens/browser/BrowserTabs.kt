package io.github.mangi.eta.ui.screens.browser

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.mangi.eta.agent.browser.BrowserSessionRegistry

/** 浏览器多标签：每个标签对应一个独立 session key 的 AgentBrowserSession。 */
internal object BrowserTabStore {
    private val tabKeys = mutableStateListOf<String>()
    private var counter = 0

    var activeKey by mutableStateOf<String?>(null)
        private set

    fun keys(): List<String> = tabKeys.toList()

    fun open(sessionKey: String) {
        if (sessionKey.isBlank()) return
        if (sessionKey !in tabKeys) tabKeys.add(sessionKey)
        activeKey = sessionKey
    }

    fun newTab(): String {
        counter += 1
        val key = "browser:tab:" + System.currentTimeMillis().toString(36) + "-" + counter
        tabKeys.add(key)
        activeKey = key
        return key
    }

    fun select(key: String) {
        if (key in tabKeys) activeKey = key
    }

    fun close(key: String) {
        val index = tabKeys.indexOf(key)
        if (index < 0) return
        tabKeys.removeAt(index)
        if (key.startsWith("browser:tab:")) BrowserSessionRegistry.requestRemove(key)
        if (activeKey == key) {
            activeKey = tabKeys.getOrNull(index) ?: tabKeys.getOrNull(index - 1) ?: newTab()
        }
    }
}
