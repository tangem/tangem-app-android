package com.tangem.feature.wallet.child.organizetokens.model.converter.items

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.tangem.common.getTotalCryptoAmount
import com.tangem.common.getTotalFiatAmount
import com.tangem.common.ui.components.currency.icon.converter.CryptoCurrencyToIconStateConverter
import com.tangem.common.ui.tokens.toTokenIconState
import com.tangem.core.ui.ds.row.internal.TangemRowTailUM
import com.tangem.core.ui.ds.row.token.TangemTokenRowUM
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.tokenrow.TangemTokenRow
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.styledStringReference
import com.tangem.core.ui.format.bigdecimal.cryptoStyled
import com.tangem.core.ui.format.bigdecimal.fiat
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.format.bigdecimal.formatStyled
import com.tangem.core.ui.res.TangemTheme
import com.tangem.domain.account.status.model.AccountCryptoCurrencyStatus
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.feature.wallet.child.organizetokens.entity.OrganizeRowItemUM
import com.tangem.feature.wallet.child.organizetokens.model.common.getTokenItemId
import com.tangem.feature.wallet.impl.R
import com.tangem.utils.converter.Converter

internal class OrganizeTokenItemConverter(
    private val appCurrency: AppCurrency,
) : Converter<AccountCryptoCurrencyStatus, OrganizeRowItemUM.Token> {

    private val iconStateConverter by lazy(LazyThreadSafetyMode.NONE) {
        CryptoCurrencyToIconStateConverter()
    }

    override fun convert(value: AccountCryptoCurrencyStatus): OrganizeRowItemUM.Token {
        val (account, currencyStatus) = value
        val currency = currencyStatus.currency
        val id = getTokenItemId(currency.id)
        val iconState = iconStateConverter.convert(currencyStatus)

        return OrganizeRowItemUM.Token(
            tokenRowUM = TangemTokenRowUM.Actionable(
                id = id,
                headIconUM = TangemIconUM.Currency(iconState),
                titleUM = TangemTokenRowUM.TitleUM.Content(
                    text = combinedReference(
                        stringReference(currency.name),
                        stringReference(" "),
                        styledStringReference(
                            value = currency.symbol,
                            spanStyleReference = {
                                SpanStyle(
                                    color = TangemTheme.colors3.text.secondary,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.sp,
                                    letterSpacing = 0.18.sp,
                                )
                            },
                        ),
                    ),
                ),
                subtitleUM = TangemTokenRowUM.SubtitleUM.Empty,
                topEndContentUM = TangemTokenRowUM.EndContentUM.Content(
                    text = currencyStatus.getTotalFiatAmount().formatStyled {
                        fiat(
                            fiatCurrencyCode = appCurrency.code,
                            fiatCurrencySymbol = appCurrency.symbol,
                            spanStyleReference = { SpanStyle(color = TangemTheme.colors3.text.secondary) },
                        )
                    },
                ),
                bottomEndContentUM = TangemTokenRowUM.EndContentUM.Content(
                    text = currencyStatus.getTotalCryptoAmount().formatStyled {
                        cryptoStyled(
                            cryptoCurrency = currency,
                            spanStyleReference = { SpanStyle(color = TangemTheme.colors3.text.secondary) },
                        )
                    },
                ),
                tailUM = TangemRowTailUM.Draggable(R.drawable.ic_drag_24),
                onItemClick = null,
                onItemLongClick = null,
            ),
            tokenRowState = TangemTokenRow.State.Organize(
                id = id,
                icon = iconState.toTokenIconState(),
                title = stringReference(currency.name),
                ticker = stringReference(currency.symbol),
                fiatBalance = stringReference(
                    currencyStatus.getTotalFiatAmount().format {
                        fiat(fiatCurrencyCode = appCurrency.code, fiatCurrencySymbol = appCurrency.symbol)
                    },
                ),
            ),
            groupId = currency.network.id.toString(),
            accountId = account.accountId.value,
        )
    }
}