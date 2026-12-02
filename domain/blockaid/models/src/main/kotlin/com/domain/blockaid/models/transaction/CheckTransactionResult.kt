package com.domain.blockaid.models.transaction

/**
 * Result of BlockAid's transaction check
 */
data class CheckTransactionResult(
    val validation: ValidationResult,
    val description: String? = null,
    val simulation: SimulationResult,
    val classification: String? = null,
)