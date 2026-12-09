package com.tangem.features.polymarket.impl.crypto.model

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.orMaskWithStars
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.format.bigdecimal.percent
import com.tangem.features.polymarket.impl.common.formatPolymarketEnteredAmount
import com.tangem.features.polymarket.impl.common.formatPolymarketMoney
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoQuickBetUM
import com.tangem.utils.StringsSigns.MINUS
import com.tangem.utils.StringsSigns.PLUS
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

internal object PolymarketCryptoQuickBetUMConverter {

    private const val MAX_PERCENT_FRACTION_DIGITS = 1

    fun convert(
        options: List<PolymarketCryptoQuickBetOption>,
        isBalanceHidden: Boolean,
    ): ImmutableList<PolymarketCryptoQuickBetUM> = options.map { convert(it, isBalanceHidden) }.toImmutableList()

    private fun convert(option: PolymarketCryptoQuickBetOption, isBalanceHidden: Boolean): PolymarketCryptoQuickBetUM =
        when (option) {
            is PolymarketCryptoQuickBetOption.Buy -> PolymarketCryptoQuickBetUM(
                action = PolymarketCryptoQuickBetUM.Action.Buy(amount = option.amount),
                title = stringReference(option.amount.formatPolymarketEnteredAmount()),
                caption = option.payout?.let { payout ->
                    resourceReference(
                        R.string.prediction_crypto_win_amount,
                        wrappedList(payout.formatPolymarketMoney()),
                    )
                },
            )
            PolymarketCryptoQuickBetOption.CustomAmount -> PolymarketCryptoQuickBetUM(
                action = PolymarketCryptoQuickBetUM.Action.Buy(amount = null),
                title = resourceReference(R.string.prediction_crypto_custom_amount),
            )
            is PolymarketCryptoQuickBetOption.CashOut -> PolymarketCryptoQuickBetUM(
                action = PolymarketCryptoQuickBetUM.Action.CashOut,
                title = resourceReference(
                    R.string.prediction_crypto_cash_out_amount,
                    wrappedList(option.proceeds.formatPolymarketMoney().orMaskWithStars(isBalanceHidden)),
                ),
                caption = option.profit?.let { profit ->
                    stringReference(profit.format().orMaskWithStars(isBalanceHidden))
                },
            )
            PolymarketCryptoQuickBetOption.Confirming -> PolymarketCryptoQuickBetUM(
                action = PolymarketCryptoQuickBetUM.Action.CashOut,
                title = resourceReference(R.string.prediction_cash_out),
                caption = resourceReference(R.string.prediction_crypto_confirming_order),
                isEnabled = false,
            )
        }

    private fun PolymarketCryptoQuickBetOption.Profit.format(): String {
        val sign = if (amount.signum() < 0) MINUS else PLUS
        val percent = ratio.abs().format {
            percent(minFractionDigits = 0, maxFractionDigits = MAX_PERCENT_FRACTION_DIGITS)
        }
        return "$sign$percent ($sign${amount.abs().formatPolymarketMoney()})"
    }
}