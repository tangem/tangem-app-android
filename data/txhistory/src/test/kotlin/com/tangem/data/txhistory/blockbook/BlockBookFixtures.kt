package com.tangem.data.txhistory.blockbook

import com.tangem.blockchain.network.blockbook.network.responses.GetAddressResponse
import com.tangem.blockchain.network.blockbook.network.responses.GetAddressResponse.Transaction

internal object BlockBookFixtures {

    const val ADDRESS = "0x35D71a34c30f618B333786Af4316c19161b261d2"
    const val OTHER = "0x91Df2cFD281f523CB2e95D3617C2705E5EA0aFD7"
    const val EXTRA = "0xBeeF000000000000000000000000000000000001"
    const val CONTRACT = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"
    const val TIME_SECONDS = 1_700_000_000

    @Suppress("LongParameterList")
    fun transaction(
        txid: String = "0xtx1",
        blockHeight: Long? = 100,
        value: String = "0",
        fees: String = "21000",
        vin: List<Transaction.Vin> = listOf(vin(ADDRESS)),
        vout: List<Transaction.Vout> = listOf(vout(OTHER, value = "0")),
        tokenTransfers: List<Transaction.TokenTransfer> = emptyList(),
        ethereumSpecific: Transaction.EthereumSpecific? = null,
        chainExtraData: Transaction.ChainExtraData? = null,
    ) = Transaction(
        txid = txid,
        vout = vout,
        confirmations = 7,
        blockTime = TIME_SECONDS,
        value = value,
        vin = vin,
        fees = fees,
        tokenTransfers = tokenTransfers,
        ethereumSpecific = ethereumSpecific,
        chainExtraData = chainExtraData,
        tronTXReceipt = null,
        fromAddress = null,
        toAddress = null,
        contractType = null,
        contractName = null,
        voteList = null,
        blockHeight = blockHeight,
        blockHash = "0xblock$blockHeight",
        valueIn = null,
    )

    fun vin(address: String, value: String? = null, n: Int? = 0, isOwn: Boolean? = null) = Transaction.Vin(
        addresses = listOf(address),
        value = value,
        isAddress = true,
        isOwn = isOwn,
        n = n,
    )

    fun vout(address: String?, value: String, n: Int? = 0, isOwn: Boolean? = null) = Transaction.Vout(
        addresses = address?.let(::listOf),
        hex = null,
        value = value,
        isAddress = address != null,
        isOwn = isOwn,
        n = n,
    )

    fun tokenTransfer(
        from: String,
        to: String,
        value: String? = "1000000",
        contract: String? = CONTRACT,
        decimals: Int? = 6,
        standard: String? = "ERC20",
        multiTokenValues: List<Transaction.TokenTransfer.MultiTokenValue>? = null,
    ) = Transaction.TokenTransfer(
        type = standard,
        from = from,
        to = to,
        contract = contract,
        token = null,
        name = "USD Coin",
        symbol = "USDC",
        decimals = decimals,
        value = value,
        standard = standard,
        multiTokenValues = multiTokenValues,
    )

    fun internalTransfer(from: String, to: String, value: String = "5", type: Int = 0) =
        Transaction.EthereumSpecific.InternalTransfer(type = type, from = from, to = to, value = value)

    @Suppress("LongParameterList")
    fun ethereumSpecific(
        status: Transaction.StatusType? = Transaction.StatusType.OK,
        data: String? = "0xa9059cbb0000",
        parsedData: Transaction.EthereumSpecific.ParsedData? = Transaction.EthereumSpecific.ParsedData(
            methodId = "0xa9059cbb",
            name = "Transfer",
        ),
        internalTransfers: List<Transaction.EthereumSpecific.InternalTransfer>? = null,
    ) = Transaction.EthereumSpecific(
        status = status,
        nonce = 9,
        gasLimit = 50_000,
        gasUsed = 40_000,
        gasPrice = "2000000000",
        data = data,
        parsedData = parsedData,
        internalTransfers = internalTransfers,
        type = 2,
        effectiveGasPrice = "1900000000",
        maxFeePerGas = "3000000000",
        maxPriorityFeePerGas = "100000000",
        baseFeePerGas = "1800000000",
    )

    fun response(page: Int?, totalPages: Int?, transactions: List<Transaction>?) = GetAddressResponse(
        balance = "0",
        unconfirmedTxs = 0,
        txs = transactions?.size ?: 0,
        transactions = transactions,
        page = page,
        totalPages = totalPages,
        itemsOnPage = 100,
        trxTokens = null,
    )
}