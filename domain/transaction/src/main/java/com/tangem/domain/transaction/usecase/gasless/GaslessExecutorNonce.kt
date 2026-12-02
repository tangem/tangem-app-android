package com.tangem.domain.transaction.usecase.gasless

import com.tangem.blockchain.blockchains.ethereum.EthereumWalletManager
import com.tangem.blockchain.blockchains.ethereum.gasless.EthereumGaslessDataProvider
import com.tangem.blockchain.extensions.Result
import java.math.BigInteger

private const val HEX_PREFIX = "0x"
private const val EIP7702_DELEGATION_PREFIX = "ef0100"
private const val ADDRESS_HEX_LENGTH = 40

internal suspend fun EthereumGaslessDataProvider.readGaslessExecutorNonce(address: String): BigInteger {
    val readError = when (val nonceResult = getGaslessContractNonce(address)) {
        is Result.Success -> return nonceResult.data
        is Result.Failure -> nonceResult.error
    }
    if (isNotDelegatedToGaslessExecutor(address)) return BigInteger.ZERO
    throw readError
}

private suspend fun EthereumGaslessDataProvider.isNotDelegatedToGaslessExecutor(address: String): Boolean {
    val code = (this as? EthereumWalletManager)?.readCode(address) ?: return false
    val delegate = code.toEip7702Delegate()
    return when {
        code.isEmpty() -> true
        delegate == null -> false
        else -> readGaslessExecutorAddress().let { executor -> executor != null && executor != delegate }
    }
}

private suspend fun EthereumWalletManager.readCode(address: String): String? =
    when (val codeResult = getCode(address)) {
        is Result.Success -> codeResult.data.lowercase().removePrefix(HEX_PREFIX)
        is Result.Failure -> null
    }

private fun String.toEip7702Delegate(): String? = takeIf { it.startsWith(EIP7702_DELEGATION_PREFIX) }
    ?.removePrefix(EIP7702_DELEGATION_PREFIX)
    ?.takeIf { it.length == ADDRESS_HEX_LENGTH }

private suspend fun EthereumGaslessDataProvider.readGaslessExecutorAddress(): String? =
    when (val authorizationResult = prepareEIP7702AuthorizationData(isV2 = true)) {
        is Result.Success -> authorizationResult.data.executorAddress.lowercase().removePrefix(HEX_PREFIX)
        is Result.Failure -> null
    }