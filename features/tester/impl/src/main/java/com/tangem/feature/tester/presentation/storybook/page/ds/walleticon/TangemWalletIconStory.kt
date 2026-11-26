@file:Suppress("MagicNumber")

package com.tangem.feature.tester.presentation.storybook.page.ds.walleticon

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.ds2.walleticon.TangemWalletIcon
import com.tangem.core.ui.res.TangemTheme
import com.tangem.feature.tester.presentation.storybook.entity.TangemWalletIconStory

private val cardColors = listOf(Color(0xFF1C5FBF), Color(0xFFD4A017), Color(0xFF7B2FBE))
private val ringColor = Color(0xFF2ECC71)

@Composable
internal fun TangemWalletIconStory(state: TangemWalletIconStory, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .statusBarsPadding()
            .fillMaxSize()
            .background(TangemTheme.colors3.bg.primary),
    ) {
        ComponentPreview(state = state)
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            ChipSelector(
                title = "Type",
                options = TangemWalletIconStory.Type.entries,
                selected = state.type,
                label = { it.name },
                onSelect = state.onTypeChange,
            )
            ChipSelector(
                title = "Size",
                options = TangemWalletIcon.Size.entries,
                selected = state.size,
                label = { it.name },
                onSelect = state.onSizeChange,
            )
            when (state.type) {
                TangemWalletIconStory.Type.Card -> {
                    ChipSelector(
                        title = "Cards",
                        options = listOf(1, 2, 3),
                        selected = state.cardsCount.coerceIn(1, 3),
                        label = { it.toString() },
                        onSelect = state.onCardsCountChange,
                    )
                    ToggleRow(label = "Fallback", checked = state.isFallback, onToggle = state.onFallbackToggle)
                    ToggleRow(label = "Custom colors", checked = state.isColored, onToggle = state.onColoredToggle)
                }
                TangemWalletIconStory.Type.Ring -> {
                    ChipSelector(
                        title = "Cards",
                        options = listOf(0, 1, 2),
                        selected = state.cardsCount.coerceIn(0, 2),
                        label = { it.toString() },
                        onSelect = state.onCardsCountChange,
                    )
                    ToggleRow(label = "Custom colors", checked = state.isColored, onToggle = state.onColoredToggle)
                }
                TangemWalletIconStory.Type.MobileWallet -> Unit
            }
        }
    }
}

@Composable
private fun ComponentPreview(state: TangemWalletIconStory) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .height(160.dp)
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(TangemTheme.colors3.bg.secondary),
    ) {
        TangemWalletIcon(state = state.toUiState(), size = state.size)
    }
}

private fun TangemWalletIconStory.toUiState(): TangemWalletIcon.UiState {
    fun color(index: Int): Color = if (isColored) cardColors[index] else Color.Unspecified

    return when (type) {
        TangemWalletIconStory.Type.Card -> {
            val count = cardsCount.coerceIn(1, 3)
            TangemWalletIcon.UiState.Card(
                color = color(0),
                secondCardColor = color(1).takeIf { count >= 2 },
                thirdCardColor = color(2).takeIf { count >= 3 },
                isFallback = isFallback,
            )
        }
        TangemWalletIconStory.Type.Ring -> {
            val count = cardsCount.coerceIn(0, 2)
            TangemWalletIcon.UiState.Ring(
                color = if (isColored) ringColor else Color.Unspecified,
                cardColor = color(0).takeIf { count >= 1 },
                secondCardColor = color(1).takeIf { count >= 2 },
            )
        }
        TangemWalletIconStory.Type.MobileWallet -> TangemWalletIcon.UiState.MobileWallet
    }
}

@Composable
private fun <T> ChipSelector(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Text(
            text = title,
            style = TangemTheme.typography.subtitle1,
            color = TangemTheme.colors3.text.primary,
        )
        val shape = RoundedCornerShape(50)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(TangemTheme.colors3.bg.primary)
                .border(width = 1.dp, color = TangemTheme.colors3.border.tertiary, shape = shape)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            options.forEach { option ->
                Chip(
                    label = label(option),
                    selected = option == selected,
                    onClick = { onSelect(option) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val chipShape = RoundedCornerShape(50)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(chipShape)
            .background(if (selected) TangemTheme.colors3.bg.secondary else TangemTheme.colors3.bg.primary)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
    ) {
        Text(
            text = label,
            style = TangemTheme.typography.caption2,
            color = if (selected) TangemTheme.colors3.text.primary else TangemTheme.colors3.text.secondary,
        )
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(TangemTheme.colors3.bg.secondary)
            .clickable(onClick = onToggle)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = TangemTheme.typography.body2,
            color = TangemTheme.colors3.text.primary,
        )
        Text(
            text = if (checked) "ON" else "OFF",
            style = TangemTheme.typography.caption2,
            color = if (checked) TangemTheme.colors3.text.accent.blue else TangemTheme.colors3.text.secondary,
        )
    }
}