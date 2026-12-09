package com.tangem.features.moneyaccount.main.ui.state

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList

internal data class MoneyAccountTermsUM(
    val termsDocuments: ImmutableList<TermsDocumentUM>,
    val isAgreeInProgress: Boolean,
    val onProviderClick: () -> Unit,
    val onAgreeClick: () -> Unit,
    val onDismiss: () -> Unit,
) {

    @Immutable
    data class TermsDocumentUM(
        val id: String,
        val name: String,
        val onClick: () -> Unit,
    )
}