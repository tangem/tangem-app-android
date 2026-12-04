package com.tangem.features.collectibles.impl.machinedetails.model.transformer

import arrow.core.Either
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.collectibles.models.CollectibleRecentOpening
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.features.collectibles.impl.machinedetails.model.converter.CollectiblesRecentOpeningConverter
import com.tangem.features.collectibles.impl.machinedetails.ui.state.CollectiblesMachineDetailsUM
import com.tangem.utils.transformer.Transformer
import kotlinx.collections.immutable.toImmutableList
import java.time.Instant

internal class CollectiblesRecentOpeningsTransformer(
    private val result: Either<CollectiblesError, List<CollectibleRecentOpening>>,
    private val onReloadClick: () -> Unit,
    private val onOpeningClick: (nftAddress: String) -> Unit,
) : Transformer<CollectiblesMachineDetailsUM> {

    override fun transform(prevState: CollectiblesMachineDetailsUM): CollectiblesMachineDetailsUM {
        if (prevState !is CollectiblesMachineDetailsUM.Content) return prevState

        return prevState.copy(recentOpenings = transformRecentOpenings())
    }

    private fun transformRecentOpenings(): CollectiblesMachineDetailsUM.RecentOpeningsUM {
        val openings = result.getOrNull()
        // A machine always has openings, so an empty list is not a state the backend is expected to serve
        if (openings.isNullOrEmpty()) {
            return CollectiblesMachineDetailsUM.RecentOpeningsUM.Error(
                message = resourceReference(R.string.collectibles_machine_recent_openings_load_error),
                onReloadClick = onReloadClick,
            )
        }

        val converter = CollectiblesRecentOpeningConverter(now = Instant.now(), onOpeningClick = onOpeningClick)
        return CollectiblesMachineDetailsUM.RecentOpeningsUM.Content(
            items = openings.map(converter::convert).toImmutableList(),
        )
    }
}