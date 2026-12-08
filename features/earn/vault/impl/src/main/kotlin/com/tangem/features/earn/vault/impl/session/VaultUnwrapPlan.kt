package com.tangem.features.earn.vault.impl.session

import com.tangem.blockchain.common.transaction.Fee
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.features.earn.product.api.product.EarnRow
import com.tangem.features.earn.product.api.product.EarnValue
import com.tangem.features.earn.product.api.session.EarnFlowAction
import com.tangem.features.earn.vault.impl.product.VaultUnwrapTexts
import com.tangem.features.earn.vault.impl.transaction.VaultStepTransaction
import java.math.BigDecimal

@Suppress("LongParameterList")
internal fun vaultUnwrapPlan(
    action: EarnFlowAction,
    preparation: VaultPreparation.Unwrap,
    steps: List<VaultStepTransaction>,
    fee: Fee.Ethereum,
    feeType: AnalyticsParam.FeeType,
    currency: CryptoCurrency,
): VaultPlan = VaultPlan(
    fee = fee,
    feeType = feeType,
    expectedAmount = preparation.batch.amount,
    rows = vaultUnwrapRows(preparation.batch.amount, currency),
    withdrawMode = null,
    notice = null,
    isEstimate = false,
    action = action,
    amount = preparation.batch.amount,
    batch = preparation.batch,
    transactions = steps,
    preparedAt = preparation.preparedAt,
    withdrawal = null,
    amountSymbol = WRAPPED_SYMBOL,
)

/** The fee is left out: it has its own block on the confirmation */
private fun vaultUnwrapRows(amount: BigDecimal, currency: CryptoCurrency): List<EarnRow> = listOf(
    EarnRow(
        label = VaultUnwrapTexts.youUnwrap,
        value = EarnValue.Text(
            stringReference(
                amount.format { crypto(WRAPPED_SYMBOL, currency.decimals, ignoreSymbolPosition = true) },
            ),
        ),
    ),
    EarnRow(
        label = VaultUnwrapTexts.rate,
        value = EarnValue.Text(VaultUnwrapTexts.rateValue(WRAPPED_SYMBOL, currency.symbol)),
    ),
)