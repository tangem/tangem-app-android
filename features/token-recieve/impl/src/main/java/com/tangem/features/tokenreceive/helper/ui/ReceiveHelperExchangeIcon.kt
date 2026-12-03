package com.tangem.features.tokenreceive.helper.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.ds2.image.TangemIcon
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_dots_horizontal_20
import com.tangem.features.tokenreceive.helper.ui.state.ReceiveHelperExchangeIconUM
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.delay

@Composable
internal fun ReceiveHelperExchangeIcon(icon: ReceiveHelperExchangeIconUM, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(TangemTheme.colors3.bg.transparent.primary),
        contentAlignment = Alignment.Center,
    ) {
        when (icon) {
            is ReceiveHelperExchangeIconUM.Logo -> Image(
                imageVector = icon.imageVector,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
            )
            ReceiveHelperExchangeIconUM.More -> TangemIcon(
                TangemIconUM.Icon(
                    imageVector = Icons.ic_dots_horizontal_20,
                    tintReference = { TangemTheme.colors3.icon.secondary },
                ),
            )
        }
    }
}

@Composable
internal fun CyclingReceiveHelperExchangeIcon(
    icons: ImmutableList<ReceiveHelperExchangeIconUM>,
    modifier: Modifier = Modifier,
) {
    var index by remember(icons) { mutableIntStateOf(0) }
    LaunchedEffect(icons) {
        if (icons.size < 2) return@LaunchedEffect
        while (true) {
            delay(timeMillis = 2_000)
            index = (index + 1) % icons.size
        }
    }

    AnimatedContent(
        targetState = index,
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape),
        transitionSpec = {
            val enter = scaleIn(animationSpec = tween(durationMillis = 550), initialScale = 0.85f) +
                fadeIn(animationSpec = tween(durationMillis = 550))
            val exit = scaleOut(animationSpec = tween(durationMillis = 550), targetScale = 1.1f) +
                fadeOut(animationSpec = tween(durationMillis = 550))
            enter togetherWith exit
        },
        contentAlignment = Alignment.Center,
        label = "exchangeIcon",
    ) { iconIndex ->
        val blur by transition.animateDp(label = "exchangeIconBlur") { state ->
            if (state == EnterExitState.Visible) 0.dp else 8.dp
        }
        icons.getOrNull(iconIndex)?.let { icon ->
            ReceiveHelperExchangeIcon(icon = icon, modifier = Modifier.blur(radius = blur))
        }
    }
}