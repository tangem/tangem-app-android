package com.tangem.features.polymarket.impl.onboarding.model

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.polymarket.model.PolymarketWalletStatus
import com.tangem.features.polymarket.impl.onboarding.ui.state.PolymarketOnboardingUM

/** Builds the gate's action states around the handlers they share, leaving the model only the action itself. */
@Suppress("LongParameterList")
internal class PolymarketOnboardingUMFactory(
    private val onPolymarketTermsClick: () -> Unit,
    private val onTangemTermsClick: () -> Unit,
    private val onRegionRestrictionsDismiss: () -> Unit,
    private val onFastTradingToggle: (Boolean) -> Unit,
    private val onFastTradingFaqShown: (Boolean) -> Unit,
    private val isFastTradingOffered: () -> Boolean,
) {

    fun welcome(
        onActionClick: () -> Unit,
        actionButtonText: TextReference = resourceReference(R.string.prediction_onboarding_start_button),
    ) = PolymarketOnboardingUM.Welcome(
        isInProgress = false,
        actionButtonText = actionButtonText,
        onActionClick = onActionClick,
        onPolymarketTermsClick = onPolymarketTermsClick,
        onTangemTermsClick = onTangemTermsClick,
        isRegionRestrictionsShown = false,
        onRegionRestrictionsDismiss = onRegionRestrictionsDismiss,
        fastTrading = PolymarketOnboardingUM.FastTrading(
            isEnabled = true,
            onToggle = onFastTradingToggle,
            isFaqShown = false,
            onInfoClick = { onFastTradingFaqShown(true) },
            onFaqDismiss = { onFastTradingFaqShown(false) },
        ).takeIf { isFastTradingOffered() },
    )

    fun reconnect(onActionClick: () -> Unit) = PolymarketOnboardingUM.Reconnect(
        isInProgress = false,
        actionButtonText = resourceReference(R.string.prediction_onboarding_reconnect_button),
        onActionClick = onActionClick,
        onPolymarketTermsClick = onPolymarketTermsClick,
        onTangemTermsClick = onTangemTermsClick,
    )

    /** A user whose account is already part-built is resuming rather than starting. */
    fun startButtonText(status: PolymarketWalletStatus): TextReference = when (status) {
        PolymarketWalletStatus.NOT_CREATED -> resourceReference(R.string.prediction_onboarding_start_button)
        else -> resourceReference(R.string.common_continue)
    }
}