package com.tangem.domain.swap

object SwapProviderGaslessPolicy {

    /**
     * The provider's swap contract reverts with "Invalid from" unless `msg.sender == tx.origin`,
     * which the gasless relayer breaks ([REDACTED_TASK_KEY]).
     */
    private val EOA_CALLER_ONLY_PROVIDER_IDS = setOf("swapkit")

    fun isRelayedSwapSupported(providerId: String): Boolean = providerId !in EOA_CALLER_ONLY_PROVIDER_IDS
}