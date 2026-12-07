package com.tangem.features.allservices.impl.entries

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.ds2.avatar.TangemAvatar
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.features.allservices.impl.R
import com.tangem.features.allservices.impl.entries.model.MarketEntryModel
import com.tangem.features.allservices.impl.intro.AllServicesMarket
import com.tangem.features.allservices.impl.intro.illustration
import com.tangem.features.allservices.impl.intro.title
import com.tangem.features.allservices.impl.ui.AllServicesEntryIcon
import com.tangem.features.allservices.impl.ui.AllServicesEntryRow
import kotlinx.coroutines.flow.StateFlow

/** A row that opens a market section of the shtorka, after its intro. */
internal class MarketEntry(
    context: AppComponentContext,
    private val market: AllServicesMarket,
) : AllServicesEntryComponent(context = context, key = key(market)) {

    private val model: MarketEntryModel = getOrCreateModel(params = market)

    override val isVisible: StateFlow<Boolean> = model.isVisible

    @Composable
    override fun Content(modifier: Modifier) {
        val subtitle = when (market) {
            AllServicesMarket.Crypto -> resourceReference(R.string.all_services_cryptocurrencies_subtitle)
            AllServicesMarket.RealWorldAssets -> resourceReference(R.string.all_services_rwa_subtitle)
        }
        AllServicesEntryRow(
            title = market.title,
            subtitle = subtitle,
            onClick = model::onClick,
            modifier = modifier,
            icon = {
                AllServicesEntryIcon(
                    state = TangemAvatar.UiState.Account(
                        imageVector = market.illustration,
                        color = TangemAvatar.FillColor.CandyGrapeFizz,
                    ),
                )
            },
        )
    }

    companion object {
        fun key(market: AllServicesMarket): String = when (market) {
            AllServicesMarket.Crypto -> "cryptocurrencies"
            AllServicesMarket.RealWorldAssets -> "real_world_assets"
        }
    }
}