package com.tangem.features.earn.impl

import com.tangem.domain.models.earn.EarnProductId
import com.tangem.features.earn.api.EarnEntryStart
import com.tangem.features.earn.product.api.navigation.EarnFinishedTxRoute
import com.tangem.features.earn.product.api.navigation.EarnFlowRoute
import com.tangem.features.earn.product.api.navigation.EarnInfoRoute
import com.tangem.features.earn.product.api.navigation.EarnPickerRoute
import com.tangem.features.earn.product.api.navigation.EarnRoute
import com.tangem.features.earn.product.api.session.EarnFlowAction

internal fun EarnEntryStart.toInitialRoute(
    flowActionOf: (productId: EarnProductId, actionId: String) -> EarnFlowAction?,
): EarnRoute = when (this) {
    is EarnEntryStart.Picker -> EarnPickerRoute(preselected = preselected, shouldRedirectToActive = false)
    is EarnEntryStart.Info -> EarnInfoRoute(productId = productId)
    is EarnEntryStart.Product -> EarnPickerRoute(preselected = productId, shouldRedirectToActive = true)
    is EarnEntryStart.Flow -> flowActionOf(productId, actionId)
        ?.let { action -> EarnFlowRoute(productId = productId, action = action) }
        ?: EarnInfoRoute(productId = productId)
    is EarnEntryStart.FinishedTx -> EarnFinishedTxRoute(transactionId = transactionId)
    EarnEntryStart.Auto -> EarnPickerRoute(preselected = null, shouldRedirectToActive = true)
}