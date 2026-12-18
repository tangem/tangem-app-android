package com.tangem.features.earn.vault.impl.product

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.right
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchain.common.transaction.withGasLimit
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.account.status.utils.CryptoCurrencyStatusOperations.getCryptoCurrencyStatus
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.yield.supply.YieldSupplyConst.YIELD_SUPPLY_EVM_CONSTANT_GAS_LIMIT
import com.tangem.domain.yield.supply.usecase.YieldSupplyGetDustMinAmountUseCase
import com.tangem.domain.yield.supply.usecase.YieldSupplyMinAmountUseCase
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import java.math.BigDecimal
import java.math.RoundingMode
import javax.inject.Inject

/** The Yield Mode floor, and no less than the dust floor of the app currency */
internal class VaultMinDeposit @Inject constructor(
    private val minAmount: YieldSupplyMinAmountUseCase,
    private val dustMinAmount: YieldSupplyGetDustMinAmountUseCase,
    private val getSelectedAppCurrency: GetSelectedAppCurrencyUseCase,
    private val singleAccountStatusListSupplier: SingleAccountStatusListSupplier,
) {

    /** Priced at the network's current fee, before the user picks one */
    suspend fun of(userWalletId: UserWalletId, currency: CryptoCurrency): BigDecimal? =
        minimumOf(userWalletId, currency) { status -> minAmount(userWalletId, status) }

    /** Priced at the [fee] the user picked */
    suspend fun of(userWalletId: UserWalletId, currency: CryptoCurrency, fee: Fee.Ethereum): BigDecimal? {
        val nativeFee = fee.withGasLimit(YIELD_SUPPLY_EVM_CONSTANT_GAS_LIMIT)?.amount?.value ?: run {
            TangemLogger.e("Vault minimum deposit unavailable for ${currency.id.value}: fee $fee is not priced")
            return null
        }
        return minimumOf(userWalletId, currency) { status -> minAmount.atFee(userWalletId, status, nativeFee) }
    }

    private suspend fun minimumOf(
        userWalletId: UserWalletId,
        currency: CryptoCurrency,
        feeMinimum: suspend (CryptoCurrencyStatus) -> Either<Throwable, BigDecimal>,
    ): BigDecimal? {
        val result = withTimeoutOrNull(VAULT_TIMEOUT) {
            statusOf(userWalletId, currency).flatMap { status ->
                feeMinimum(status).map { minimum -> withDust(minimum, status) }
            }
        } ?: IllegalStateException("Timed out").left()

        return result.getOrElse { error ->
            TangemLogger.e("Vault minimum deposit unavailable for ${currency.id.value}", error)
            null
        }
    }

    private suspend fun withDust(feeMinimum: BigDecimal, status: CryptoCurrencyStatus): BigDecimal {
        val fiatRate = status.value.fiatRate?.takeIf { it.signum() > 0 } ?: return feeMinimum
        val appCurrency = getSelectedAppCurrency.invokeOrDefault().firstOrNull() ?: return feeMinimum
        val dustFiat = dustMinAmount(
            minAmountTokenCurrency = feeMinimum,
            appCurrency = appCurrency,
            tokenCryptoCurrencyStatus = status,
        )
        val dust = dustFiat.divide(fiatRate, status.currency.decimals, RoundingMode.UP)
        return feeMinimum.max(dust).stripTrailingZeros()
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