package io.github.mangi.eta.ui.screens.browser

import android.net.Uri
import android.util.Patterns

private val AddressScheme = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://")

/** 地址栏输入才参与搜索判断，Agent 的导航工具仍按原始 URL 执行。 */
internal fun resolveBrowserAddress(
    input: String,
    engine: BrowserSearchEngine = BrowserSearchEngineStore.defaultEngine,
): String? {
    val value = input.trim().takeIf { it.isNotEmpty() } ?: return null
    if (AddressScheme.containsMatchIn(value)) return value

    val address = Uri.parse("https://$value")
    val authority = address.encodedAuthority.orEmpty()
    if (value.none(Char::isWhitespace) &&
        (Patterns.WEB_URL.matcher(authority).matches() || address.host.equals("localhost", ignoreCase = true))
    ) {
        return address.toString()
    }
    return BrowserSearchEngineStore.searchUrl(engine, value)
}

/** 地址栏输入是否属于「搜索词」（不是 URL/域名）；搜索走新标签打开时用它判断。 */
internal fun isSearchQuery(input: String): Boolean {
    val value = input.trim()
    if (value.isEmpty()) return false
    if (AddressScheme.containsMatchIn(value)) return false
    val address = Uri.parse("https://$value")
    val authority = address.encodedAuthority.orEmpty()
    return !(value.none(Char::isWhitespace) &&
        (Patterns.WEB_URL.matcher(authority).matches() || address.host.equals("localhost", ignoreCase = true)))
}
