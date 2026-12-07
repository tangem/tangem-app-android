package com.tangem.feature.tokendetails.offramp.usdaccount

import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.kyc.KycStatus
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.flow.MoneyAccountStatusFetcher
import com.tangem.domain.moneyaccount.flow.MoneyAccountStatusSupplier
import com.tangem.domain.tangempay.flow.PaymentAccountStatusCache
import com.tangem.domain.tangempay.flow.PaymentAccountStatusFetcher
import com.tangem.domain.tangempay.flow.PaymentAccountStatusSupplier
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import javax.inject.Inject

internal class UsdAccountSellStatusSource @Inject constructor(
    private val moneyStatusFetcher: MoneyAccountStatusFetcher,
    private val moneyStatusSupplier: MoneyAccountStatusSupplier,
    private val paymentStatusFetcher: PaymentAccountStatusFetcher,
    private val paymentStatusCache: PaymentAccountStatusCache,
    private val paymentStatusSupplier: PaymentAccountStatusSupplier,
) {

    suspend fun refresh(userWalletId: UserWalletId): UsdAccountSellStatus? {
        val moneyStatus = refreshMoneyStatus(userWalletId)
        if (moneyStatus is MoneyAccountStatusValue.Account.Active) {
            return resolveUsdAccountSellStatus(moneyStatus, payment = null)
        }
        val paymentStatus = paymentStatusFetcher(userWalletId).fold(
            ifLeft = { null },
            ifRight = { paymentStatusCache.getSyncOrNull(userWalletId)?.value },
        )
        return resolveUsdAccountSellStatus(moneyStatus, paymentStatus)
    }

    suspend fun refreshActiveAccount(userWalletId: UserWalletId): UsdAccountSellStatus.Active? {
        val active = resolveUsdAccountSellStatus(refreshMoneyStatus(userWalletId), payment = null)
            as? UsdAccountSellStatus.Active
        return active?.takeUnless { it.account.balance?.depositAddress.isNullOrBlank() }
    }

    fun observe(userWalletId: UserWalletId): Flow<UsdAccountSellStatusUpdate> {
        return combine(
            moneyStatusSupplier(userWalletId).map { it.value },
            paymentStatusSupplier(userWalletId).map { it.value },
        ) { moneyValue, paymentValue ->
            val isConfirmed = when {
                moneyValue.source != StatusSource.ACTUAL || moneyValue is MoneyAccountStatusValue.Error -> false
                moneyValue is MoneyAccountStatusValue.Account.Active ->
                    moneyValue.error == null && moneyValue.isBankOfframpAvailable != null
                else -> paymentValue.hasConfirmedSellStatus()
            }
            if (isConfirmed) {
                UsdAccountSellStatusUpdate.Confirmed(resolveUsdAccountSellStatus(moneyValue, paymentValue))
            } else {
                UsdAccountSellStatusUpdate.Unconfirmed
            }
        }
    }

    private suspend fun refreshMoneyStatus(userWalletId: UserWalletId): MoneyAccountStatusValue? {
        return moneyStatusFetcher(userWalletId).fold(
            ifLeft = { null },
            ifRight = { moneyStatusSupplier.getSyncOrNull(userWalletId)?.value ?: MoneyAccountStatusValue.Empty },
        )
    }

    private fun PaymentAccountStatusValue.hasConfirmedSellStatus(): Boolean = when (this) {
        is PaymentAccountStatusValue.Error,
        PaymentAccountStatusValue.Empty,
        PaymentAccountStatusValue.Loading,
        PaymentAccountStatusValue.NotCreated,
        -> false
        else -> source == StatusSource.ACTUAL
    }
}

internal fun resolveUsdAccountSellStatus(
    money: MoneyAccountStatusValue?,
    payment: PaymentAccountStatusValue?,
): UsdAccountSellStatus? {
    if (money?.source != StatusSource.ACTUAL) return null
    if (money is MoneyAccountStatusValue.Account.Active) {
        return UsdAccountSellStatus.Active(money).takeIf { money.error == null && money.isBankOfframpAvailable == true }
    }

    if (payment?.source != StatusSource.ACTUAL) return null
    return when (payment) {
        is PaymentAccountStatusValue.UnderReview -> when (payment.kycStatus) {
            KycStatus.REJECTED -> UsdAccountSellStatus.Rejected(payment.customerId)
            KycStatus.PENDING, KycStatus.INIT -> UsdAccountSellStatus.VerificationInProgress
            else -> null
        }
        is PaymentAccountStatusValue.KycRequired,
        is PaymentAccountStatusValue.Verified,
        is PaymentAccountStatusValue.Loaded,
        -> UsdAccountSellStatus.None.takeIf {
            money is MoneyAccountStatusValue.Empty ||
                money is MoneyAccountStatusValue.Onboarding.NotStarted ||
                money is MoneyAccountStatusValue.Onboarding.Failed
        }
        else -> null
    }
}