package com.tangem.tap.common.analytics

import com.tangem.core.abtests.manager.ABTestsUser
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.hashedStringValue

internal fun UserWallet.toABTestsUser(): ABTestsUser = when (this) {
    is UserWallet.Cold -> ABTestsUser(
        userId = walletId.hashedStringValue,
        batch = scanResponse.card.batchId,
        productType = scanResponse.productType.name,
        firmware = scanResponse.card.firmwareVersion.stringValue,
    )
    is UserWallet.Hot -> ABTestsUser(
        userId = walletId.hashedStringValue,
        batch = null,
        productType = AnalyticsParam.ProductType.MobileWallet.value,
        firmware = null,
    )
}