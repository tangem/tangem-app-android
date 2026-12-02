package com.tangem.features.tangempay.deeplink

import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.wallet.isLocked
import com.tangem.domain.tangempay.flow.PaymentAccountStatusFetcher
import com.tangem.domain.tangempay.flow.PaymentAccountStatusSupplier
import kotlinx.coroutines.flow.firstOrNull
import javax.inject.Inject

internal class PaymentAccountDeepLinkResolver @Inject constructor(
    private val userWalletsListRepository: UserWalletsListRepository,
    private val paymentAccountStatusFetcher: PaymentAccountStatusFetcher,
    private val paymentAccountStatusSupplier: PaymentAccountStatusSupplier,
) {

    suspend fun resolveSelectedWallet(): SelectedWalletPaymentAccount {
        val userWallet = userWalletsListRepository.selectedUserWalletSync()
        if (userWallet == null || userWallet.isLocked) return SelectedWalletPaymentAccount.NoUnlockedWallet

        val userWalletId = userWallet.walletId
        val status = loadPaymentAccountStatus(userWalletId)
            ?: return SelectedWalletPaymentAccount.NoAccount(userWalletId)

        return status.toSelectedWalletPaymentAccount(userWalletId)
    }

    private suspend fun loadPaymentAccountStatus(userWalletId: UserWalletId): AccountStatus.Payment? {
        paymentAccountStatusFetcher(userWalletId)
        return paymentAccountStatusSupplier(userWalletId).firstOrNull()
    }

    private fun AccountStatus.Payment.toSelectedWalletPaymentAccount(
        userWalletId: UserWalletId,
    ): SelectedWalletPaymentAccount = when (value) {
        PaymentAccountStatusValue.Empty,
        PaymentAccountStatusValue.NotCreated,
        -> SelectedWalletPaymentAccount.NoAccount(userWalletId)
        is PaymentAccountStatusValue.Verified -> SelectedWalletPaymentAccount.PlanNotChosen(userWalletId)
        is PaymentAccountStatusValue.Error,
        is PaymentAccountStatusValue.KycRequired,
        is PaymentAccountStatusValue.UnderReview,
        -> SelectedWalletPaymentAccount.NotOpenable
        PaymentAccountStatusValue.Loading,
        is PaymentAccountStatusValue.Loaded,
        is PaymentAccountStatusValue.Deactivated,
        -> SelectedWalletPaymentAccount.Openable(status = this)
    }
}

internal sealed interface SelectedWalletPaymentAccount {

    data object NoUnlockedWallet : SelectedWalletPaymentAccount

    data class NoAccount(val userWalletId: UserWalletId) : SelectedWalletPaymentAccount

    data class PlanNotChosen(val userWalletId: UserWalletId) : SelectedWalletPaymentAccount

    data object NotOpenable : SelectedWalletPaymentAccount

    data class Openable(val status: AccountStatus.Payment) : SelectedWalletPaymentAccount
}