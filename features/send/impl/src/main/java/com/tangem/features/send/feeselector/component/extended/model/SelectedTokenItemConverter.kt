package com.tangem.features.send.feeselector.component.extended.model

import com.tangem.common.ui.tokens.TokenItemStateConverter
import com.tangem.core.ui.R
import com.tangem.core.ui.components.icons.IconTint
import com.tangem.core.ui.components.token.state.TokenItemState
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.fiat
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.utils.Provider
import com.tangem.utils.converter.Converter
import com.tangem.core.res.R as CoreResR

internal class SelectedTokenItemConverter(
    private val appCurrencyProvider: Provider<AppCurrency>,
    private val onTokenClick: () -> Unit,
    private val isTokenSelectionAvailable: Boolean,
    private val isSponsoredFeeAvailable: Boolean = false,
) : Converter<CryptoCurrencyStatus, TokenItemState> {

    override fun convert(value: CryptoCurrencyStatus): TokenItemState {
        // With a sponsor the coin is offered even from an empty or unopened account
        val isShown = value.value is CryptoCurrencyStatus.Loaded ||
            isSponsoredFeeAvailable && value.value !is CryptoCurrencyStatus.Loading
        if (!isShown) {
            return TokenItemState.Loading(id = value.currency.id.value)
        }

        val appCurrency = appCurrencyProvider()

        val tokenItemConverter = TokenItemStateConverter(
            appCurrency = appCurrencyProvider(),
            onItemClick = if (isTokenSelectionAvailable) {
                { _, _ -> onTokenClick() }
            } else {
                null
            },
        )

        val state = tokenItemConverter.convert(value)

        return when (state) {
            is TokenItemState.Content -> {
                val balance = value.value.fiatAmount.format {
                    fiat(fiatCurrencyCode = appCurrency.code, fiatCurrencySymbol = appCurrency.symbol)
                }

                state.copy(
                    fiatAmountState = if (isTokenSelectionAvailable) {
                        TokenItemState.FiatAmountState.Icon(
                            iconRes = R.drawable.ic_select_18_24,
                            tint = IconTint.Informative,
                        )
                    } else {
                        TokenItemState.FiatAmountState.Empty
                    },
                    subtitleState = TokenItemState.SubtitleState.TextContent(
                        value = resourceReference(
                            CoreResR.string.common_balance,
                            wrappedList(balance),
                        ),
                        isAvailable = false,
                    ),
                    subtitle2State = null,
                )
            }
            else -> state
        }
    }
}