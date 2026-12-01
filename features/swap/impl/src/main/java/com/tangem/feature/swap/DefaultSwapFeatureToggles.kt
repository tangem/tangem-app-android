package com.tangem.feature.swap

import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.features.swap.SwapFeatureToggles
import javax.inject.Inject

internal class DefaultSwapFeatureToggles @Inject constructor(
    private val featureTogglesManager: FeatureTogglesManager,
) : SwapFeatureToggles {

    override val isTronClientEnergyEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(
            toggle = FeatureToggles.TWI_1858_TRON_CLIENT_ENERGY_ENABLED,
        )

    override val isTronLowerFeeTypeEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(
            toggle = FeatureToggles.AND_17201_TRON_LOWER_FEE_TYPE_ENABLED,
        )

    override val isSolanaGaslessEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(
            toggle = FeatureToggles.AND_18247_SOLANA_GASLESS_ENABLED,
        )

    override val isSolanaGaslessRentEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(
            toggle = FeatureToggles.AND_19141_SOLANA_GASLESS_RENT_ENABLED,
        )

    override val isSolanaGaslessMinSwapAmountEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(
            toggle = FeatureToggles.TWI_1984_SOLANA_GASLESS_MIN_SWAP_AMOUNT_ENABLED,
        )

    override val isSwapFromAmountBeforeToEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(
            toggle = FeatureToggles.AND_19147_SWAP_FROM_AMOUNT_BEFORE_TO_ENABLED,
        )

    override val isSwapLiquidityImpactEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(
            toggle = FeatureToggles.AND_19148_SWAP_LIQUIDITY_IMPACT_ENABLED,
        )

    override val isMaxFeeCoverageEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(
            toggle = FeatureToggles.AND_20016_SWAP_MAX_FEE_COVERAGE_ENABLED,
        )
}