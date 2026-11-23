package com.tangem.features.collectibles.impl.packopenfailed.model

import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.navigation.Router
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
    override val dispatchers: CoroutineDispatcherProvider,
) : Model() {

    private val params = paramsContainer.require<CollectiblesPackOpenFailedComponent.Params>()

    fun onGetAssistanceClick() {
        modelScope.launch {
            supportChatRouteFactory.create(userWalletId = params.userWalletId, failedTxId = params.txId)
                ?.let { route -> router.push(route) }
        }
    }

    fun onCloseClick() {
        router.popTo(CollectiblesRoute.Main(params.userWalletId))
    }
}