package com.tangem.domain.tangempay.usecase

import arrow.core.Either
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.BankCredentials
import com.tangem.utils.annotations.RemoveWithToggle

@RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")
class GetBankCredentialsUseCase(
    private val onboardingRepository: OnboardingRepository,
) {
    suspend operator fun invoke(
        userWalletId: UserWalletId,
        productInstanceId: String,
    ): Either<TangemPayApiError, BankCredentials> = onboardingRepository.getBankCredentials(
        userWalletId = userWalletId,
        productInstanceId = productInstanceId,
    )
}