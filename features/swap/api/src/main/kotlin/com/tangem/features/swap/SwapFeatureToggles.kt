package com.tangem.features.swap

interface SwapFeatureToggles {
    val isTronClientEnergyEnabled: Boolean
    val isTronLowerFeeTypeEnabled: Boolean
    val isMaxFeeCoverageEnabled: Boolean
    val isTronGaslessTransferEnabled: Boolean
}