package com.tangem.data.jointaccount.safe

import com.tangem.blockchain.blockchains.ethereum.EthereumTransactionExtras
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.HEX_PREFIX
import com.tangem.blockchain.common.TransactionData
import com.tangem.blockchain.common.smartcontract.CompiledSmartContractCallData
import com.tangem.common.extensions.hexToBytes
import com.tangem.domain.jointaccount.model.SafeInnerCall

/** The call as a transaction the Safe sends itself — the form Blockaid simulates it in */
internal fun SafeInnerCall.toTransactionData(safeAddress: String, blockchain: Blockchain) = TransactionData.Uncompiled(
    amount = Amount(value = value.toBigDecimal().movePointLeft(blockchain.decimals()), blockchain = blockchain),
    fee = null,
    sourceAddress = safeAddress,
    destinationAddress = to,
    extras = EthereumTransactionExtras(
        callData = CompiledSmartContractCallData(data.removePrefix(HEX_PREFIX).hexToBytes()),
    ),
)