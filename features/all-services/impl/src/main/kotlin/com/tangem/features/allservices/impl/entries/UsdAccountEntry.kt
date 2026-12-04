package com.tangem.features.allservices.impl.entries

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.ds2.avatar.TangemAvatar
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.features.allservices.impl.R
import com.tangem.features.allservices.impl.entries.model.UsdAccountEntryModel
import com.tangem.features.allservices.impl.ui.AllServicesEntryIcon
import com.tangem.features.allservices.impl.ui.AllServicesEntryRow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

internal class UsdAccountEntry(
    context: AppComponentContext,
) : AllServicesEntryComponent(context = context, key = KEY) {

    private val model: UsdAccountEntryModel = getOrCreateModel()

    override val isVisible: StateFlow<Boolean> = MutableStateFlow(true)

    @Composable
    override fun Content(modifier: Modifier) {
        AllServicesEntryRow(
            title = resourceReference(R.string.money_account_main_name),
            subtitle = resourceReference(R.string.all_services_usd_account_subtitle),
            onClick = model::onClick,
            modifier = modifier,
            icon = {
                AllServicesEntryIcon(state = TangemAvatar.UiState.Account(kind = TangemAvatar.AccountKind.Money))
            },
        )
    }

    companion object {
        const val KEY = "usd_account"
    }
}