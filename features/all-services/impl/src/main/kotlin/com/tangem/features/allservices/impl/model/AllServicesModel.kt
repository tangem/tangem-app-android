package com.tangem.features.allservices.impl.model

import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.domain.wallets.usecase.TangemShopOpener
import com.tangem.features.allservices.api.AllServicesComponent
import com.tangem.features.allservices.impl.analytics.AllServicesAnalyticsSender
import com.tangem.features.allservices.impl.ui.state.AllServicesUM
import com.tangem.features.hotwallet.HotWalletFeatureEntry
import com.tangem.features.introduction.AddWalletComponent
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@ModelScoped
internal class AllServicesModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    paramsContainer: ParamsContainer,
    private val router: Router,
    private val tangemShopOpener: TangemShopOpener,
    private val analyticsSender: AllServicesAnalyticsSender,
) : Model(), AddWalletComponent.ModelCallbacks {

    val uiState: StateFlow<AllServicesUM>
        field = MutableStateFlow(
            AllServicesUM(
                onBuyTangemClick = ::onBuyTangemClick,
                onCloseClick = router::pop,
                scrollTo = paramsContainer.require<AllServicesComponent.Params>().scrollTo,
                onScrolled = ::onScrolled,
            ),
        )

    init {
        analyticsSender.catalogOpened()
    }

    fun onAddWalletClick() {
        analyticsSender.addWalletClicked()
    }

    override fun onAddCardClick() {
        router.push(HotWalletFeatureEntry.CreateHardwareWallet(source = AnalyticsParam.ScreensSources.AddNew))
    }

    /** The category is scrolled to once: a recreated screen keeps the position the user left it at. */
    private fun onScrolled() {
        uiState.update { it.copy(scrollTo = null) }
    }

    private fun onBuyTangemClick() {
        analyticsSender.buyTangemClicked()
        modelScope.launch {
            tangemShopOpener.open(TangemShopOpener.Source.AllServices)
        }
    }
}