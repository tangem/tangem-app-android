package com.tangem.features.swap

interface SwapFeatureToggles {
    val isTronClientEnergyEnabled: Boolean
    val isTronLowerFeeTypeEnabled: Boolean
    val isSolanaGaslessEnabled: Boolean
    val isSolanaGaslessRentEnabled: Boolean
    val isSolanaGaslessMinSwapAmountEnabled: Boolean
    val isSwapFromAmountBeforeToEnabled: Boolean
    val isSwapLiquidityImpactEnabled: Boolean
    val isMaxFeeCoverageEnabled: Boolean
}