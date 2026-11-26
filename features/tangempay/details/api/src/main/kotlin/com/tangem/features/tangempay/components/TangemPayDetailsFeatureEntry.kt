package com.tangem.features.tangempay.components

import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.tangempay.TangemPayDetailsInitialRoute

data class TangemPayDetailsFeatureEntry(
    val status: AccountStatus.Payment,
    val initialRoute: TangemPayDetailsInitialRoute = TangemPayDetailsInitialRoute.ACCOUNT_DETAILS,
    val isOpenedFromKycPush: Boolean = false,
) : FeatureEntry