package com.tangem.features.collectibles.impl.machinedetails.ui.preview

import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.badge.TangemBadgeUM
import com.tangem.core.ui.extensions.stringReference
import com.tangem.features.collectibles.impl.machinedetails.ui.state.CollectiblesMachineDetailsUM
import kotlinx.collections.immutable.persistentListOf

internal object CollectiblesRecentOpeningsPreviewData {

    val recentOpenings = persistentListOf(
        opening(
            nftAddress = "HHvHqr5FPX6c66wZ3EnDmVz1w7NoJjE1SrEWGj3up3Er",
            title = "1999 #13 MUK-HOLO PSA 9 POKEMON",
            value = "$228",
            status = TangemBadge.Status.Info,
            openedAgo = "24s ago",
        ),
        opening(
            nftAddress = "3xYi4gjZ8HKp8N2yEHiYKjVrTKX3K9KcC33qYxWzbDFZ",
            title = "2002 Pokemon Neo Destiny Unown T",
            value = "$42",
            status = TangemBadge.Status.Success,
            openedAgo = "1m ago",
        ),
        opening(
            nftAddress = "4ycYswb95r1CXx7PvrtXMAfGTXktAUAe2Q7KUNXMhE6p",
            title = "2026 Pokemon Mega Evolution Prom",
            value = "$82",
            status = TangemBadge.Status.Success,
            openedAgo = "3m ago",
        ),
    )

    val singleOpening = persistentListOf(recentOpenings.first())

    private fun opening(
        nftAddress: String,
        title: String,
        value: String,
        status: TangemBadge.Status,
        openedAgo: String,
    ) = CollectiblesMachineDetailsUM.RecentOpeningUM(
        id = nftAddress,
        imageUrl = "[REDACTED_ENV_URL]",
        title = stringReference(title),
        owner = stringReference("by DcKw9...aF90"),
        value = TangemBadgeUM(text = stringReference(value), status = status, size = TangemBadge.Size.X4),
        openedAgo = stringReference(openedAgo),
        onClick = {},
    )
}