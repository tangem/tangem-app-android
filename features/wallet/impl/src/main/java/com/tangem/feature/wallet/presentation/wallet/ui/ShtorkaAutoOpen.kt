package com.tangem.feature.wallet.presentation.wallet.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import com.tangem.core.ui.ds2.modal.LocalTangemModalHost
import com.tangem.core.ui.ds2.shtorka.TangemShtorka
import com.tangem.core.ui.ds2.shtorka.TangemShtorkaState
import com.tangem.feature.wallet.presentation.wallet.domain.ShtorkaAutoOpenController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collectLatest

internal enum class ShtorkaUserSettle { None, Raised, Expanded }

internal fun shtorkaUserSettle(
    settle: TangemShtorka.Settle,
    collapsedDetent: TangemShtorka.Detent,
    autoOpenDetent: TangemShtorka.Detent,
): ShtorkaUserSettle = when {
    !settle.isByGesture -> ShtorkaUserSettle.None
    settle.detent == TangemShtorka.Detent.Full && settle.fromDetent != TangemShtorka.Detent.Full ->
        ShtorkaUserSettle.Expanded
    settle.detent == autoOpenDetent && settle.fromDetent == collapsedDetent -> ShtorkaUserSettle.Raised
    else -> ShtorkaUserSettle.None
}

@Composable
internal fun ShtorkaAutoOpenEffects(
    shtorkaState: TangemShtorkaState,
    collapsedDetent: TangemShtorka.Detent,
    autoOpenDetent: TangemShtorka.Detent,
    controller: ShtorkaAutoOpenController?,
) {
    if (controller == null) return

    var isRising by remember { mutableStateOf(false) }
    val modalHost = LocalTangemModalHost.current
    val windowInfo = LocalWindowInfo.current

    LaunchedEffect(modalHost, windowInfo, controller) {
        // DS modals are drawn in this window; dialogs, loaders and system sheets (NFC scan...) open windows of their
        // own and take the focus from it
        snapshotFlow { modalHost?.hasVisibleModal == true || !windowInfo.isWindowFocused }
            .collect(controller::onScreenCoveredChange)
    }

    LaunchedEffect(shtorkaState, controller) {
        try {
            snapshotFlow {
                val isCollapsed = shtorkaState.targetDetent == collapsedDetent
                isRising || isCollapsed && autoOpenDetent !in shtorkaState.skippedDetents
            }.collect(controller::onShtorkaReadyChange)
        } finally {
            controller.onShtorkaReadyChange(false)
        }
    }

    LaunchedEffect(shtorkaState, controller) {
        shtorkaState.settles.collect { settle ->
            when (shtorkaUserSettle(settle, collapsedDetent, autoOpenDetent)) {
                ShtorkaUserSettle.None -> Unit
                ShtorkaUserSettle.Raised -> controller.onShtorkaUserRaised()
                ShtorkaUserSettle.Expanded -> controller.onShtorkaUsed()
            }
        }
    }

    LaunchedEffect(shtorkaState, controller) {
        controller.isShtorkaAutoOpenRequested.collectLatest { isRequested ->
            if (!isRequested) return@collectLatest

            isRising = true
            try {
                shtorkaState.animateTo(autoOpenDetent).join()
                // Reached or taken over by the user midway: either way the user has seen it
                controller.onShtorkaAutoOpened()
            } catch (e: CancellationException) {
                // A modal or leaving the screen withdrew the request: the rise is retried once the screen is free
                if (shtorkaState.targetDetent == autoOpenDetent) shtorkaState.animateTo(collapsedDetent)
                throw e
            } finally {
                isRising = false
            }
        }
    }
}

internal fun Modifier.reportTouches(controller: ShtorkaAutoOpenController?): Modifier {
    if (controller == null) return this
    return pointerInput(controller) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
            controller.onScreenTouchChange(true)
            try {
                do {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                } while (event.changes.any { it.pressed })
            } finally {
                controller.onScreenTouchChange(false)
            }
        }
    }
}