package com.wfsproject.wetubestream.core

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Account-sync feedback for like / subscribe. The native layer reports a refused write as
 * `sync:<code>` (the change is already rolled back); a write made while signed out is "local only".
 * The UI collects [events] (translation keys) and shows them as a snackbar.
 */
object SyncFeedback {
    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events.asSharedFlow()

    @Volatile
    private var localOnlyShown = false

    fun isSyncFailure(e: Throwable?): Boolean = e?.message?.startsWith("sync:") == true

    fun report(error: Throwable?, localOnly: Boolean) {
        when {
            isSyncFailure(error) -> _events.tryEmit("mobile.sync_failed")
            error == null && localOnly && !localOnlyShown -> {
                localOnlyShown = true
                _events.tryEmit("mobile.sync_local_only")
            }
        }
    }

    /** Translation key for a failed comment post / reply (`sync:<code>` messages). */
    fun commentErrorKey(e: Throwable?): String = when (e?.message?.removePrefix("sync:")) {
        "needs_browser_session" -> "mobile.comment_needs_browser"
        "not_signed_in" -> "mobile.comment_sign_in"
        "too_long" -> "mobile.comment_too_long"
        else -> "mobile.comment_failed"
    }
}
