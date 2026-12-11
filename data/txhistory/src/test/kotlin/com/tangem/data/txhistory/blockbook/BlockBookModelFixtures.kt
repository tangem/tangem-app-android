package com.tangem.data.txhistory.blockbook

import com.tangem.domain.models.network.SdkToken
import com.tangem.domain.models.network.TxInfo
import com.tangem.domain.txhistory.models.BlockBookTransaction
import java.math.BigDecimal

/** Builders of the domain model of a BlockBook transaction, everything defaulted that a test does not name */
internal object BlockBookModelFixtures {

    const val BTC_ADDRESS = "bc1q2h9dg7krrys54u53wrhnts4gncmv99dg4uqglw"
    const val BTC_SENDER = "bc1qq2mvrp4g3ugd424dw4xv53rgsf8szkrv853jrc"
    const val BTC_RECIPIENT = "bc1qrecipient0000000000000000000000000000"
    const val TRON_ADDRESS = "TTcba87nBDCSZUWY3kbUUnzxqbBLzPyfua"
    const val TRON_OTHER = "TTmJPSQpCaRCKGAbqadKbY7wAdJtdiS1t8"
    const val TIME_MILLIS = 1_700_000_000_000L

    @Suppress("LongParameterList")
    fun transaction(
        txid: String = "0xtx1",
        blockHeight: Long = 100,
        value: String? = "0",
        fee: String? = "0.0001",
        inputs: List<BlockBookTransaction.Input> = emptyList(),
        outputs: List<BlockBookTransaction.Output> = emptyList(),
        tokenTransfers: List<BlockBookTransaction.TokenTransfer> = emptyList(),
        internalTransfers: List<BlockBookTransaction.InternalTransfer> = emptyList(),
        call: BlockBookTransaction.Call? = null,
        tron: BlockBookTransaction.Tron? = null,
    ) = BlockBookTransaction(
        txid = txid,
        blockHeight = blockHeight,
        timestampMillis = TIME_MILLIS,
        confirmations = 7,
        value = value?.let(::BigDecimal),
        fee = fee?.let(::BigDecimal),
        inputs = inputs,
        outputs = outputs,
        tokenTransfers = tokenTransfers,
        internalTransfers = internalTransfers,
        call = call,
        tron = tron,
    )

    fun input(address: String, value: String? = null, isOwn: Boolean? = null, n: Int = 0) =
        BlockBookTransaction.Input(
            n = n,
            addresses = listOf(address),
            isAddress = true,
            isOwn = isOwn,
            value = value?.let(::BigDecimal),
            previousTxid = null,
            previousVout = null,
        )

    fun output(address: String?, value: String, isOwn: Boolean? = null, n: Int = 0) = BlockBookTransaction.Output(
        n = n,
        addresses = listOfNotNull(address),
        isAddress = address != null,
        isOwn = isOwn,
        value = BigDecimal(value),
        isSpent = null,
    )

    fun call(
        status: TxInfo.TransactionStatus = TxInfo.TransactionStatus.Confirmed,
        methodId: String? = null,
        methodName: String? = null,
        callData: String? = null,
        createdContract: String? = null,
    ) = BlockBookTransaction.Call(
        status = status,
        error = null,
        nonce = 9,
        gasLimit = 50_000,
        gasUsed = 40_000,
        gasPrice = null,
        effectiveGasPrice = null,
        maxFeePerGas = null,
        maxPriorityFeePerGas = null,
        baseFeePerGas = null,
        type = 2,
        createdContract = createdContract,
        methodId = methodId,
        methodName = methodName,
        callData = callData,
    )

    fun tokenTransfer(
        from: String,
        to: String,
        amount: String,
        address: String,
        symbol: String = "USDC",
        contract: String = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48",
        decimals: Int = 6,
    ) = BlockBookTransaction.TokenTransfer(
        from = from,
        to = to,
        token = SdkToken(name = "USD Coin", symbol = symbol, contractAddress = contract, decimals = decimals),
        standard = "ERC20",
        amount = BigDecimal(amount),
        multiTokenValues = emptyList(),
        isOutgoing = from.equals(address, ignoreCase = true),
    )

    fun internalTransfer(from: String, to: String, amount: String, address: String, type: Int = 0) =
        BlockBookTransaction.InternalTransfer(
            from = from,
            to = to,
            amount = BigDecimal(amount),
            type = type,
            isOutgoing = from.equals(address, ignoreCase = true),
        )

    @Suppress("LongParameterList")
    fun tron(
        contractType: String?,
        operation: String? = null,
        totalFee: String? = null,
        votes: List<BlockBookTransaction.Tron.Vote> = emptyList(),
        stakeAmount: String? = null,
        unstakeAmount: String? = null,
        claimedVoteReward: String? = null,
        withdrawnUnfreeze: String? = null,
    ) = BlockBookTransaction.Tron(
        contractType = contractType,
        operation = operation,
        resource = null,
        result = null,
        stakeAmount = stakeAmount?.let(::BigDecimal),
        unstakeAmount = unstakeAmount?.let(::BigDecimal),
        delegateAmount = null,
        delegateTo = null,
        claimedVoteReward = claimedVoteReward?.let(::BigDecimal),
        withdrawnUnfreeze = withdrawnUnfreeze?.let(::BigDecimal),
        bandwidthUsage = 283,
        bandwidthFee = null,
        energyUsage = null,
        energyUsageTotal = null,
        energyFee = null,
        feeLimit = null,
        totalFee = totalFee?.let(::BigDecimal),
        votes = votes,
    )
}