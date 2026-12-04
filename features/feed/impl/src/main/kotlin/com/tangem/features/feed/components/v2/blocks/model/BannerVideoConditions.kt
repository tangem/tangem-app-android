package com.tangem.features.feed.components.v2.blocks.model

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