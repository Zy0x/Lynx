package com.noir.lynx.feature.settings.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Process-lifetime in-memory draft store for the Bug Report & Feedback sheet.
 * Preserves user input across sheet dismissal, tab switching, and theme/locale recreation
 * until the report is successfully submitted or the app process is closed.
 */
object FeedbackDraftStore {
    var kind by mutableStateOf(FeedbackKind.BUG)
    var title by mutableStateOf("")
    var description by mutableStateOf("")
    var contact by mutableStateOf("")
    var includeSysInfo by mutableStateOf(true)
    var attachFullZip by mutableStateOf(true)
    var lastZipDisplayPath by mutableStateOf<String?>(null)
    var lastZipFileName by mutableStateOf<String?>(null)

    fun clearAfterSubmit() {
        title = ""
        description = ""
        contact = ""
        lastZipDisplayPath = null
        lastZipFileName = null
    }
}
