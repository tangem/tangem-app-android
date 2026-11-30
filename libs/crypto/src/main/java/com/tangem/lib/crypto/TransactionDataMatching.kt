package com.tangem.lib.crypto

import com.tangem.blockchain.blockchains.ethereum.EthereumTransactionExtras
import com.tangem.blockchain.common.TransactionData
import com.tangem.blockchain.common.smartcontract.SmartContractCallData
import com.tangem.blockchain.common.transaction.Fee
import java.math.BigInteger

val TransactionData.Uncompiled.ethCallData: SmartContractCallData?
    get() = (extras as? EthereumTransactionExtras)?.callData

val TransactionData.Uncompiled.ethGasLimit: BigInteger?
    get() = (fee as? Fee.Ethereum)?.gasLimit

fun SmartContractCallData?.isSameCallAs(other: SmartContractCallData?): Boolean =
    this?.methodId == other?.methodId && this?.data.contentEquals(other?.data)

fun String.isSameAddressAs(other: String, networkId: String): Boolean =
    equals(other, ignoreCase = BlockchainUtils.isCaseInsensitiveContractAddress(networkId))

fun TransactionData.Uncompiled.isSentTo(address: String, networkId: String): Boolean =
    destinationAddress.isSameAddressAs(address, networkId)

/** Whether both transactions do the same; the fee is left out, as it is priced apart from what a transaction does */
fun TransactionData.Uncompiled.isSameTransactionAs(other: TransactionData.Uncompiled, networkId: String): Boolean {
    val value = amount.value
    val otherValue = other.amount.value
    val isSameValue = if (value != null && otherValue != null) value.compareTo(otherValue) == 0 else value == otherValue
    return isSentTo(other.destinationAddress, networkId) && isSameValue && ethCallData.isSameCallAs(other.ethCallData)
}