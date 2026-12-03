package com.tangem.features.swap.v2.impl.common

import com.tangem.blockchain.common.transaction.Fee
import com.tangem.domain.express.models.ExpressRateType
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.swap.models.SwapAmountType
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.features.send.api.subcomponents.feeSelector.utils.FeeCalculationUtils
import com.tangem.features.swap.v2.impl.amount.entity.PriceImpact
import com.tangem.features.swap.v2.impl.common.entity.SwapQuoteUM
import java.math.BigDecimal
import java.math.RoundingMode

internal data class ConfirmData(
    val enteredFromAmount: BigDecimal?,
    val enteredToAmount: BigDecimal?,
    val reduceAmountBy: BigDecimal,
    val isIgnoreReduce: Boolean,
    val enteredDestination: String?,
    val enteredMemo: String?,
    val fee: Fee?,
    val feeError: GetFeeError?,
    val fromCryptoCurrencyStatus: CryptoCurrencyStatus?,
    val toCryptoCurrencyStatus: CryptoCurrencyStatus?,
    val fromAccount: Account?,
    val quote: SwapQuoteUM?,
    val rateType: ExpressRateType?,
    val amountType: SwapAmountType,
    val priceImpact: PriceImpact?,
    val requestedFromAmount: BigDecimal? = null,
) {

    /** As swap's CEX cut: the entered amount while it fits beside the fee, else exactly balance − fee. */
    fun feeAdjustedFromAmount(isAmountSubtractAvailable: Boolean): BigDecimal? {
        if (amountType != SwapAmountType.From) return null
        val enteredAmount = enteredFromAmount ?: return null
        val fromStatus = fromCryptoCurrencyStatus ?: return enteredAmount
        // A fee priced in a token can carry more decimals than the token has; rounding down keeps it covered
        val cutAmount = FeeCalculationUtils.checkAndCalculateSubtractedAmount(
            isAmountSubtractAvailable = isAmountSubtractAvailable,
            cryptoCurrencyStatus = fromStatus,
            amountValue = enteredAmount,
            feeValue = fee?.amount?.value,
            reduceAmountBy = reduceAmountBy,
        ).setScale(fromStatus.currency.decimals, RoundingMode.DOWN)
        return if (cutAmount.compareTo(enteredAmount) == 0) enteredAmount else cutAmount
    }
}