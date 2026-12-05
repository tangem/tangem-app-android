package com.tangem.data.jointaccount.blockaid

import com.domain.blockaid.models.transaction.CheckTransactionResult
import com.domain.blockaid.models.transaction.TransactionData
import com.domain.blockaid.models.transaction.TransactionParams
import com.domain.blockaid.models.transaction.ValidationResult
import arrow.core.Either
import com.tangem.blockchainsdk.utils.BlockAidChainNameConverter
import com.tangem.blockchainsdk.utils.toBlockchain
import com.tangem.data.jointaccount.safe.SafeTxTypedDataBuilder
import com.tangem.data.jointaccount.safe.toTransactionData
import com.tangem.domain.blockaid.BlockAidVerifier
import com.tangem.domain.jointaccount.blockaid.JointOperationBlockaidGate
import com.tangem.domain.jointaccount.blockaid.JointOperationBlockaidGate.Verdict
import com.tangem.domain.jointaccount.blockaid.JointOperationBlockaidGate.Verdict.NoVerdict.Reason
import com.tangem.domain.jointaccount.model.SafeTx
import com.tangem.domain.jointaccount.safe.JointBatchPayloadCodec
import com.tangem.domain.jointaccount.safe.SafeDeployment
import com.tangem.domain.models.network.Network
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.extensions.addHexPrefix
import com.tangem.utils.logging.TangemLogger
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal class DefaultJointOperationBlockaidGate @Inject constructor(
    private val blockAidVerifier: BlockAidVerifier,
    private val batchCodec: JointBatchPayloadCodec,
    private val dispatchers: CoroutineDispatcherProvider,
) : JointOperationBlockaidGate {

    @Suppress("LongParameterList")
    override suspend fun verify(
        network: Network,
        safeTx: SafeTx,
        chainId: Long,
        safeAddress: String,
        ownerAddress: String,
        deployment: SafeDeployment,
    ): Verdict = withContext(dispatchers.io) {
        check(
            network = network,
            safeTx = safeTx,
            chainId = chainId,
            safeAddress = safeAddress,
            ownerAddress = ownerAddress,
            deployment = deployment,
        )
    }

    @Suppress("LongParameterList")
    private suspend fun check(
        network: Network,
        safeTx: SafeTx,
        chainId: Long,
        safeAddress: String,
        ownerAddress: String,
        deployment: SafeDeployment,
    ): Verdict {
        val chain = BlockAidChainNameConverter.convert(network)
            ?: return Verdict.NoVerdict(Reason.UNSUPPORTED_NETWORK)

        val scan: suspend () -> Either<Throwable, CheckTransactionResult> = when {
            deployment == SafeDeployment.DEPLOYED -> {
                val request = typedDataRequest(
                    chain = chain,
                    safeTx = safeTx,
                    chainId = chainId,
                    safeAddress = safeAddress,
                    ownerAddress = ownerAddress,
                ) ?: return Verdict.NoVerdict(Reason.ERROR)

                suspend { blockAidVerifier.verifyTransaction(data = request) }
            }
            safeTx.operation == SafeTx.OPERATION_CALL -> {
                val request = innerCallRequest(chain = chain, safeTx = safeTx, safeAddress = safeAddress)

                suspend { blockAidVerifier.verifyTransaction(data = request) }
            }
            else -> {
                // Any other delegate call would run foreign code as the Safe itself
                val calls = batchCodec.decode(safeTx)?.takeIf { it.isNotEmpty() } ?: return Verdict.Malicious
                val blockchain = network.toBlockchain()
                val transactions = calls.map { call -> call.toTransactionData(safeAddress, blockchain) }

                suspend { blockAidVerifier.verifyTransactionBatch(network, transactions) }
            }
        }

        val result = withTimeoutOrNull(BLOCKAID_TIMEOUT) { scan() }
        if (result == null) {
            TangemLogger.e("Blockaid check of a joint operation timed out")
            return Verdict.NoVerdict(Reason.TIMEOUT)
        }

        return result.fold(
            ifLeft = { error ->
                TangemLogger.e("Blockaid check of a joint operation did not run", error)
                Verdict.NoVerdict(Reason.ERROR)
            },
            ifRight = ::toVerdict,
        )
    }

    private fun typedDataRequest(
        chain: String,
        safeTx: SafeTx,
        chainId: Long,
        safeAddress: String,
        ownerAddress: String,
    ): TransactionData? {
        // A payload the builder refuses cannot be signed either — the signer reports that; the gate only skips
        val typedDataJson = runCatching {
            SafeTxTypedDataBuilder.buildJson(safeTx = safeTx, chainId = chainId, verifyingContract = safeAddress)
        }.getOrElse { error ->
            TangemLogger.e("Blockaid check of a joint operation skipped: the payload cannot be rendered", error)
            return null
        }

        val params = buildJsonArray {
            add(JsonPrimitive(value = ownerAddress))
            add(JsonPrimitive(value = typedDataJson))
        }

        return TransactionData(
            chain = chain,
            accountAddress = ownerAddress,
            method = SIGN_TYPED_DATA_METHOD,
            domainUrl = DOMAIN_URL,
            params = TransactionParams.Evm(params = params.toString()),
        )
    }

    private fun innerCallRequest(chain: String, safeTx: SafeTx, safeAddress: String): TransactionData {
        val params = buildJsonArray {
            add(
                buildJsonObject {
                    put(key = "from", value = safeAddress)
                    put(key = "to", value = safeTx.to.addHexPrefix())
                    put(key = "value", value = HEX_PREFIX + safeTx.value.toString(HEX_RADIX))
                    put(key = "data", value = safeTx.data.addHexPrefix())
                },
            )
        }

        return TransactionData(
            chain = chain,
            accountAddress = safeAddress,
            method = SIGN_TRANSACTION_METHOD,
            domainUrl = null,
            params = TransactionParams.Evm(params = params.toString()),
        )
    }

    private fun toVerdict(result: CheckTransactionResult): Verdict {
        return when (result.validation) {
            ValidationResult.SAFE -> Verdict.Safe
            ValidationResult.WARNING -> Verdict.Warning
            ValidationResult.UNSAFE -> Verdict.Malicious
            ValidationResult.FAILED_TO_VALIDATE -> Verdict.NoVerdict(Reason.ERROR)
        }
    }

    private companion object {
        const val SIGN_TYPED_DATA_METHOD = "eth_signTypedData_v4"
        const val SIGN_TRANSACTION_METHOD = "eth_signTransaction"
        const val DOMAIN_URL = "https://tangem.com"
        const val HEX_PREFIX = "0x"
        const val HEX_RADIX = 16
        val BLOCKAID_TIMEOUT = 10.seconds
    }
}