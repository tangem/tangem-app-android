package com.tangem.features.allservices.impl.model

import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.navigation.Router
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.domain.wallets.usecase.GenerateBuyTangemCardLinkUseCase
import com.tangem.features.allservices.impl.analytics.AllServicesAnalyticsSender
import com.tangem.features.allservices.impl.ui.state.AllServicesUM
import com.tangem.features.hotwallet.HotWalletFeatureEntry
import com.tangem.features.introduction.AddWalletComponent
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@ModelScoped
internal class AllServicesModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val router: Router,
    private val urlOpener: UrlOpener,
    private val generateBuyTangemCardLinkUseCase: GenerateBuyTangemCardLinkUseCase,
    private val analyticsSender: AllServicesAnalyticsSender,
) : Model(), AddWalletComponent.ModelCallbacks {

    val uiState: StateFlow<AllServicesUM>
        field = MutableStateFlow(
            AllServicesUM(
                onBuyTangemClick = ::onBuyTangemClick,
                onCloseClick = router::pop,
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

    private fun onBuyTangemClick() {
        analyticsSender.buyTangemClicked()
        modelScope.launch {
            val link = generateBuyTangemCardLinkUseCase(GenerateBuyTangemCardLinkUseCase.Source.AllServices)
            urlOpener.openUrl(link)
        }
    }
}