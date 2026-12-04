package com.tangem.domain.moneyaccount.usecase

import arrow.core.Either
import arrow.core.raise.Raise
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.raise.ensureNotNull
import com.tangem.domain.models.tangempay.TangemPayProduct
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.MoneyAccountFeatureToggles
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.BankCredentials
import com.tangem.domain.tangempay.model.BankDetails
import com.tangem.domain.tangempay.model.CustomerInfo
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.domain.tangempay.usecase.GetOnrampFeesUseCase
import com.tangem.utils.annotations.RemoveWithToggle
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

class GetBankDetailsUseCase(
    private val onboardingRepository: OnboardingRepository,
    private val getOnrampFeesUseCase: GetOnrampFeesUseCase,
    private val moneyAccountFeatureToggles: MoneyAccountFeatureToggles,
) {

    suspend operator fun invoke(
        userWalletId: UserWalletId,
        product: TangemPayProduct,
    ): Either<TangemPayApiError, BankDetails> = either {
        when (product) {
            TangemPayProduct.BANKING_ACCOUNT -> getMoneyAccountDetails(userWalletId)
            TangemPayProduct.PAYMENT_ACCOUNT -> getPaymentAccountDetails(userWalletId)
            TangemPayProduct.BANKING_ACCOUNT_EUR -> getEurAccountDetails(userWalletId)
        }
    }

    private suspend fun Raise<TangemPayApiError>.getEurAccountDetails(userWalletId: UserWalletId): BankDetails {
        val productInstanceId = getProductInstanceId(userWalletId) { it.eurAccountProductInstance }
        val credentials = onboardingRepository.getAllBankCredentials(userWalletId, productInstanceId).bind()
            .filter(BankCredentials::isSepa)
        ensure(credentials.isNotEmpty()) { TangemPayApiError.UnknownWithoutCode }
        return BankDetails(credentials = credentials, onrampFees = null)
    }

    private suspend fun Raise<TangemPayApiError>.getMoneyAccountDetails(userWalletId: UserWalletId): BankDetails {
        val productInstanceId = getProductInstanceId(userWalletId) { it.moneyAccountProductInstance }
        val credentials = if (moneyAccountFeatureToggles.isMxnEnabled) {
            onboardingRepository.getAllBankCredentials(userWalletId, productInstanceId).bind()
        } else {
            getSingleRailCredentials(userWalletId, productInstanceId)
        }
        return BankDetails(credentials = credentials, onrampFees = null)
    }

    @RemoveWithToggle(toggleName = "TWI_1778_MONEY_ACCOUNT_MXN_ENABLED")
    private suspend fun Raise<TangemPayApiError>.getSingleRailCredentials(
        userWalletId: UserWalletId,
        productInstanceId: String,
    ): List<BankCredentials> {
        return listOf(onboardingRepository.getBankCredentials(userWalletId, productInstanceId).bind())
    }

    private suspend fun Raise<TangemPayApiError>.getPaymentAccountDetails(userWalletId: UserWalletId): BankDetails {
        val productInstanceId = getProductInstanceId(userWalletId) { it.virtualAccountProductInstance }
        val (credentials, fees) = coroutineScope {
            val credentials = async { onboardingRepository.getBankCredentials(userWalletId, productInstanceId) }
            val fees = async { getOnrampFeesUseCase(userWalletId, TangemPayProduct.PAYMENT_ACCOUNT) }
            credentials.await() to fees.await()
        }
        return BankDetails(credentials = listOf(credentials.bind()), onrampFees = fees.bind())
    }

    private suspend fun Raise<TangemPayApiError>.getProductInstanceId(
        userWalletId: UserWalletId,
        selector: (CustomerInfo) -> CustomerInfo.ProductInstance?,
    ): String {
        val instance = onboardingRepository.getSavedCustomerInfo(userWalletId)?.let(selector)
            ?: selector(onboardingRepository.getCustomerInfo(userWalletId).bind())
        return ensureNotNull(instance) { TangemPayApiError.ProductInstanceNotFoundActivationRequired }.id
    }
}