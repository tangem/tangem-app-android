package com.tangem.features.allservices.impl.intro

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.generated.assets.il_account_cryptocurrencies
import com.tangem.core.ui.res.generated.assets.il_account_real_world_assets
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_arrow_refresh_20
import com.tangem.core.ui.res.generated.icons.ic_chart_ascending_20
import com.tangem.core.ui.res.generated.icons.ic_clock_20
import com.tangem.core.ui.res.generated.icons.ic_document_20
import com.tangem.core.ui.res.generated.icons.ic_search_20
import com.tangem.features.allservices.impl.R
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import com.tangem.core.res.R as CoreResR

@Immutable
internal data class AllServicesIntroUM(
    @DrawableRes val heroResId: Int,
    val title: TextReference,
    val subtitle: TextReference?,
    val points: ImmutableList<PointUM>,
) {

    @Immutable
    data class PointUM(
        val id: String,
        val icon: ImageVector,
        val lead: TextReference,
        val description: TextReference,
    )
}

internal val AllServicesMarket.illustration: ImageVector
    get() = when (this) {
        AllServicesMarket.Crypto -> Icons.il_account_cryptocurrencies
        AllServicesMarket.RealWorldAssets -> Icons.il_account_real_world_assets
    }

internal val AllServicesMarket.title: TextReference
    get() = when (this) {
        AllServicesMarket.Crypto -> resourceReference(CoreResR.string.all_services_cryptocurrencies_title)
        AllServicesMarket.RealWorldAssets -> resourceReference(CoreResR.string.all_services_rwa_title)
    }

internal fun allServicesIntroUM(market: AllServicesMarket): AllServicesIntroUM = when (market) {
    AllServicesMarket.Crypto -> AllServicesIntroUM(
        heroResId = R.drawable.ill_all_services_crypto_intro_hero,
        title = market.title,
        subtitle = resourceReference(CoreResR.string.all_services_crypto_intro_subtitle_google_pay),
        points = persistentListOf(
            point(
                id = "rate",
                icon = Icons.ic_chart_ascending_20,
                lead = CoreResR.string.all_services_crypto_intro_rate_title,
                description = CoreResR.string.all_services_crypto_intro_rate_description,
            ),
            point(
                id = "bitcoin",
                icon = Icons.ic_arrow_refresh_20,
                lead = CoreResR.string.all_services_crypto_intro_bitcoin_title,
                description = CoreResR.string.all_services_crypto_intro_bitcoin_description,
            ),
            point(
                id = "news",
                icon = Icons.ic_document_20,
                lead = CoreResR.string.all_services_crypto_intro_news_title,
                description = CoreResR.string.all_services_crypto_intro_news_description,
            ),
        ),
    )
    AllServicesMarket.RealWorldAssets -> AllServicesIntroUM(
        heroResId = R.drawable.ill_all_services_rwa_intro_hero,
        title = market.title,
        subtitle = resourceReference(CoreResR.string.all_services_rwa_intro_subtitle),
        points = persistentListOf(
            point(
                id = "discovery",
                icon = Icons.ic_search_20,
                lead = CoreResR.string.all_services_rwa_intro_discovery_title,
                description = CoreResR.string.all_services_rwa_intro_discovery_description,
            ),
            point(
                id = "hours",
                icon = Icons.ic_clock_20,
                lead = CoreResR.string.all_services_rwa_intro_hours_title,
                description = CoreResR.string.all_services_rwa_intro_hours_description,
            ),
            point(
                id = "prices",
                icon = Icons.ic_chart_ascending_20,
                lead = CoreResR.string.all_services_rwa_intro_prices_title,
                description = CoreResR.string.all_services_rwa_intro_prices_description,
            ),
        ),
    )
}

private fun point(id: String, icon: ImageVector, lead: Int, description: Int) = AllServicesIntroUM.PointUM(
    id = id,
    icon = icon,
    lead = resourceReference(lead),
    description = resourceReference(description),
)