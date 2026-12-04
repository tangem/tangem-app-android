package com.tangem.features.feed.components.v2.blocks.model

import com.arkivanov.essenty.lifecycle.Lifecycle
import com.arkivanov.essenty.lifecycle.doOnPause
import com.arkivanov.essenty.lifecycle.doOnResume
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

internal data class BannerVideoConditions(
    val isScreenResumed: Boolean,
    val isOnScreen: Boolean,
    val isSheetOpened: Boolean,
    val isRowSettled: Boolean,
) {

    val isShown: Boolean
        get() = isScreenResumed && isSheetOpened && isRowSettled

    val isRunning: Boolean
        get() = isShown && isOnScreen
}

internal fun Lifecycle.bannerVideoConditions(
    isSheetOpened: Flow<Boolean>,
    isOnScreen: Flow<Boolean>,
    isRowSettled: Flow<Boolean>,
): Flow<BannerVideoConditions> {
    val isScreenResumed = MutableStateFlow(false)
    doOnResume { isScreenResumed.value = true }
    doOnPause { isScreenResumed.value = false }

    return combine(
        flow = isScreenResumed,
        flow2 = isOnScreen,
        flow3 = isSheetOpened,
        flow4 = isRowSettled,
        transform = ::BannerVideoConditions,
    ).distinctUntilChanged()
}