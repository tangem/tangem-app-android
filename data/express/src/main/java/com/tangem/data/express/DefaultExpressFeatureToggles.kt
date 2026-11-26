package com.tangem.data.express

import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.domain.express.ExpressFeatureToggles
import javax.inject.Inject

internal class DefaultExpressFeatureToggles @Inject constructor(
    private val featureTogglesManager: FeatureTogglesManager,
) : ExpressFeatureToggles {

    override val isExchangeSentResendEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19943_EXCHANGE_SENT_RESEND_ENABLED)
}