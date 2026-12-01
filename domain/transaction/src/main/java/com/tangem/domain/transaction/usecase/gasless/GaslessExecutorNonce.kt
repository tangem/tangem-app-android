package com.tangem.domain.transaction.usecase.gasless

import com.tangem.blockchain.blockchains.ethereum.gasless.EthereumGaslessDataProvider
import com.tangem.blockchain.extensions.Result
import java.math.BigInteger

internal suspend fun EthereumGaslessDataProvider.readGaslessExecutorNonce(address: String): BigInteger {
    return when (val nonceResult = getGaslessContractNonce(address)) {
        is Result.Failure -> throw nonceResult.error
        is Result.Success -> nonceResult.data
    }
}