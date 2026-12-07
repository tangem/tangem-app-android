package com.tangem.features.feed.components.v2.blocks.model

import com.arkivanov.essenty.lifecycle.Lifecycle
import com.arkivanov.essenty.lifecycle.doOnPause
import com.arkivanov.essenty.lifecycle.doOnResume
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** @property isBlockVisible the host creates hidden blocks too, so a hidden one must not load its clip */
internal data class BannerVideoConditions(
    val isBlockVisible: Boolean,
    val isScreenResumed: Boolean,
    val isOnScreen: Boolean,
    val isSheetOpened: Boolean,
    val isRowSettled: Boolean,
) {

    val isShown: Boolean
        get() = isBlockVisible && isScreenResumed && isSheetOpened && isRowSettled

    val isRunning: Boolean
        get() = isShown && isOnScreen
}

internal fun Lifecycle.bannerVideoConditions(
    isBlockVisible: Flow<Boolean>,
    isSheetOpened: Flow<Boolean>,
    isOnScreen: Flow<Boolean>,
    isRowSettled: Flow<Boolean>,
): Flow<BannerVideoConditions> {
    val isScreenResumed = MutableStateFlow(false)
    doOnResume { isScreenResumed.value = true }
    doOnPause { isScreenResumed.value = false }

    return combine(
        flow = isBlockVisible,
        flow2 = isScreenResumed,
        flow3 = isOnScreen,
        flow4 = isSheetOpened,
        flow5 = isRowSettled,
        transform = ::BannerVideoConditions,
    ).distinctUntilChanged()
}