package com.tangem.features.feed.components.v2.model

import androidx.compose.runtime.Stable
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.navigation.Router
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.feed.components.v2.MarketDataRouteFactory
import com.tangem.features.feed.nav.FeedRoute
import com.tangem.features.feed.v2.FeedEntryController
import com.tangem.features.feed.v2.FeedEntryRequest
import com.tangem.features.feed.v2.FeedSection
import com.tangem.features.foryou.ForYouComponent
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.launch
import javax.inject.Inject

@Stable
@ModelScoped
internal class FeedForYouModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val router: Router,
    private val feedEntryController: FeedEntryController,
    private val marketDataRouteFactory: MarketDataRouteFactory,
) : Model(), ForYouComponent.ForYouModelCallbacks {

    override fun onTokenClick(
        userWalletId: UserWalletId,
        currency: CryptoCurrency,
        selectedPeriodId: String?,
        selectedAccountIds: Set<AccountId>?,
    ) {
        router.push(
            route = FeedRoute.TokenSummary(
                token = FeedRoute.TokenSummary.Token.Portfolio(cryptoCurrency = currency),
                selectedTokenPeriodId = selectedPeriodId,
                selectedAccountIds = selectedAccountIds,
            ),
        )
    }

    override fun onTokenMarketDataClick(userWalletId: UserWalletId, currency: CryptoCurrency) {
        modelScope.launch {
            val route = marketDataRouteFactory.create(currency) ?: return@launch
            router.push(route)
        }
    }

    override fun onAllEarnTokensClick() {
        feedEntryController.request(FeedEntryRequest(section = FeedSection.Earn))
    }
}