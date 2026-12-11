package com.tangem.features.earn.lending.impl.analytics

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.transaction.error.SendTransactionError
import com.tangem.features.earn.lending.impl.product.LENDING_ANALYTICS
import com.tangem.features.earn.lending.impl.session.LendingPlan
import com.tangem.features.earn.product.api.analytics.EarnTxAnalytics
import com.tangem.features.earn.product.api.analytics.sendTxSendFailed
import com.tangem.features.earn.product.api.analytics.sendTxSent
import javax.inject.Inject

internal class LendingAnalyticsSender @Inject constructor(
    private val analyticsEventHandler: AnalyticsEventHandler,
) {

    fun onSent(plan: LendingPlan, tx: EarnTxAnalytics, currency: CryptoCurrency) {
        analyticsEventHandler.sendTxSent(LENDING_ANALYTICS, tx)
        analyticsEventHandler.send(transactionSent(currency = currency, plan = plan))
    }

    fun onSendFailed(tx: EarnTxAnalytics, error: SendTransactionError) {
        analyticsEventHandler.sendTxSendFailed(LENDING_ANALYTICS, tx, error)
    }

    /** Lending is offered on network coins only, so a fee not paid through Smart Gas is paid in the lent coin */
    private fun transactionSent(currency: CryptoCurrency, plan: LendingPlan): Basic.TransactionSent {
        val isPaidInToken = plan.gaslessFee != null
        val feeAssetType = if (isPaidInToken) AnalyticsParam.FeeAssetType.Token else AnalyticsParam.FeeAssetType.Coin
        return Basic.TransactionSent(
            sentFrom = AnalyticsParam.TxSentFrom.Earning(
                blockchain = currency.network.name,
                token = currency.symbol,
                feeType = plan.feeType,
                feeToken = plan.fee.amount.currencySymbol,
                feeAssetType = feeAssetType,
            ),
            memoType = Basic.TransactionSent.MemoType.Null,
            isCustomToken = currency.isCustom,
            isCustomFeeToken = !isPaidInToken && currency.isCustom,
        )
    }
}