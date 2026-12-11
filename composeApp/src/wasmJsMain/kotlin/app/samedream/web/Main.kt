package app.samedream.web

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import app.samedream.ui.screens.SameDreamApp
import kotlinx.browser.document
import kotlinx.browser.window

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    document.getElementById("loading")?.let { el ->
        el.parentNode?.removeChild(el)
    }
    val initialHash = window.location.hash
    val initialJoinCode = Regex("""#/join/([A-Za-z0-9]{4,8})""").find(initialHash)?.groupValues?.get(1)?.uppercase()
    val initialImportData = Regex("""#/import\?d=([A-Za-z0-9_\-=+/]+)""").find(initialHash)?.groupValues?.get(1)
    val initialCommunityCode = Regex("""#/level/([A-Za-z0-9\-]{4,12})""").find(initialHash)?.groupValues?.get(1)?.uppercase()
    ComposeViewport(document.body!!) {
        SameDreamApp(
            initialJoinRoomCode = initialJoinCode,
            initialImportPayload = initialImportData,
            initialCommunityLevelCode = initialCommunityCode,
        )
    }
}
