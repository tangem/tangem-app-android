package com.tangem.features.swap

interface SwapFeatureToggles {
    val isTronClientEnergyEnabled: Boolean
    val isTronLowerFeeTypeEnabled: Boolean
    val isSwapFromAmountBeforeToEnabled: Boolean
    val isSwapLiquidityImpactEnabled: Boolean
    val isMaxFeeCoverageEnabled: Boolean
    val isTronGaslessTransferEnabled: Boolean
}