package com.habitspen.core.ui.download

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf

/** What the tabs say about the sync (T-19): the first download, and a server that wants a newer app. */
@Immutable
public data class SyncNews(
    /** Rows brought so far while the account arrives for the first time; null when it isn't. */
    val arrivingRows: Int? = null,
    /** This version is too old for the server. */
    val updateRequired: Boolean = false,
)

/** Set once around the tabs by the app; anywhere else nothing is arriving. */
public val LocalSyncNews: ProvidableCompositionLocal<SyncNews> = compositionLocalOf { SyncNews() }
