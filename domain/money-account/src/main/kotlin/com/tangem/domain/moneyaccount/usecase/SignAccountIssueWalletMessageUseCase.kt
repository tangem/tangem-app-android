package com.tangem.domain.moneyaccount.usecase

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensureNotNull
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.derivation.MONEY_ACCOUNT_EUR_DERIVATION_PATH
import com.tangem.domain.moneyaccount.model.AccountIssueWalletSignResult
import com.tangem.domain.tangempay.WithdrawalSignatureResult
import com.tangem.domain.tangempay.datasource.TangemPayAuthDataSource
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.MoneyAccountEurActivationState
import com.tangem.domain.tangempay.order.LocallyCompletedOrderStepsStore
import com.tangem.domain.tangempay.repository.CustomerOrderRepository
import com.tangem.utils.coroutines.AppCoroutineScope
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

class SignAccountIssueWalletMessageUseCase(
    private val repository: CustomerOrderRepository,
    private val authDataSource: TangemPayAuthDataSource,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val pollTangemPayAccountStatusesUseCase: PollTangemPayAccountStatusesUseCase,
    private val appCoroutineScope: AppCoroutineScope,
    private val locallyCompletedOrderStepsStore: LocallyCompletedOrderStepsStore,
) {

    suspend operator fun invoke(
        userWalletId: UserWalletId,
        orderId: String,
        idempotencyKey: String,
    ): Either<TangemPayApiError, AccountIssueWalletSignResult> = either {
        val userWallet = userWalletsListRepository.userWallets.value?.firstOrNull { wallet ->
            wallet.walletId == userWalletId
        }

        ensureNotNull(userWallet) {
            TangemPayApiError.UnknownWithoutCode
        }

        val message = repository.getAccountIssueWalletMessage(userWalletId = userWalletId, orderId = orderId).bind()

        val signature = authDataSource.signPersonalMessage(
            userWallet = userWallet,
            message = message,
            derivationPath = MONEY_ACCOUNT_EUR_DERIVATION_PATH,
        )
            .mapLeft { TangemPayApiError.UnknownWithoutCode }
            .bind()

        when (signature) {
            is WithdrawalSignatureResult.Cancelled -> AccountIssueWalletSignResult.Cancelled
            is WithdrawalSignatureResult.Success -> {
                repository.submitAccountIssueWalletSignature(
                    userWalletId = userWalletId,
                    orderId = orderId,
                    message = message,
                    signature = signature.signature,
                    idempotencyKey = idempotencyKey,
                ).bind()
                // TODO v_rodionov: #[REDACTED_TASK_KEY] remove once the backend moves the order on after accept and signature
                locallyCompletedOrderStepsStore.markCompleted(
                    orderId = orderId,
                    step = MoneyAccountEurActivationState.Issuing.Step.AWAITING_WALLET_SIGNATURE,
                )
                appCoroutineScope.launch { pollTangemPayAccountStatusesUseCase(userWalletId).collect() }
                AccountIssueWalletSignResult.Signed
            }
        }
    }
}