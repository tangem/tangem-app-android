package com.tangem.features.earn.vault.impl.session

import com.tangem.common.ui.account.toUM
import com.tangem.domain.account.status.usecase.GetAccountCurrencyStatusUseCase
import com.tangem.domain.models.account.AccountName
import com.tangem.features.earn.product.api.product.EarnProduct
import com.tangem.features.earn.product.api.session.EarnResult
import com.tangem.features.earn.vault.impl.product.VaultTexts
import com.tangem.features.earn.vault.impl.product.vaultName
import com.tangem.features.earn.vault.impl.rate.displayedRate
import com.tangem.features.earn.vault.impl.supplier.VaultMarketState
import com.tangem.features.earn.vault.impl.transaction.VerifiedVaultBatch
import javax.inject.Inject

internal class VaultSentResults @Inject constructor(
    private val getAccountCurrencyStatusUseCase: GetAccountCurrencyStatusUseCase,
) {

    suspend fun sentResult(params: EarnProduct.Params, plan: VaultPlan, state: VaultMarketState?): EarnResult =
        when (val batch = plan.batch) {
            is VerifiedVaultBatch.Deposit -> vaultDepositingResult(
                amount = batch.preparation.amount,
                currency = params.currency,
                info = VaultDepositResultInfo(
                    vaultName = state?.vaultName ?: VaultTexts.FALLBACK_VAULT_NAME,
                    accountName = accountName(params),
                    rate = state?.market?.displayedRate()?.fraction,
                ),
            )
            is VerifiedVaultBatch.Withdrawal -> plan.withdrawingResult(batch, params.currency)
            is VerifiedVaultBatch.Unwrap -> vaultUnwrappingResult(batch.amount, params.currency, plan.fee)
        }

    fun trackContext(state: VaultMarketState, withdrawal: VaultWithdrawalInfo?) = VaultTxContext(
        vaultName = state.vaultName,
        rate = state.market.displayedRate()?.fraction,
        withdrawal = withdrawal,
    )

    /** Falls back to the main account name: every wallet has one, and the result must not miss a name */
    private suspend fun accountName(params: EarnProduct.Params) =
        (getAccountCurrencyStatusUseCase.invokeSync(params.userWalletId, params.currency).getOrNull()
            ?.account?.accountName ?: AccountName.DefaultMain).toUM().value
}