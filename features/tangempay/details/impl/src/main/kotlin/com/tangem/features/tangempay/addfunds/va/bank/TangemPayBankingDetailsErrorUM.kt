@file:RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")

package com.tangem.features.tangempay.addfunds.va.bank

import androidx.compose.runtime.Immutable
import com.tangem.utils.annotations.RemoveWithToggle

/**
 * UI state for the "couldn't load banking details" bottom sheet (VA MVP0, TWI-1638).
 *
 * @property isRetryLoading whether the "Try again" button shows a loader while the payment account status
 * is being re-fetched. While `true` both actions are disabled.
 */
@Immutable
internal data class TangemPayBankingDetailsErrorUM(
    val isRetryLoading: Boolean,
    val onRetryClick: () -> Unit,
    val onContactSupportClick: () -> Unit,
    val onDismiss: () -> Unit,
)