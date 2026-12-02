package com.tangem.features.txhistory.converter

import com.tangem.common.ui.components.currency.icon.converter.CryptoCurrencyToIconStateConverter
import com.tangem.core.ui.components.transactions.state.TransactionItemUM.Content.Status
import com.tangem.core.ui.components.transactions.state.TxIcon
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_arrow_down_20
import com.tangem.core.ui.res.generated.icons.ic_arrow_up_20
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.SdkAmount
import com.tangem.domain.txhistory.model.EarnVaultTx
import com.tangem.features.txhistory.entity.TxHistoryDetailsUM
import com.tangem.utils.StringsSigns
import com.tangem.utils.converter.Converter
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/**
 * The network fee is what all of the operation's loaded on-chain transactions (approval, deposit or redeem,
 * settlement) cost together.
 */
internal class EarnVaultTxToDetailsUMConverter(
    private val currency: CryptoCurrency,
    private val menu: ImmutableList<TxHistoryDetailsUM.MenuItemUM>,
    private val isBalanceHidden: Boolean,
    private val fiatConversion: FiatConversion,
) : Converter<EarnVaultTx, TxHistoryDetailsUM.SingleAsset> {

    private val iconStateConverter = CryptoCurrencyToIconStateConverter()

    override fun convert(value: EarnVaultTx): TxHistoryDetailsUM.SingleAsset {
        val status = value.operation.toUiStatus()
        val isFailed = status is Status.Failed
        val amount = value.displayedAmount.format { crypto(cryptoCurrency = currency, ignoreSymbolPosition = true) }

        return TxHistoryDetailsUM.SingleAsset(
            header = TxHistoryDetailsUM.HeaderUM(
                icon = TxIcon.Vector(if (!value.isIncoming) Icons.ic_arrow_up_20 else Icons.ic_arrow_down_20),
                status = status,
                title = value.operation.toTitle(coinSymbol = currency.network.currencySymbol),
                subtitle = headerSubtitle(value.timestampMillis),
                menu = menu,
            ),
            isBalanceHidden = isBalanceHidden,
            amountBlock = TxHistoryDetailsUM.AmountBlockUM(
                icon = TxHistoryDetailsUM.AmountIconUM.Single(iconStateConverter.convert(currency)),
                amount = stringReference(value.amountPrefix(isFailed) + amount),
                label = value.operation.expectedByText(),
                isFailed = isFailed,
                fiatAmount = fiatConversion.convert(value.displayedAmount),
            ),
            counterparty = null,
            rows = value.feeRow()?.let { persistentListOf(it) } ?: persistentListOf(),
        )
    }

    private fun EarnVaultTx.amountPrefix(isFailed: Boolean): String = when {
        isFailed -> ""
        !isIncoming -> "${StringsSigns.MINUS_SIGN}${StringsSigns.THIN_SPACE}"
        else -> "${StringsSigns.PLUS}${StringsSigns.THIN_SPACE}"
    }

    /** One on-chain transaction can surface as several legs (sibling events of one hash), so each hash pays once. */
    private fun EarnVaultTx.feeRow(): TxHistoryDetailsUM.InfoRowUM? {
        val fees = legs
            .filter { it.txInfo.fee?.value != null }
            .distinctBy { it.txInfo.txHash.lowercase() }
            .mapNotNull { it.txInfo.fee }
        val feeAmount: SdkAmount = fees.firstOrNull() ?: return null
        val total = feeAmount.copy(value = fees.sumOf { requireNotNull(it.value) })
        return nativeFeeRow(fee = total, approximateMark = legs.first().txInfo.approximateMark())
    }
}