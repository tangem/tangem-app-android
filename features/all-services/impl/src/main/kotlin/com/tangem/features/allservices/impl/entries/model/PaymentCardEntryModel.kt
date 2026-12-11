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

/** Opens Tangem Pay onboarding, which settles the wallet itself on Get card. */
@ModelScoped
internal class PaymentCardEntryModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val router: Router,
    private val analyticsSender: AllServicesAnalyticsSender,
) : Model() {

    fun onClick() {
        analyticsSender.itemClicked(AllServicesAnalyticsEvent.Item.PaymentAccount)
        router.openService(
            TangemPayOnboardingFeatureEntry.TangemPayOnboarding(
                mode = TangemPayOnboardingFeatureEntry.TangemPayOnboarding.Mode.FromAllServices(
                    item = TangemPayAllServicesItem.PAYMENT_CARD,
                ),
            ),
        )
    }
}