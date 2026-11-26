package com.tangem.features.allservices.impl.entries

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.generated.assets.il_card_visa
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.features.allservices.impl.R
import com.tangem.features.allservices.impl.entries.model.PaymentCardEntryModel
import com.tangem.features.allservices.impl.ui.AllServicesEntryRow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

internal class PaymentCardEntry(
    context: AppComponentContext,
) : AllServicesEntryComponent(context = context, key = KEY) {

    private val model: PaymentCardEntryModel = getOrCreateModel()

    override val isVisible: StateFlow<Boolean> = MutableStateFlow(true)

    @Composable
    override fun Content(modifier: Modifier) {
        AllServicesEntryRow(
            title = resourceReference(R.string.all_services_payment_card_title),
            subtitle = resourceReference(R.string.all_services_payment_card_subtitle),
            onClick = model::onClick,
            modifier = modifier,
            icon = {
                Image(
                    imageVector = Icons.il_card_visa,
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                )
            },
        )
    }

    companion object {
        const val KEY = "payment_card"
    }
}