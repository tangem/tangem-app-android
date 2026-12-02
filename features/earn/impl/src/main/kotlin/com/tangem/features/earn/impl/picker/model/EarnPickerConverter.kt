package com.tangem.features.earn.impl.picker.model

import com.tangem.core.res.R
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.badge.TangemBadgeUM
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.models.earn.EarnProductId
import com.tangem.features.earn.api.EarnFeatureToggles
import com.tangem.features.earn.impl.overview.EarnProductsRegistry
import com.tangem.features.earn.impl.picker.ui.state.EarnBenefitUM
import com.tangem.features.earn.impl.picker.ui.state.EarnPickerTab
import com.tangem.features.earn.impl.picker.ui.state.EarnPickerUM
import com.tangem.features.earn.impl.picker.ui.state.EarnPickerUM.ContentUM
import com.tangem.features.earn.impl.picker.ui.state.EarnProductCardUM
import com.tangem.features.earn.impl.ui.toBadge
import com.tangem.features.earn.impl.ui.toIncentiveUM
import com.tangem.features.earn.product.api.product.EarnProduct
import com.tangem.features.earn.product.api.product.EarnProductState
import com.tangem.features.earn.product.api.product.EarnProductSummary
import com.tangem.features.earn.product.api.product.EarnTextBlock
import com.tangem.features.earn.product.api.product.toUM
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import java.math.BigDecimal
import javax.inject.Inject

internal class EarnPickerConverter @Inject constructor(
    private val registry: EarnProductsRegistry,
    private val cta: EarnPickerCta,
    private val toggles: EarnFeatureToggles,
) {

    fun initial(intents: EarnPickerClickIntents): EarnPickerUM = placeholder(ContentUM.Loading, intents)

    fun unavailable(intents: EarnPickerClickIntents): EarnPickerUM =
        placeholder(ContentUM.Unavailable(onRetryClick = intents::onOverviewRetryClick), intents)

    @Suppress("LongParameterList")
    fun convert(
        product: EarnProduct,
        state: EarnProductState,
        summaries: List<EarnProductSummary>,
        selectedId: EarnProductId,
        ethBalance: BigDecimal?,
        capacity: EarnPickerDepositCapacity,
        intents: EarnPickerClickIntents,
    ): EarnPickerUM {
        val button = cta.resolve(
            state = state,
            ethBalance = ethBalance,
            capacity = capacity,
            onActionClick = { intents.onActionClick(selectedId, it) },
            onBlocked = intents::onBlockedClick,
            onAddFunds = intents::onAddFundsClick,
        )

        val isCardsLayout = toggles.isGauntletVaultEnabled
        val content = content(
            selectedId = selectedId,
            state = state,
            intents = intents,
            isCardsLayout = isCardsLayout,
        )
        return EarnPickerUM(
            title = resourceReference(R.string.earn_yield_picker_title),
            subtitle = resourceReference(R.string.earn_yield_picker_subtitle),
            barTitle = summaries.firstOrNull { it.productId == selectedId }?.title ?: product.title,
            products = products(
                summaries = summaries,
                selectedId = selectedId,
                intents = intents,
                isCardsLayout = isCardsLayout,
                isSelectedIncentivised = (content as? ContentUM.Ready)?.incentive != null,
            ),
            content = content,
            cta = button,
            onClose = intents::onCloseClick,
            isCardsLayout = isCardsLayout,
        )
    }

    private fun placeholder(content: ContentUM, intents: EarnPickerClickIntents): EarnPickerUM {
        val button = cta.resolve(
            state = EarnProductState.Loading,
            ethBalance = null,
            capacity = EarnPickerDepositCapacity.Unknown,
            onActionClick = {},
            onBlocked = {},
            onAddFunds = {},
        )

        return EarnPickerUM(
            title = resourceReference(R.string.earn_yield_picker_title),
            subtitle = resourceReference(R.string.earn_yield_picker_subtitle),
            barTitle = resourceReference(R.string.earn_yield_picker_title),
            products = persistentListOf(),
            content = content,
            cta = button,
            onClose = intents::onCloseClick,
        )
    }

    private fun products(
        summaries: List<EarnProductSummary>,
        selectedId: EarnProductId,
        intents: EarnPickerClickIntents,
        isCardsLayout: Boolean,
        isSelectedIncentivised: Boolean,
    ): ImmutableList<EarnProductCardUM> {
        return summaries.mapNotNull { summary ->
            val product = registry.find(summary.productId) ?: return@mapNotNull null
            val isSelected = summary.productId == selectedId
            val title = summary.title ?: product.title
            if (isCardsLayout) {
                EarnProductCardUM(
                    id = summary.productId.value,
                    title = summary.card?.label ?: title,
                    rate = summary.rateText,
                    isSelected = isSelected,
                    onClick = { intents.onProductClick(summary.productId) },
                    badges = listOfNotNull(
                        summary.risk?.toBadge(lowStatus = TangemBadge.Status.Info),
                        summary.card?.withdrawals?.let { TangemBadgeUM(text = it, size = TangemBadge.Size.X4) },
                    ).toImmutableList(),
                    isIncentivised = isSelected && isSelectedIncentivised,
                )
            } else {
                EarnProductCardUM(
                    id = summary.productId.value,
                    title = title,
                    rate = summary.rateText,
                    isSelected = isSelected,
                    onClick = { intents.onProductClick(summary.productId) },
                )
            }
        }.toImmutableList()
    }

    private fun content(
        selectedId: EarnProductId,
        state: EarnProductState,
        intents: EarnPickerClickIntents,
        isCardsLayout: Boolean,
    ): ContentUM {
        return when (state) {
            EarnProductState.Loading -> ContentUM.Loading
            EarnProductState.Unavailable -> ContentUM.Unavailable(onRetryClick = { intents.onRetryClick(selectedId) })
            is EarnProductState.Ready -> {
                val isDescriptionInDetails = isCardsLayout && state.details.isNotEmpty()
                ContentUM.Ready(
                    description = state.description.takeUnless { isDescriptionInDetails },
                    incentive = state.incentiveRate.toIncentiveUM(onClick = intents::onIncentiveClick),
                    sections = EarnPickerTab.entries.filter { it.isAvailableIn(state) }.toImmutableList(),
                    benefits = state.benefits.map { block -> block.toBenefitUM() }.toImmutableList(),
                    details = state.details.map { row ->
                        row.toUM(
                            onInfoClick = { info -> intents.onInfoClick(info, row.kind) },
                            onLinkClick = { url -> intents.onLinkClick(url, row.kind) },
                        )
                    }.toImmutableList(),
                    onTabClick = intents::onTabClick,
                    detailsDescription = state.description.takeIf { isDescriptionInDetails },
                )
            }
        }
    }

    private fun EarnTextBlock.toBenefitUM() = EarnBenefitUM(icon = icon, title = title, description = description)

    private fun EarnPickerTab.isAvailableIn(state: EarnProductState.Ready): Boolean = when (this) {
        EarnPickerTab.Calculator -> state.projection != null
        EarnPickerTab.Benefits -> state.benefits.isNotEmpty()
        EarnPickerTab.Details -> state.details.isNotEmpty()
    }
}