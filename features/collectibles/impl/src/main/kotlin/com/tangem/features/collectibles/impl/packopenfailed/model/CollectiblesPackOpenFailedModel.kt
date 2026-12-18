package com.tangem.features.collectibles.impl.packopenfailed.model

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.ActivityType
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.SupportSource
import com.tangem.features.collectibles.impl.CollectiblesRoute
import com.tangem.features.collectibles.impl.packopenfailed.CollectiblesPackOpenFailedComponent
import com.tangem.features.collectibles.impl.support.CollectiblesSupportChatRouteFactory
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.launch
import javax.inject.Inject

@ModelScoped
internal class CollectiblesPackOpenFailedModel @Inject constructor(
    paramsContainer: ParamsContainer,
    private val router: Router,
    private val supportChatRouteFactory: CollectiblesSupportChatRouteFactory,
    private val analyticsEventHandler: AnalyticsEventHandler,
    override val dispatchers: CoroutineDispatcherProvider,
) : Model() {

    private val params = paramsContainer.require<CollectiblesPackOpenFailedComponent.Params>()

    fun onGetAssistanceClick() {
        analyticsEventHandler.send(
            CollectiblesAnalyticsEvent.GetAssistanceScreenOpened(
                SupportSource.FailedOpenPack,
                ActivityType.PurchasePack,
            ),
        )
        modelScope.launch {
            supportChatRouteFactory.create(userWalletId = params.userWalletId, failedTxId = params.txId)
                ?.let { route -> router.push(route) }
        }
    }

    fun onCloseClick() {
        router.popTo(CollectiblesRoute.Main(params.userWalletId))
    }
}