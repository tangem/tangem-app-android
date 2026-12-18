package com.tangem.features.allservices.impl.entries

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.avatar.TangemAvatar
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.features.allservices.impl.entries.model.PacksEntryModel
import com.tangem.features.allservices.impl.ui.AllServicesEntryIcon
import com.tangem.features.allservices.impl.ui.AllServicesEntryRow
import kotlinx.coroutines.flow.StateFlow

internal class PacksEntry(
    context: AppComponentContext,
) : AllServicesEntryComponent(context = context, key = KEY) {

    private val model: PacksEntryModel = getOrCreateModel()

    override val isVisible: StateFlow<Boolean> = model.isVisible

    @Composable
    override fun Content(modifier: Modifier) {
        AllServicesEntryRow(
            title = resourceReference(R.string.all_services_packs_title),
            subtitle = resourceReference(R.string.all_services_packs_subtitle),
            badge = resourceReference(R.string.common_new),
            onClick = model::onClick,
            modifier = modifier,
            icon = {
                AllServicesEntryIcon(
                    state = TangemAvatar.UiState.Account(kind = TangemAvatar.AccountKind.Gacha),
                )
            },
        )
    }

    companion object {
        const val KEY = "packs"
    }
}