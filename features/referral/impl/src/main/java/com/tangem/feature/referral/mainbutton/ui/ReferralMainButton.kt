package com.tangem.feature.referral.mainbutton.ui

import android.content.res.Configuration
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.haptic.TangemHapticEffect
import com.tangem.core.ui.res.LocalHapticManager
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_gift_24
import com.tangem.feature.referral.mainbutton.model.ReferralMainButtonUM
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private val MIN_DELAY_SINCE_APPEARANCE = 3.seconds
private val EXPANDED_DURATION = 3.seconds
private const val RESIZE_DURATION_MILLIS = 300

@Composable
internal fun ReferralMainButton(
    state: ReferralMainButtonUM.Shown,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val appearedAt = remember { TimeSource.Monotonic.markNow() }
    var expandedText by remember { mutableStateOf<TextReference?>(null) }
    var isExpanded by remember { mutableStateOf(false) }
    val currentOnExpandedChange by rememberUpdatedState(onExpandedChange)

    LaunchedEffect(state.animationText) {
        val text = state.animationText ?: return@LaunchedEffect
        delay(MIN_DELAY_SINCE_APPEARANCE - appearedAt.elapsedNow())
        expandedText = text
        isExpanded = true
        state.onAnimationStarted()
    }

    LaunchedEffect(expandedText) {
        if (expandedText == null) {
            delay(RESIZE_DURATION_MILLIS.milliseconds)
            isExpanded = false
        } else {
            delay(EXPANDED_DURATION)
            expandedText = null
        }
    }

    LaunchedEffect(isExpanded) { currentOnExpandedChange(isExpanded) }
    DisposableEffect(Unit) { onDispose { currentOnExpandedChange(false) } }

    val hapticManager = LocalHapticManager.current
    TangemButton(
        modifier = modifier.animateContentSize(animationSpec = tween(RESIZE_DURATION_MILLIS)),
        variant = TangemButton.Variant.Material,
        size = TangemButton.Size.X11,
        iconStart = if (expandedText == null) TangemIconUM.Icon(imageVector = Icons.ic_gift_24) else null,
        text = expandedText,
        contentDescription = stringResourceSafe(R.string.details_referral_title),
        onClick = {
            hapticManager.perform(TangemHapticEffect.View.ContextClick)
            state.onClick()
        },
    )
}

@Composable
@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
private fun ReferralMainButton_Preview() {
    TangemThemePreviewRedesign {
        ReferralMainButton(
            state = ReferralMainButtonUM.Shown(
                animationText = stringReference("Get $10"),
                onClick = {},
                onAnimationStarted = {},
            ),
            onExpandedChange = {},
        )
    }
}