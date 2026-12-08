package com.tangem.features.feed.components.v2.model

import androidx.compose.runtime.Stable
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.navigation.Router
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.features.feed.components.v2.MarketDataRouteFactory
import com.tangem.features.foryou.TokenSummaryComponent
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.launch
import javax.inject.Inject

@Stable
@ModelScoped
internal class FeedTokenSummaryModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val router: Router,
    private val marketDataRouteFactory: MarketDataRouteFactory,
) : Model(), TokenSummaryComponent.TokenSummaryModelCallbacks {

    override fun onDismiss() = router.pop()

    override fun onMarketDataClick(currency: CryptoCurrency) {
        modelScope.launch {
            val route = marketDataRouteFactory.create(currency) ?: return@launch
            router.push(route)
        }
    }
}