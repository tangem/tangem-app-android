package com.tangem.domain.jointaccount.gas

import arrow.core.Either
import arrow.core.flatMap
import com.tangem.domain.jointaccount.model.SafeGasToken
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network

/** The gas token an operation refunds its fee in: the coin when no [feeToken] is picked, its Smart Gas pricing else */
suspend fun JointGasTokenResolver.resolveFeeToken(
    network: Network,
    feeToken: CryptoCurrency.Token?,
): Either<Throwable, SafeGasToken> {
    if (feeToken == null) return Either.Right(SafeGasToken.Coin)

    return resolve(
        network = network,
        address = feeToken.contractAddress,
        rawCurrencyId = feeToken.id.rawCurrencyId,
    ).flatMap { gasToken ->
        gasToken?.let { Either.Right(it) }
            ?: Either.Left(IllegalStateException("Not a Smart Gas token: ${feeToken.contractAddress}"))
    }
}