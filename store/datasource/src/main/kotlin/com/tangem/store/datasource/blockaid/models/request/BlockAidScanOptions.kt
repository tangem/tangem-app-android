package com.tangem.store.datasource.blockaid.models.request

import kotlinx.serialization.Serializable

@Serializable
enum class BlockAidScanOptions(val value: String) {
    Simulation("simulation"),
    Validation("validation"),
    GasEstimation("gas_estimation"),
}