package com.tangem.data.jointaccount.gas

import com.domain.blockaid.models.transaction.GasEstimationResult
import com.tangem.blockchain.blockchains.ethereum.EthereumTransactionExtras
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.HEX_PREFIX
import com.tangem.blockchain.common.TransactionData
import com.tangem.blockchain.common.smartcontract.CompiledSmartContractCallData
import com.tangem.blockchainsdk.utils.ExcludedBlockchains
import com.tangem.blockchainsdk.utils.toBlockchain
import com.tangem.common.extensions.hexToBytes
import com.tangem.data.common.currency.CryptoCurrencyFactory
import com.tangem.domain.blockaid.BlockAidGasEstimate
import com.tangem.domain.jointaccount.address.JointAccountSafeAddressResolver
import com.tangem.domain.jointaccount.gas.JointBatchGasEstimate
import com.tangem.domain.jointaccount.gas.JointBatchGasEstimator
import com.tangem.domain.jointaccount.model.SafeInnerCall
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.withTimeoutOrNull
import java.math.BigInteger
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

internal class BlockaidJointBatchGasEstimator @Inject constructor(
    private val blockAidGasEstimate: BlockAidGasEstimate,
    private val safeAddressResolver: JointAccountSafeAddressResolver,
    excludedBlockchains: ExcludedBlockchains,
) : JointBatchGasEstimator {

    private val cryptoCurrencyFactory = CryptoCurrencyFactory(excludedBlockchains)

    override suspend fun estimate(
        userWalletId: UserWalletId,
        network: Network,
        calls: List<SafeInnerCall>,
    ): JointBatchGasEstimate {
        val safeAddress = safeAddressResolver.resolve(userWalletId = userWalletId, networks = setOf(network))[network]
        if (safeAddress == null) {
            TangemLogger.e("Gas simulation of a joint batch skipped: no Safe address")
            return JointBatchGasEstimate.Unavailable
        }

        val blockchain = network.toBlockchain()
        val result = withTimeoutOrNull(BLOCKAID_TIMEOUT) {
            blockAidGasEstimate.getGasEstimation(
                cryptoCurrency = cryptoCurrencyFactory.createCoin(network),
                transactionDataList = calls.map { call -> call.toTransactionData(safeAddress, blockchain) },
            )
        }
        if (result == null) {
            TangemLogger.e("Gas simulation of a joint batch timed out")
            return JointBatchGasEstimate.Unavailable
        }

        return result.fold(
            ifLeft = { error ->
                TangemLogger.e("Gas simulation of a joint batch did not run", error)
                JointBatchGasEstimate.Unavailable
            },
            ifRight = { estimation -> estimation.toBatchEstimate(callsCount = calls.size) },
        )
    }

    private fun GasEstimationResult.toBatchEstimate(callsCount: Int): JointBatchGasEstimate = when (this) {
        is GasEstimationResult.Estimated -> if (gasLimits.size == callsCount) {
            JointBatchGasEstimate.Estimated(gas = gasLimits.fold(BigInteger.ZERO, BigInteger::add))
        } else {
            TangemLogger.e("Gas simulation of a joint batch answered ${gasLimits.size} of $callsCount calls")
            JointBatchGasEstimate.Unavailable
        }
        GasEstimationResult.Reverted -> JointBatchGasEstimate.Reverted
        GasEstimationResult.Unavailable -> JointBatchGasEstimate.Unavailable
    }

    private fun SafeInnerCall.toTransactionData(safeAddress: String, blockchain: Blockchain) =
        TransactionData.Uncompiled(
            amount = Amount(value = value.toBigDecimal().movePointLeft(blockchain.decimals()), blockchain = blockchain),
            fee = null,
            sourceAddress = safeAddress,
            destinationAddress = to,
            extras = EthereumTransactionExtras(
                callData = CompiledSmartContractCallData(data.removePrefix(HEX_PREFIX).hexToBytes()),
            ),
        )

    private companion object {
        val BLOCKAID_TIMEOUT = 10.seconds
    }
}