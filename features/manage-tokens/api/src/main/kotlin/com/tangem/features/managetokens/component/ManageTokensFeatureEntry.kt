package com.tangem.features.managetokens.component

import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId

sealed interface ManageTokensFeatureEntry : FeatureEntry {

    data class ManageTokens(
        val source: Source,
        val accountId: AccountId? = null,
    ) : ManageTokensFeatureEntry {

        /**
         * Source of launching the screen.
         * ManageTokens screen launched from Onboarding by another route. See `OnboardingRoute.ManageTokens`.
         */
        enum class Source {
            SETTINGS,
            ACCOUNT,
            WALLET,
        }
    }

    data class ChooseManagedTokens(
        val userWalletId: UserWalletId,
        val initialCurrency: CryptoCurrency,
        val selectedCurrency: CryptoCurrency?,
        val source: Source,
        val shouldShowSendViaSwapNotification: Boolean,
        val analyticsCategoryName: String,
    ) : ManageTokensFeatureEntry {
        enum class Source {
            SendViaSwap,
        }
    }
}