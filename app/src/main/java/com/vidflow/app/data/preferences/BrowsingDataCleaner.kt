package com.vidflow.app.data.preferences

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates in-memory WebView/tab cleanup in [com.vidflow.app.ui.browser.BrowserViewModel]
 * when browsing data is cleared from Settings.
 */
@Singleton
class BrowsingDataCleaner @Inject constructor() {

    private val _clearEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val clearEvents: SharedFlow<Unit> = _clearEvents.asSharedFlow()

    fun notifyCleared() {
        _clearEvents.tryEmit(Unit)
    }
}
