package com.noir.lynx.feature.settings.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class FeedbackCategory(val wireValue: String, val forBug: Boolean, val forSuggestion: Boolean) {
    BATTERY("battery", forBug = true, forSuggestion = false),
    PERFORMANCE("performance", forBug = true, forSuggestion = true),
    HUD("hud", forBug = true, forSuggestion = false),
    THERMAL("thermal", forBug = true, forSuggestion = false),
    FEATURE("feature", forBug = false, forSuggestion = true),
    UI("ui", forBug = false, forSuggestion = true),
    OTHER("other", forBug = true, forSuggestion = true);

    companion object {
        fun forKind(kind: FeedbackKind): List<FeedbackCategory> =
            entries.filter { if (kind == FeedbackKind.BUG) it.forBug else it.forSuggestion }
    }
}

class FeedbackModeDraft(
    defaultIncludeSysInfo: Boolean,
    defaultAttachFullZip: Boolean
) {
    var title by mutableStateOf("")
    var description by mutableStateOf("")
    var contact by mutableStateOf("")
    var category by mutableStateOf<FeedbackCategory?>(null)
    var includeSysInfo by mutableStateOf(defaultIncludeSysInfo)
    var attachFullZip by mutableStateOf(defaultAttachFullZip)
    var lastZipDisplayPath by mutableStateOf<String?>(null)
    var lastZipFileName by mutableStateOf<String?>(null)

    fun clearAfterSubmit() {
        title = ""
        description = ""
        contact = ""
        category = null
        lastZipDisplayPath = null
        lastZipFileName = null
    }
}

/**
 * Process-lifetime in-memory draft store keeping Bug Report and Suggestion drafts
 * completely isolated with smart per-mode defaults:
 * - Bug Report: device summary ON, full diagnostic ZIP ON.
 * - Suggestion: device summary OFF, full diagnostic ZIP OFF (instant submit).
 */
object FeedbackDraftStore {
    var kind by mutableStateOf(FeedbackKind.BUG)
    val bugDraft = FeedbackModeDraft(defaultIncludeSysInfo = true, defaultAttachFullZip = true)
    val suggestionDraft = FeedbackModeDraft(defaultIncludeSysInfo = false, defaultAttachFullZip = false)

    fun draftFor(targetKind: FeedbackKind): FeedbackModeDraft =
        if (targetKind == FeedbackKind.BUG) bugDraft else suggestionDraft

    val activeDraft: FeedbackModeDraft
        get() = draftFor(kind)

    fun clearAfterSubmit(targetKind: FeedbackKind = kind) {
        draftFor(targetKind).clearAfterSubmit()
    }
}
