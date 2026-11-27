package com.tangem.core.ui.ds2.walleticon

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.ds2.DsVersion
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign

@Composable
fun TangemWalletIcon(
    state: TangemWalletIcon.UiState,
    size: TangemWalletIcon.Size,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    TangemWalletIconContent(
        state = state,
        size = size,
        modifier = modifier,
        contentDescription = contentDescription,
    )
}

object TangemWalletIcon {

    val version = DsVersion(major = 1, minor = 0, patch = 0)

    enum class Size { X16, X20, X24 }

    @Immutable
    sealed interface UiState {

        data class Card(
            val color: Color = Color.Unspecified,
            val secondCardColor: Color? = null,
            val thirdCardColor: Color? = null,
            val isFallback: Boolean = false,
        ) : UiState

        data class Ring(
            val color: Color = Color.Unspecified,
            val cardColor: Color? = null,
            val secondCardColor: Color? = null,
        ) : UiState

        data object MobileWallet : UiState
    }
}

// region Preview

private val previewStates: List<TangemWalletIcon.UiState>
    get() = listOf(
        TangemWalletIcon.UiState.Card(),
        TangemWalletIcon.UiState.Card(secondCardColor = Color.Unspecified),
        TangemWalletIcon.UiState.Card(secondCardColor = Color.Unspecified, thirdCardColor = Color.Unspecified),
        TangemWalletIcon.UiState.Card(isFallback = true),
        TangemWalletIcon.UiState.Card(
            secondCardColor = Color.Unspecified,
            thirdCardColor = Color.Unspecified,
            isFallback = true,
        ),
        TangemWalletIcon.UiState.Card(
            color = Color(0xFF1C5FBF),
            secondCardColor = Color(0xFFD4A017),
            thirdCardColor = Color(0xFF7B2FBE),
        ),
        TangemWalletIcon.UiState.Ring(),
        TangemWalletIcon.UiState.Ring(cardColor = Color.Unspecified),
        TangemWalletIcon.UiState.Ring(cardColor = Color.Unspecified, secondCardColor = Color.Unspecified),
        TangemWalletIcon.UiState.MobileWallet,
    )

@Composable
@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
private fun TangemWalletIcon_Preview() {
    TangemThemePreviewRedesign {
        Column(
            modifier = Modifier
                .background(TangemTheme.colors3.bg.primary)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TangemWalletIcon.Size.entries.forEach { size ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    previewStates.forEach { state -> TangemWalletIcon(state = state, size = size) }
                }
            }
        }
    }
}

// endregion