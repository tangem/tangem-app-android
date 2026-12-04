package com.tangem.features.allservices.impl.entries.model

import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.navigation.Router
import com.tangem.features.allservices.impl.analytics.AllServicesAnalyticsEvent
import com.tangem.features.allservices.impl.analytics.AllServicesAnalyticsSender
import com.tangem.features.tangempay.components.TangemPayAllServicesItem
import com.tangem.features.tangempay.components.TangemPayOnboardingFeatureEntry
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import javax.inject.Inject

/** The USD account is opened through Tangem Pay, so the row leads to the same onboarding as the payment card. */
@ModelScoped
internal class UsdAccountEntryModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val router: Router,
    private val analyticsSender: AllServicesAnalyticsSender,
) : Model() {

    fun onClick() {
        analyticsSender.itemClicked(AllServicesAnalyticsEvent.Item.UsdAccount)
        router.openService(
            TangemPayOnboardingFeatureEntry.TangemPayOnboarding(
                mode = TangemPayOnboardingFeatureEntry.TangemPayOnboarding.Mode.FromAllServices(
                    item = TangemPayAllServicesItem.USD_ACCOUNT,
                ),
            ),
        )
    }
}