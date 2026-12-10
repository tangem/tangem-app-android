package com.tangem.features.feed.model.converter

import com.tangem.common.ui.components.currency.icon.converter.CryptoCurrencyToIconStateConverter
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.format.bigdecimal.percent
import com.tangem.domain.models.earn.EarnRewardType
import com.tangem.domain.models.earn.EarnToken
import com.tangem.domain.models.earn.EarnTokenWithCurrency
import com.tangem.domain.models.earn.EarnType
import com.tangem.features.earn.product.api.product.toProductRowUM
import com.tangem.features.feed.impl.R
import com.tangem.features.feed.ui.earn.state.EarnListItemUM
import com.tangem.utils.converter.Converter

internal class EarnTokenWithCurrencyToListItemUMConverter(
    private val onItemClick: (EarnTokenWithCurrency) -> Unit,
    private val isProductShown: Boolean = true,
) : Converter<EarnTokenWithCurrency, EarnListItemUM> {

    private val cryptoCurrencyToIconStateConverter = CryptoCurrencyToIconStateConverter()

    override fun convert(value: EarnTokenWithCurrency): EarnListItemUM {
        val assetItem = EarnListItemUM(
            id = listOfNotNull(
                value.cryptoCurrency.id.value,
                value.earnToken.type,
                value.earnToken.vault?.vaultId,
            ).joinToString(separator = "_"),
            network = TextReference.Str(value.networkName),
            symbol = TextReference.Str(value.earnToken.tokenSymbol),
            tokenName = TextReference.Str(value.earnToken.tokenName),
            currencyIconState = cryptoCurrencyToIconStateConverter.convert(value.cryptoCurrency),
            earnValue = earnValue(value.earnToken),
            earnTypeTitle = when (value.earnToken.type) {
                EarnType.STAKING -> TextReference.Res(R.string.common_staking)
                EarnType.YIELD -> TextReference.Res(R.string.common_yield_mode)
                EarnType.VAULT -> TextReference.Res(R.string.common_vaults)
            },
            earnType = value.earnToken.type,
            onItemClick = { onItemClick(value) },
        )

        val productRow = if (isProductShown) value.earnToken.toProductRowUM() else null
        return if (productRow == null) {
            assetItem
        } else {
            assetItem.copy(
                symbol = null,
                tokenName = productRow.title,
                earnTypeTitle = productRow.subtitle,
                icon = productRow.logoRes?.let(TangemIconUM::Image) ?: assetItem.icon,
            )
        }
    }

    private fun earnValue(earnToken: EarnToken): TextReference {
        val rate = earnToken.apy?.toBigDecimalOrNull()
            ?: return TextReference.Res(
                id = R.string.earn_apy_value,
                formatArgs = wrappedList(TextReference.Res(R.string.earn_apy_not_available)),
            )
        val percent = TextReference.Str(rate.format { percent(withPercentSign = false) })

        return when (earnToken.rewardType) {
            EarnRewardType.APR -> TextReference.Res(
                id = R.string.staking_apr_earn_badge,
                formatArgs = wrappedList(percent),
            )
            EarnRewardType.APY -> TextReference.Res(
                id = R.string.yield_module_earn_badge,
                formatArgs = wrappedList(percent),
            )
        }
    }
}