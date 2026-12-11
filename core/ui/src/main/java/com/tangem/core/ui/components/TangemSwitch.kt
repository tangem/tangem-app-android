package com.tangem.core.ui.components

import androidx.compose.animation.animateColor
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.test.SwitchTestTags

@Deprecated(
    message = "Use the design-system v2 TangemSwitch. It has a fixed size, so `size` has no counterpart.",
    replaceWith = ReplaceWith(
        "TangemSwitch(checked = checked, onCheckedChange = onCheckedChange, modifier = modifier, " +
            "isEnabled = enabled, interactionSource = interactionSource)",
        "com.tangem.core.ui.ds2.toggle.TangemSwitch",
    ),
)
@Suppress("MagicNumber")
@Composable
fun TangemSwitch(
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    size: Dp = 48.dp,
    checked: Boolean = false,
    enabled: Boolean = true,
) {
    val checkedColor = TangemTheme.colors3.bg.status.info
    val uncheckedColor = TangemTheme.colors3.bg.special.switch

    val transition = updateTransition(checked, label = "SwitchState")
    val color by transition.animateColor(
        transitionSpec = {
            tween(durationMillis = 200, easing = FastOutLinearInEasing)
        },
        label = "",
    ) { isChecked ->
        (if (isChecked) checkedColor else uncheckedColor)
            .copy(alpha = if (enabled) 1f else .4f)
    }

    Box(
        modifier = modifier
            .toggleable(
                value = checked,
                interactionSource = interactionSource,
                indication = ripple(
                    bounded = false,
                    color = Color.Transparent,
                ),
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .testTag(SwitchTestTags.SWITCH),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .width(size)
                .height(size / 2)
                .indication(interactionSource, null)
                .background(color = color, shape = RoundedCornerShape(100)),
            contentAlignment = Alignment.CenterStart,
        ) {
            val roundCardSize = this.maxWidth / 2
            val xOffset by transition.animateDp(
                transitionSpec = {
                    tween(durationMillis = 150, easing = LinearOutSlowInEasing)
                },
                label = "xOffset",
            ) { enabled ->
                if (enabled) this.maxWidth - roundCardSize else 0.dp
            }

            Box(
                modifier = Modifier
                    .size(this.maxWidth / 2)
                    .offset(x = xOffset, y = 0.dp)
                    .padding(3.dp)
                    .background(color = TangemTheme.colors3.icon.staticDark.primary, shape = RoundedCornerShape(100)),
            )
        }
    }
}