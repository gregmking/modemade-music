package com.gregmking.modemade.music.presentation

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

/** The expensive full stats flow must be collected only by stats/recap routes. */
internal fun <T> Flow<T>.routeStatsState(scope: CoroutineScope, initial: T) =
    stateIn(scope, SharingStarted.WhileSubscribed(), initial)
