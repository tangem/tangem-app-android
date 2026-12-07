package com.tangem.features.earn.product.api.navigation

import com.tangem.core.navigation.Route
import com.tangem.domain.models.earn.EarnProductId
import com.tangem.features.earn.product.api.session.EarnFlowAction

sealed interface EarnRoute : Route

data class EarnPickerRoute(
    val preselected: EarnProductId? = null,
    val shouldRedirectToActive: Boolean = false,
) : EarnRoute

/** @property isAfterDeposit opened right after a deposit: the provider may not report the new position yet */
data class EarnInfoRoute(val productId: EarnProductId, val isAfterDeposit: Boolean = false) : EarnRoute

data class EarnFlowRoute(
    val productId: EarnProductId,
    val action: EarnFlowAction,
    val opener: EarnFlowOpener? = null,
) : EarnRoute

data class EarnFinishedTxRoute(val transactionId: String) : EarnRoute

enum class EarnFlowOpener { YieldPicker, InfoScreen }