package com.tangem.features.tangempay.tiers.select

import androidx.compose.runtime.Immutable
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.extensions.TextReference
import kotlinx.collections.immutable.ImmutableList

@Immutable
internal data class TangemPaySelectPlanUM(
    val topBarTitle: TextReference,
    val plans: ImmutableList<PlanUM>,
    val selectedIndex: Int,
    val onPlanSelected: (Int) -> Unit,
    val onBackClick: () -> Unit,
    val onCloseClick: () -> Unit,
    val onLinkClick: (url: String) -> Unit,
    val content: Content,
    val compare: ComparePlans? = null,
) {

    @Immutable
    data class PlanUM(
        val name: TextReference,
        val imageUrl: String?,
        val points: ImmutableList<PointUM>,
    )

    @Immutable
    data class ComparePlans(
        val attributes: ImmutableList<TextReference>,
        val plans: ImmutableList<Plan>,
        val onDismiss: () -> Unit,
    ) {
        @Immutable
        data class Plan(
            val name: TextReference,
            val values: ImmutableList<TextReference>,
        )
    }

    @Immutable
    data class PointUM(
        val title: TextReference,
        val body: TextReference?,
    )

    @Immutable
    sealed interface Content {

        data object Loading : Content

        data class Error(val onRetryClick: () -> Unit) : Content

        data class Select(
            val isProcessing: Boolean,
            val selectButtonIconEnd: TangemIconUM?,
            val onComparePlansClick: () -> Unit,
            val onSelectClick: () -> Unit,
        ) : Content

        data class Confirm(
            val title: TextReference,
            val points: ImmutableList<PointUM>,
            val confirmButtonText: TextReference,
            val isProcessing: Boolean,
            val onCancelClick: () -> Unit,
            val onConfirmClick: () -> Unit,
        ) : Content
    }
}