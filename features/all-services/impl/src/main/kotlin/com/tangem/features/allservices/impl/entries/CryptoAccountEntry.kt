package com.tangem.features.allservices.impl.entries

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.ds2.avatar.TangemAvatar
import com.tangem.core.ui.res.generated.assets.il_account_wallet
import com.tangem.features.allservices.impl.R
import com.tangem.features.allservices.impl.entries.model.CryptoAccountEntryModel
import com.tangem.features.allservices.impl.ui.AllServicesEntryIcon
import com.tangem.features.allservices.impl.ui.AllServicesEntryRow
import kotlinx.coroutines.flow.StateFlow

internal class CryptoAccountEntry(
    context: AppComponentContext,
) : AllServicesEntryComponent(context = context, key = KEY) {

    private val model: CryptoAccountEntryModel = getOrCreateModel()

    override val isVisible: StateFlow<Boolean> = model.isVisible

    @Composable
    override fun Content(modifier: Modifier) {
        AllServicesEntryRow(
            title = resourceReference(R.string.common_crypto_account),
            subtitle = resourceReference(R.string.all_services_crypto_account_subtitle),
            onClick = model::onClick,
            modifier = modifier,
            icon = {
                AllServicesEntryIcon(
                    state = TangemAvatar.UiState.Account(
                        imageVector = Icons.il_account_wallet,
                        color = TangemAvatar.FillColor.AzureBlue,
                    ),
                )
            },
        )
    }

    companion object {
        const val KEY = "crypto_account"
    }
}