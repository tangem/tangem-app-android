package com.tangem.features.collectibles.impl.machinedetails.ui.state

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import com.tangem.core.ui.ds2.badge.TangemBadgeUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.res.TangemTheme
import kotlinx.collections.immutable.ImmutableList

@Immutable
internal sealed interface CollectiblesMachineDetailsUM {

    val onCloseClick: () -> Unit

    data class Loading(override val onCloseClick: () -> Unit) : CollectiblesMachineDetailsUM

    data class Content(
        override val onCloseClick: () -> Unit,
        val title: TextReference,
        val imageUrl: String?,
        val tiers: ImmutableList<TierUM>,
        val details: ImmutableList<DetailUM>,
        val prizePool: PrizePoolUM,
        val footer: FooterUM,
        val recentOpenings: RecentOpeningsUM = RecentOpeningsUM.Hidden,
    ) : CollectiblesMachineDetailsUM

    /** @property isReloading a retry is in flight; the error stays with a spinner in its button */
    data class Error(
        override val onCloseClick: () -> Unit,
        val message: TextReference,
        val onReloadClick: () -> Unit,
        val isReloading: Boolean = false,
    ) : CollectiblesMachineDetailsUM

    /**
     * One rarity tier of the pack.
     *
     * @property odds value range and drop chance as one line, e.g. `$15-$40 · 80%`
     */
    data class TierUM(
        val id: String,
        val name: TextReference,
        val accent: Accent,
        val odds: TextReference,
    ) {

        /** Tier colour as a design-system role; resolved to a token in composition. */
        enum class Accent {
            Neutral, Green, Blue, Violet;

            @ReadOnlyComposable
            @Composable
            fun toColor(): Color = when (this) {
                Neutral -> TangemTheme.colors3.bg.accent.neutral
                Green -> TangemTheme.colors3.bg.accent.green
                Blue -> TangemTheme.colors3.bg.accent.blue
                Violet -> TangemTheme.colors3.bg.accent.violet
            }
        }
    }

    @Immutable
    sealed interface RecentOpeningsUM {

        /** The block is toggled off, or its load has not started yet */
        data object Hidden : RecentOpeningsUM

        data object Loading : RecentOpeningsUM

        data class Content(val items: ImmutableList<RecentOpeningUM>) : RecentOpeningsUM

        data class Error(val message: TextReference, val onReloadClick: () -> Unit) : RecentOpeningsUM
    }

    /**
     * A collectible someone has just pulled from this pack.
     *
     * @property owner who opened the pack, e.g. `by DcKw9...aF90`
     * @property value the collectible's value, tinted by its tier
     * @property openedAgo how long ago the pack was opened, e.g. `24s ago`
     */
    data class RecentOpeningUM(
        val id: String,
        val imageUrl: String?,
        val title: TextReference,
        val owner: TextReference,
        val value: TangemBadgeUM,
        val openedAgo: TextReference,
        val onClick: () -> Unit,
    )

    data class DetailUM(val id: String, val label: TextReference, val value: TextReference)

    @Immutable
    sealed interface PrizePoolUM {

        data object Loading : PrizePoolUM

        /**
         * @property rows collectibles laid out two per row; a row is one item of the screen's lazy list
         * @property nextPage footer of the list: nothing, a loader or a retry for the page that failed
         */
        data class Content(
            val rows: ImmutableList<PrizeRowUM>,
            val nextPage: NextPageUM,
        ) : PrizePoolUM

        /** @property isReloading a retry is in flight; the error stays with a spinner in its button */
        data class Error(
            val message: TextReference,
            val onReloadClick: () -> Unit,
            val isReloading: Boolean = false,
        ) : PrizePoolUM
    }

    @Immutable
    sealed interface NextPageUM {

        data object Idle : NextPageUM

        data object Loading : NextPageUM

        data class Error(val message: TextReference, val onRetryClick: () -> Unit) : NextPageUM
    }

    /** @property id id of the first collectible in the row — the row's stable identity as a list item */
    data class PrizeRowUM(val id: String, val prizes: ImmutableList<PrizeUM>)

    data class PrizeUM(
        val id: String,
        val imageUrl: String?,
        val grade: TextReference?,
        val title: TextReference,
        val value: TextReference,
        val onClick: () -> Unit,
    )

    data class FooterUM(
        val isTurboEnabled: Boolean,
        val onTurboCheckedChange: (Boolean) -> Unit,
        val onTurboInfoClick: () -> Unit,
        val expectedValue: TextReference,
        val buyButton: BuyButtonUM,
        val onBuyClick: () -> Unit,
    )

    data class BuyButtonUM(
        val textRef: TextReference,
        val isEnabled: Boolean,
        val isLoading: Boolean,
    )
}