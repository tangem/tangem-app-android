package com.tangem.features.earn.vault.impl.product

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.right
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.account.status.utils.CryptoCurrencyStatusOperations.getCryptoCurrencyStatus
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.yield.supply.usecase.YieldSupplyMinAmountUseCase
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import java.math.BigDecimal
import javax.inject.Inject

internal class VaultMinDeposit @Inject constructor(
    private val minAmount: YieldSupplyMinAmountUseCase,
    private val singleAccountStatusListSupplier: SingleAccountStatusListSupplier,
) {

    suspend fun of(userWalletId: UserWalletId, currency: CryptoCurrency): BigDecimal? {
        val result = withTimeoutOrNull(VAULT_TIMEOUT) {
            statusOf(userWalletId, currency).flatMap { status -> minAmount(userWalletId, status) }
        } ?: IllegalStateException("Timed out").left()

        return result.getOrElse { error ->
            TangemLogger.e("Vault minimum deposit unavailable for ${currency.id.value}", error)
            null
        }
    }

    private suspend fun statusOf(
        userWalletId: UserWalletId,
        currency: CryptoCurrency,
    ): Either<Throwable, CryptoCurrencyStatus> = singleAccountStatusListSupplier(userWalletId)
        .map { it.getCryptoCurrencyStatus(currency).getOrNull() }
        .firstOrNull { it != null && it.value !is CryptoCurrencyStatus.Loading }
        ?.right()
        ?: IllegalStateException("No status").left()
}