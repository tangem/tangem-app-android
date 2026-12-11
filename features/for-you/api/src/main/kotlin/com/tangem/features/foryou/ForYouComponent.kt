package com.tangem.features.foryou

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.components.bottomsheets.state.BottomSheetState
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId

@Stable
interface ForYouComponent {

    @Composable
    fun Content(bottomSheetState: State<BottomSheetState>, contentPadding: PaddingValues, modifier: Modifier)

    data class Params(
        val callbacks: ForYouModelCallbacks,
    )

    interface ForYouModelCallbacks {
        /**
         * @param selectedPeriodId id of the [com.tangem.features.foryou.model.ForYouPeriod] the token outlook
         * should open on; `null` — the screen's default
         * @param selectedAccountIds accounts picked in the Portfolio review filter, which the outlook's swap is
         * narrowed down to; `null` — no account filter (every account is picked)
         */
        fun onTokenClick(
            userWalletId: UserWalletId,
            currency: CryptoCurrency,
            selectedPeriodId: String?,
            selectedAccountIds: Set<AccountId>?,
        )
        /** Opens the token page in Market data, skipping the outlook screen of a token that has no outlook. */
        fun onTokenMarketDataClick(userWalletId: UserWalletId, currency: CryptoCurrency)
        fun onAllEarnTokensClick()
    }

    interface Factory : ComponentFactory<Params, ForYouComponent>
}