package com.tangem.features.allservices.impl

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.child
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.features.allservices.api.AllServicesCategory
import com.tangem.features.allservices.api.AllServicesComponent
import com.tangem.features.allservices.impl.entries.AllServicesSection
import com.tangem.features.allservices.impl.entries.CryptoAccountEntry
import com.tangem.features.allservices.impl.entries.JointAccountEntry
import com.tangem.features.allservices.impl.entries.MarketEntry
import com.tangem.features.allservices.impl.entries.PacksEntry
import com.tangem.features.allservices.impl.entries.PredictionsEntry
import com.tangem.features.allservices.impl.entries.PaymentCardEntry
import com.tangem.features.allservices.impl.entries.StakingEntry
import com.tangem.features.allservices.impl.entries.UsdAccountEntry
import com.tangem.features.allservices.impl.entries.YieldModeEntry
import com.tangem.features.allservices.impl.intro.AllServicesMarket
import com.tangem.features.allservices.impl.model.AllServicesModel
import com.tangem.features.allservices.impl.ui.AllServicesScreen
import com.tangem.features.introduction.AddWalletComponent
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

/**
 * Host of the All Services screen. It decides only the sections and the order of entries in them —
 * each entry is a component that loads its own data and decides its own visibility.
 */
@Suppress("UnusedPrivateProperty")
internal class DefaultAllServicesComponent @AssistedInject constructor(
    @Assisted private val context: AppComponentContext,
    @Assisted params: AllServicesComponent.Params,
    addWalletComponentFactory: AddWalletComponent.Factory,
) : AllServicesComponent, AppComponentContext by context {

    private val model: AllServicesModel = getOrCreateModel(params)

    private val sections: List<AllServicesSection> = listOf(
        AllServicesSection(
            category = AllServicesCategory.Account,
            title = resourceReference(R.string.common_account),
            entries = listOf(
                CryptoAccountEntry(context = child(key = CryptoAccountEntry.KEY)),
                JointAccountEntry(context = child(key = JointAccountEntry.KEY)),
            ),
        ),
        AllServicesSection(
            category = AllServicesCategory.Payments,
            title = resourceReference(R.string.tangempay_unified_onboarding_payments_caption),
            entries = listOf(
                PaymentCardEntry(context = child(key = PaymentCardEntry.KEY)),
                UsdAccountEntry(context = child(key = UsdAccountEntry.KEY)),
            ),
        ),
        AllServicesSection(
            category = AllServicesCategory.Invest,
            title = resourceReference(R.string.all_services_section_invest_trade),
            entries = listOf(
                marketEntry(AllServicesMarket.Crypto),
                marketEntry(AllServicesMarket.RealWorldAssets),
                PredictionsEntry(context = child(key = PredictionsEntry.KEY)),
                PacksEntry(context = child(key = PacksEntry.KEY)),
            ),
        ),
        AllServicesSection(
            category = AllServicesCategory.Earn,
            title = resourceReference(R.string.feed_tab_earn),
            entries = listOf(
                StakingEntry(context = child(key = StakingEntry.KEY)),
                YieldModeEntry(context = child(key = YieldModeEntry.KEY)),
            ),
        ),
    )

    private val addWalletComponent: AddWalletComponent = addWalletComponentFactory.create(
        context = child(key = "add_wallet"),
        params = AddWalletComponent.Params(callbacks = model),
    )

    @Composable
    override fun Content(modifier: Modifier) {
        val state by model.uiState.collectAsStateWithLifecycle()

        Box(modifier = modifier) {
            AllServicesScreen(
                state = state,
                sections = sections,
                onAddWalletClick = ::onAddWalletClick,
                modifier = Modifier.fillMaxSize(),
            )
            addWalletComponent.Content(modifier = Modifier.fillMaxSize())
        }
    }

    private fun marketEntry(market: AllServicesMarket) =
        MarketEntry(context = child(key = MarketEntry.key(market)), market = market)

    private fun onAddWalletClick() {
        model.onAddWalletClick()
        addWalletComponent.open()
    }

    @AssistedFactory
    interface Factory : AllServicesComponent.Factory {
        override fun create(
            context: AppComponentContext,
            params: AllServicesComponent.Params,
        ): DefaultAllServicesComponent
    }
}