package com.tangem.domain.jointaccount.verifier

import arrow.core.Either
import com.tangem.domain.jointaccount.gas.JointGasTokenResolver
import com.tangem.domain.jointaccount.gas.JointRefundReceiverProvider
import com.tangem.domain.jointaccount.model.JointAccount
import com.tangem.domain.jointaccount.model.JointOperation
import com.tangem.domain.jointaccount.model.JointOperationIntent
import com.tangem.domain.jointaccount.model.JointOperationTransfer
import com.tangem.domain.jointaccount.model.JointOperationYield
import com.tangem.domain.jointaccount.network.JointNetworkReader
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.utils.logging.TangemLogger
import java.util.concurrent.ConcurrentHashMap

/**
 * An operation the Sign tap would refuse is not shown at all; its slot staying busy is accepted. The gas price
 * ceiling needs the network and stays with the Sign tap. A Yield Mode operation is compared to the module the
 * factory assigns to the Safe, which is one network read: while it cannot be made the operation stays hidden.
 */
class JointOperationDisplayGate(
    private val verifier: JointOperationVerifier,
    private val compositionVerifier: JointAccountCompositionVerifier,
    private val refundReceiverProvider: JointRefundReceiverProvider,
    private val gasTokenResolver: JointGasTokenResolver,
    private val networkReader: JointNetworkReader,
) {

    private val verdicts = ConcurrentHashMap<Verdict, Boolean>()
    private val yieldBounds = ConcurrentHashMap<YieldBoundsKey, JointOperationVerifier.YieldBounds>()

    suspend fun isShown(
        account: Account.Joint,
        jointAccount: JointAccount,
        operation: JointOperation,
        network: Network,
        transfer: JointOperationTransfer,
    ): Boolean = isShown(
        account = account,
        jointAccount = jointAccount,
        operation = operation,
        network = network,
        displayed = JointOperationIntent.Transfer(transfer = transfer.intent, feeWithdraw = transfer.feeWithdraw),
    )

    suspend fun isYieldShown(
        account: Account.Joint,
        jointAccount: JointAccount,
        operation: JointOperation,
        network: Network,
        yield: JointOperationYield,
    ): Boolean = isShown(
        account = account,
        jointAccount = jointAccount,
        operation = operation,
        network = network,
        displayed = JointOperationIntent.Yield(yield = yield.intent, feeWithdraw = yield.feeWithdraw),
    )

    private suspend fun isShown(
        account: Account.Joint,
        jointAccount: JointAccount,
        operation: JointOperation,
        network: Network,
        displayed: JointOperationIntent,
    ): Boolean {
        val ownerAddress = compositionVerifier.ownerAddress(
            userWalletId = account.accountId.userWalletId,
            ownerKeyIndex = account.ownerKeyIndex,
        )
        if (ownerAddress == null) {
            TangemLogger.e("Joint operation ${operation.operationId} is hidden: the owner address is not derived")
            return false
        }

        val verdict = Verdict(
            operation = operation,
            displayed = displayed,
            composition = Composition(jointAccount),
            ownerAddress = ownerAddress,
            networkId = network.id,
        )
        verdicts[verdict]?.let { return it }

        // Not cached: the Smart Gas list may simply not have been read yet
        val refundBounds = refundBounds(network = network, operation = operation)
        if (refundBounds == null) {
            TangemLogger.e("Joint operation ${operation.operationId} is hidden: the refund bounds cannot be read")
            return false
        }

        val yieldBounds = if (displayed is JointOperationIntent.Yield || displayed.feeWithdraw != null) {
            val bounds = yieldBounds(
                userWalletId = account.accountId.userWalletId,
                network = network,
                safeAddress = jointAccount.safeAddress,
            )
            if (bounds == null) {
                TangemLogger.e("Joint operation ${operation.operationId} is hidden: no Yield bounds to compare with")
                return false
            }
            bounds
        } else {
            null
        }

        val result = verifier.verify(
            jointAccount = jointAccount,
            operation = operation,
            displayed = displayed,
            ownerAddress = ownerAddress,
            refundBounds = refundBounds,
            yieldBounds = yieldBounds,
        )
        result.onLeft { error ->
            TangemLogger.e("Joint operation ${operation.operationId} is hidden: it does not verify, $error")
        }

        if (verdicts.size >= MAX_VERDICTS) verdicts.clear()
        return result.isRight().also { verdicts[verdict] = it }
    }

    private suspend fun refundBounds(
        network: Network,
        operation: JointOperation,
    ): JointOperationVerifier.RefundBounds? {
        val refundReceiver = Either.catch { refundReceiverProvider.refundReceiver() }.getOrNull() ?: return null
        val gasToken = gasTokenResolver
            .findUnpriced(network = network, address = operation.safeTx.gasToken)
            .getOrNull()
            ?: return null

        return JointOperationVerifier.RefundBounds(
            refundReceiver = refundReceiver,
            networkGasPrice = null,
            gasToken = gasToken,
        )
    }

    /** Only a successful read is kept: a failed one is asked again the next time the operation is looked at */
    private suspend fun yieldBounds(
        userWalletId: UserWalletId,
        network: Network,
        safeAddress: String?,
    ): JointOperationVerifier.YieldBounds? {
        val key = YieldBoundsKey(userWalletId = userWalletId, networkId = network.id, safeAddress = safeAddress)
        yieldBounds[key]?.let { return it }

        val moduleAddress = networkReader.getYieldModuleAddress(userWalletId = userWalletId, network = network)
            .getOrNull()
            ?: return null
        val factoryAddress = networkReader.getYieldFactoryAddress(userWalletId = userWalletId, network = network)
            .getOrNull()
            ?: return null

        return JointOperationVerifier.YieldBounds(
            moduleAddress = moduleAddress,
            factoryAddress = factoryAddress,
            // The fee a module may charge is shown to the co-signer, not capped
            maxNetworkFee = null,
        ).also { bounds -> yieldBounds[key] = bounds }
    }

    private data class YieldBoundsKey(
        val userWalletId: UserWalletId,
        val networkId: Network.ID,
        val safeAddress: String?,
    )

    private data class Verdict(
        val operation: JointOperation,
        val displayed: JointOperationIntent,
        val composition: Composition,
        val ownerAddress: String,
        val networkId: Network.ID,
    )

    private data class Composition(
        val cryptoAccountId: String,
        val members: List<JointAccount.Member>,
        val threshold: Int,
        val safeAddress: String?,
    ) {
        constructor(jointAccount: JointAccount) : this(
            cryptoAccountId = jointAccount.cryptoAccountId,
            members = jointAccount.members,
            threshold = jointAccount.threshold,
            safeAddress = jointAccount.safeAddress,
        )
    }

    private companion object {
        const val MAX_VERDICTS = 64
    }
}