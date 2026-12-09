package com.tangem.feature.swap.domain.tron

import com.tangem.blockchain.blockchains.tron.tokenmethods.TronTransferTokenCallData
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.swap.models.SwapCurrencyStatus
import com.tangem.domain.transaction.models.tron.TronGaslessSwap
import com.tangem.feature.swap.domain.models.domain.ExpressTransactionModel
import com.tangem.feature.swap.domain.models.domain.SwapDataModel
import com.tangem.feature.swap.domain.models.toStringWithRightOffset
import com.tangem.lib.crypto.BlockchainUtils.isTron

internal fun ExpressTransactionModel.DEX.toTronGaslessSwapOrNull(soldToken: CryptoCurrency.Token): TronGaslessSwap? {
    val payload = tronSwapPayload() as? TronSwapPayload.ContractCall ?: return null
    if (payload.memo != null) return null
    if (txValue?.toBigIntegerOrNull()?.signum() != 0) return null

    return TronGaslessSwap(
        fromAddress = txFrom,
        tokenContract = soldToken.contractAddress,
        amount = fromAmount.toStringWithRightOffset().toBigInteger(),
        routerAddress = txTo,
        callDataHex = payload.callDataHex.removePrefix("0x").lowercase(),
        spenderAddress = allowanceContract ?: txTo,
    )
}

/**
 * The provider's plain TRC-20 transfer of the sold token to its deposit address, or `null` for anything else.
 *
 * Express marks SwapKit's Tron deposit as `txType: swap` (SwapKit is a DEX bridge provider), but the gasless service
 * refuses it as a swap (`TRON_SWAP_NOT_ALLOWED`) and relays it only as a transfer, like a Send or a CEX deposit.
 * The Tron counterpart of `sendInsteadOfYieldSwap`; the amount is checked when the transfer is built.
 */
internal fun SwapCurrencyStatus.transferInsteadOfTronSwap(swapData: SwapDataModel?): TronTransferTokenCallData? {
    val token = currency as? CryptoCurrency.Token ?: return null
    val dexTransaction = swapData?.transaction as? ExpressTransactionModel.DEX ?: return null

    return dexTransaction.transferInsteadOfTronSwap(soldToken = token)
}

internal fun ExpressTransactionModel.DEX.transferInsteadOfTronSwap(
    soldToken: CryptoCurrency.Token,
): TronTransferTokenCallData? {
    if (!isTron(soldToken.network.rawId)) return null
    if (txTo != soldToken.contractAddress) return null
    if (txValue?.toBigIntegerOrNull()?.signum() != 0) return null
    // A deposit memo sent beside the payload would be dropped by the rebuilt transfer, as by every DEX send.
    if (txExtraId != null) return null
    val payload = tronSwapPayload() as? TronSwapPayload.ContractCall ?: return null
    // Tron burns the memo fee in TRX from the sender, and BSDK refuses a gasless memo.
    if (payload.memo != null) return null

    return TronTransferTokenCallData(payload.callDataHex)
}