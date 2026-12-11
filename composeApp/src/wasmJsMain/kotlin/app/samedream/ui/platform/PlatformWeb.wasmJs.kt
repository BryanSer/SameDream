package app.samedream.ui.platform

import kotlinx.browser.window

actual fun defaultServerBaseUrl(): String {
    val origin = window.location.origin
    return if (origin.startsWith("http://") || origin.startsWith("https://")) origin else AppBuildConfig.DEFAULT_SERVER_URL
}

actual fun buildInviteUrl(roomCode: String): String {
    val origin = defaultServerBaseUrl().trimEnd('/')
    return "$origin/#/join/$roomCode"
}

actual fun buildAgentInviteUrl(roomCode: String): String {
    val origin = defaultServerBaseUrl().trimEnd('/')
    return "$origin/agent/join/$roomCode"
}

actual fun buildAgentGuideUrl(): String {
    val origin = defaultServerBaseUrl().trimEnd('/')
    return "$origin/agent"
}

actual fun buildImportUrl(encodedPayload: String): String {
    val origin = defaultServerBaseUrl().trimEnd('/')
    return "$origin/#/import?d=$encodedPayload"
}

private fun jsCopyToClipboard(text: String): Unit = js(
    "(navigator.clipboard && navigator.clipboard.writeText ? navigator.clipboard.writeText(text).catch(function(){}) : undefined)"
)

actual fun copyTextToClipboard(text: String) {
    runCatching { jsCopyToClipboard(text) }
}

private fun jsOpenExternalUrl(url: String): Unit = js(
    "(window.open ? window.open(url, '_blank', 'noopener,noreferrer') : undefined)"
)

actual fun openExternalUrl(url: String) {
    runCatching { jsOpenExternalUrl(url) }
}

private fun jsSetLocalStorage(key: String, value: String): Unit = js(
    "(window.localStorage ? window.localStorage.setItem(key, value) : undefined)"
)

private fun jsGetLocalStorage(key: String): String? = js(
    "(window.localStorage ? window.localStorage.getItem(key) : null)"
)

actual fun saveLocalStorage(key: String, value: String) {
    runCatching { jsSetLocalStorage(key, value) }
}

actual fun loadLocalStorage(key: String): String? =
    runCatching { jsGetLocalStorage(key) }.getOrNull()
