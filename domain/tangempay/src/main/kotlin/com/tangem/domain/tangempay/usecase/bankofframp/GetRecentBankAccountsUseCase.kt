package com.tangem.domain.tangempay.usecase.bankofframp

import arrow.core.Either
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpError
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.model.bankofframp.RecentBankAccounts
import com.tangem.domain.tangempay.repository.BankOfframpRepository

/**
 * Up to three saved recipients in the order the backend returns them. Both the shortlist and whether anyone is left
 * out come out of one request, so the hub never asks twice. [BankRail.SEPA] lists the EUR account's recipients.
 */
class GetRecentBankAccountsUseCase(
    private val repository: BankOfframpRepository,
) {

    suspend operator fun invoke(
        userWalletId: UserWalletId,
        includeSpeiRecipients: Boolean,
        rail: BankRail? = null,
    ): Either<BankOfframpError, RecentBankAccounts> {
        return repository.getBankAccounts(userWalletId = userWalletId, rail = rail).map { saved ->
            val accounts = saved.withSpeiRecipientsIf(includeSpeiRecipients)
            RecentBankAccounts(
                recents = accounts.take(MAX_RECENTS),
                hasMoreAccounts = accounts.size > MAX_RECENTS,
            )
        }
    }

    private companion object {
        const val MAX_RECENTS = 3
    }
}