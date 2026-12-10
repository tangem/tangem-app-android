package com.tangem.features.feed.earn.earntype.intro

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_arrow_refresh_20
import com.tangem.core.ui.res.generated.icons.ic_banknote_wave_20
import com.tangem.core.ui.res.generated.icons.ic_clock_20
import com.tangem.core.ui.res.generated.icons.ic_percent_backward_20
import com.tangem.core.ui.res.generated.icons.ic_shield_checkmark_20
import com.tangem.domain.models.earn.PreselectedEarnType
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Immutable
internal data class EarnTypeIntroUM(
    val type: PreselectedEarnType,
    val title: TextReference,
    val subtitle: TextReference,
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

internal fun earnTypeIntroUM(type: PreselectedEarnType): EarnTypeIntroUM = when (type) {
    PreselectedEarnType.Staking -> EarnTypeIntroUM(
        type = type,
        title = resourceReference(R.string.common_staking),
        subtitle = resourceReference(R.string.all_services_staking_intro_subtitle),
        points = persistentListOf(
            point(
                id = "rewards",
                icon = Icons.ic_percent_backward_20,
                lead = R.string.all_services_staking_intro_rewards_title,
                description = R.string.all_services_staking_intro_rewards_description,
            ),
            point(
                id = "custody",
                icon = Icons.ic_shield_checkmark_20,
                lead = R.string.all_services_earn_intro_custody_title,
                description = R.string.all_services_staking_intro_custody_description,
            ),
            point(
                id = "unstake",
                icon = Icons.ic_clock_20,
                lead = R.string.all_services_staking_intro_unstake_title,
                description = R.string.all_services_staking_intro_unstake_description,
            ),
        ),
    )
    PreselectedEarnType.Yield -> EarnTypeIntroUM(
        type = type,
        title = resourceReference(R.string.common_yield_mode),
        subtitle = resourceReference(R.string.all_services_yield_mode_intro_subtitle),
        points = persistentListOf(
            point(
                id = "interest",
                icon = Icons.ic_banknote_wave_20,
                lead = R.string.all_services_yield_mode_intro_interest_title,
                description = R.string.all_services_yield_mode_intro_interest_description,
            ),
            point(
                id = "custody",
                icon = Icons.ic_shield_checkmark_20,
                lead = R.string.all_services_earn_intro_custody_title,
                description = R.string.all_services_yield_mode_intro_custody_description,
            ),
            point(
                id = "liquidity",
                icon = Icons.ic_arrow_refresh_20,
                lead = R.string.all_services_yield_mode_intro_liquidity_title,
                description = R.string.all_services_yield_mode_intro_liquidity_description,
            ),
        ),
    )
}

private fun point(id: String, icon: ImageVector, lead: Int, description: Int) = EarnTypeIntroUM.PointUM(
    id = id,
    icon = icon,
    lead = resourceReference(lead),
    description = resourceReference(description),
)