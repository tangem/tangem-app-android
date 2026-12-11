package com.tangem.common.ui.addtoken

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import com.tangem.common.ui.account.AccountIconPreviewData
import com.tangem.common.ui.account.PortfolioSelectUM
import com.tangem.common.ui.account.toUM
import com.tangem.core.ui.R
import com.tangem.core.ui.components.currency.icon.CurrencyIconState
import com.tangem.core.ui.components.token.state.TokenItemState
import com.tangem.core.ui.components.token.state.TokenItemState.FiatAmountState
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.res.TangemColorPalette
import com.tangem.domain.models.account.AccountName
import java.util.UUID
import com.tangem.core.res.R as CoreResR

internal class AddTokenPreviewProvider : PreviewParameterProvider<AddTokenUM> {
    private val tokenState
        get() = TokenItemState.Content(
            id = UUID.randomUUID().toString(),
            iconState = CurrencyIconState.TokenIcon(
                url = null,
                topBadgeIconResId = R.drawable.img_eth_22,
                fallbackTint = TangemColorPalette.Black,
                fallbackBackground = TangemColorPalette.Meadow,
                isGrayscale = false,
                shouldShowCustomBadge = false,
            ),
            titleState = TokenItemState.TitleState.Content(
                text = stringReference(value = "Tether"),
            ),
            fiatAmountState = FiatAmountState.Content(text = ""),
            subtitle2State = TokenItemState.Subtitle2State.TextContent(text = ""),
            subtitleState = TokenItemState.SubtitleState.TextContent(value = stringReference("USDT")),
            onItemClick = {},
            onItemLongClick = {},
        )

    val networkUM
        get() = AddTokenUM.Network(
            icon = R.drawable.img_eth_22,
            name = stringReference("Ethereum"),
            isEditable = true,
            onClick = {},
        )

    val button
        get() = AddTokenUM.Button(
            isEnabled = false,
            shouldShowProgress = false,
            isTangemIconVisible = false,
            text = resourceReference(CoreResR.string.common_add),
            onConfirmClick = { },
        )

    val account
        get() = PortfolioSelectUM(
            icon = AccountIconPreviewData.randomAccountIcon(),
            name = AccountName.DefaultMain.toUM().value,
            isAccountMode = true,
            isMultiChoice = true,
            onClick = {},
        )
    val wallet
        get() = PortfolioSelectUM(
            icon = null,
            name = stringReference("Wallet Name"),
            isMultiChoice = false,
            isAccountMode = false,
            onClick = {},
        )

    override val values: Sequence<AddTokenUM>
        get() = sequenceOf(
            AddTokenUM(
                tokenToAdd = tokenState,
                network = networkUM,
                portfolio = account,
                button = button,
            ),
            AddTokenUM(
                tokenToAdd = tokenState,
                network = networkUM,
                portfolio = wallet,
                button = button,
            ),
            AddTokenUM(
                tokenToAdd = tokenState,
                network = networkUM.copy(isEditable = false),
                portfolio = wallet.copy(isMultiChoice = false),
                button = button.copy(
                    isEnabled = true,
                    isTangemIconVisible = true,
                ),
            ),
        )
}